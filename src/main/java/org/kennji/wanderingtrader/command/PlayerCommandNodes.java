package org.kennji.wanderingtrader.command;

import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.gui.ActiveTradersDirectoryGui;
import org.kennji.wanderingtrader.model.TradeLedgerEntry;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.StockUsageService;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderRadarService;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class PlayerCommandNodes {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());
    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.##");

    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final StockUsageService usageService;
    private final TraderRadarService radarService;
    private final ActiveTradersDirectoryGui directoryGui;

    public PlayerCommandNodes(
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            StockUsageService usageService,
            TraderRadarService radarService,
            ActiveTradersDirectoryGui directoryGui
    ) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
        this.radarService = Objects.requireNonNull(radarService, "radarService");
        this.directoryGui = Objects.requireNonNull(directoryGui, "directoryGui");
    }

    public void registerInto(Map<String, SubCommand> primary, Map<String, SubCommand> dispatch) {
        register(primary, dispatch, "help", helpCommand(), "?");
        register(primary, dispatch, "browse", browseCommand(), "listlive", "traders");
        register(primary, dispatch, "radar", radarCommand());
        register(primary, dispatch, "history", historyCommand());
    }

    private static void register(
            Map<String, SubCommand> primary,
            Map<String, SubCommand> dispatch,
            String name,
            SubCommand sub,
            String... aliases
    ) {
        primary.put(name, sub);
        dispatch.put(name, sub);
        for (String alias : aliases) {
            dispatch.put(alias, sub);
        }
    }

    public void sendHelp(CommandSender sender) {
        messages.send(sender, "command.help-header");
        for (String line : messages.getRawList("command.help-player-lines")) {
            sender.sendMessage(messages.parse(line));
        }
        if (sender.hasPermission(Permissions.ADMIN)) {
            for (String line : messages.getRawList("command.help-admin-lines")) {
                sender.sendMessage(messages.parse(line));
            }
        }
    }

    private SubCommand helpCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.USE;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                sendHelp(sender);
            }
        };
    }

    private SubCommand browseCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.BROWSE;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                directoryGui.open((Player) sender, 1);
            }
        };
    }

    private SubCommand radarCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.RADAR;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                Player player = (Player) sender;
                String target = args.length > 0 ? args[0] : null;
                if ("off".equalsIgnoreCase(target)) {
                    radarService.clearPlayer(player, true);
                    return;
                }
                if (target != null && !target.isBlank()) {
                    TraderInstance inst = lifecycle.resolveInstance(target);
                    if (inst == null) {
                        messages.send(player, "command.instance-not-found");
                        return;
                    }
                    radarService.toggleRadar(player, inst);
                    return;
                }
                radarService.toggleRadar(player, null);
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestRadarTargets(args[0]) : List.of();
            }
        };
    }

    private SubCommand historyCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.HISTORY;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                Player player = (Player) sender;
                int page = 1;
                if (args.length > 0) {
                    try {
                        page = Math.max(1, Math.min(1000, Integer.parseInt(args[0])));
                    } catch (NumberFormatException ex) {
                        messages.send(player, "common.invalid-number", Map.of("value", args[0]));
                        return;
                    }
                }
                int finalPage = page;
                int pageSize = settings.get().historyPageSize();
                usageService.fetchPlayerHistory(player.getUniqueId(), finalPage, pageSize)
                        .thenAccept(entries -> scheduler.runSync(() -> sendHistory(player, finalPage, entries)))
                        .exceptionally(err -> {
                            scheduler.runSync(() -> messages.send(player, "common.database-error"));
                            return null;
                        });
            }
        };
    }

    private void sendHistory(Player player, int page, List<TradeLedgerEntry> entries) {
        messages.send(player, "command.history-header", Map.of("page", Integer.toString(page)));
        if (entries.isEmpty()) {
            messages.send(player, "command.history-empty");
            return;
        }
        String currency = settings.get().defaultCurrency();
        for (TradeLedgerEntry entry : entries) {
            TraderTemplate template = lifecycle.template(entry.templateId()).orElse(null);
            Component templateName = template == null
                    ? messages.getMessage("common.unknown-trader")
                    : messages.parse(template.displayName());
            String cost = formatLedgerCost(entry, currency);
            messages.send(player, "command.history-entry", Map.of(
                    "time", TIME_FMT.format(Instant.ofEpochMilli(entry.tradedAt())),
                    "qty", Integer.toString(entry.quantity()),
                    "cost", cost
            ), Map.of("template", templateName));
        }
    }

    private List<String> suggestRadarTargets(String prefix) {
        int cap = settings.get().maxCommandSuggestions();
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if ("off".startsWith(lower)) {
            out.add("off");
        }
        for (TraderInstance inst : lifecycle.instances()) {
            if (out.size() >= cap) {
                break;
            }
            String shortId = IdMatcher.shortId(inst.entityId());
            if (shortId.startsWith(lower)) {
                out.add(shortId);
            }
        }
        return out;
    }

    private String formatLedgerCost(TradeLedgerEntry entry, String currency) {
        if (entry.moneySpent() > 0.0 && entry.pointsSpent() > 0) {
            return MONEY_FMT.format(entry.moneySpent()) + " " + currency + " + " + entry.pointsSpent() + " pts";
        }
        if (entry.moneySpent() > 0.0) {
            return MONEY_FMT.format(entry.moneySpent()) + " " + currency;
        }
        if (entry.pointsSpent() > 0) {
            return entry.pointsSpent() + " pts";
        }
        return messages.getRaw("command.history-item-cost", "Items");
    }
}
