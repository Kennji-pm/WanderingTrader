package org.kennji.wanderingtrader.command;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.gui.AdminHubGui;
import org.kennji.wanderingtrader.gui.TemplateEditorGui;
import org.kennji.wanderingtrader.gui.TemplateListGui;
import org.kennji.wanderingtrader.gui.TradeOfferListGui;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.WaypointNode;
import org.kennji.wanderingtrader.service.StockUsageService;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderLifecycleService.ImportStatus;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.io.File;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class AdminTemplateCommands {
    private static final DecimalFormat CHANCE_FMT = new DecimalFormat("0.##");

    private final JavaPlugin plugin;
    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final StockUsageService usageService;
    private final AdminHubGui adminHubGui;
    private final TemplateListGui templateListGui;
    private final TemplateEditorGui editorGui;
    private final TradeOfferListGui offerListGui;

    public AdminTemplateCommands(
            JavaPlugin plugin,
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            StockUsageService usageService,
            AdminHubGui adminHubGui,
            TemplateListGui templateListGui,
            TemplateEditorGui editorGui,
            TradeOfferListGui offerListGui
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
        this.adminHubGui = Objects.requireNonNull(adminHubGui, "adminHubGui");
        this.templateListGui = Objects.requireNonNull(templateListGui, "templateListGui");
        this.editorGui = Objects.requireNonNull(editorGui, "editorGui");
        this.offerListGui = Objects.requireNonNull(offerListGui, "offerListGui");
    }

    public void registerInto(Map<String, SubCommand> primary, Map<String, SubCommand> dispatch) {
        register(primary, dispatch, "admin", adminCommand());
        register(primary, dispatch, "create", createCommand());
        register(primary, dispatch, "edit", editCommand());
        register(primary, dispatch, "offers", offersCommand());
        register(primary, dispatch, "rename", renameCommand());
        register(primary, dispatch, "delete", deleteCommand());
        register(primary, dispatch, "list", listCommand());
        register(primary, dispatch, "info", infoCommand());
        register(primary, dispatch, "waypoint", waypointCommand());
        register(primary, dispatch, "usage", usageCommand());
        register(primary, dispatch, "resetusage", resetUsageCommand());
        register(primary, dispatch, "import", importCommand());
        register(primary, dispatch, "export", exportCommand());
    }

    private static void register(
            Map<String, SubCommand> primary,
            Map<String, SubCommand> dispatch,
            String name,
            SubCommand sub
    ) {
        primary.put(name, sub);
        dispatch.put(name, sub);
    }

    private SubCommand adminCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.ADMIN;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                adminHubGui.open((Player) sender);
            }
        };
    }

    private SubCommand createCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.CREATE;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-slug");
                    return;
                }
                String slug = TraderTemplate.normalizeSlug(args[0]);
                if (slug.isEmpty()) {
                    messages.send(sender, "common.invalid-slug");
                    return;
                }
                String rawName = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim() : null;
                if (rawName != null && (rawName.isEmpty() || rawName.length() > 255)) {
                    messages.send(sender, "common.invalid-name");
                    return;
                }
                lifecycle.createTemplate(slug, rawName).thenAccept(created -> scheduler.runSync(() -> {
                    if (created.isEmpty()) {
                        messages.send(sender, "command.duplicate-slug", Map.of("slug", slug));
                        return;
                    }
                    TraderTemplate t = created.get();
                    messages.send(sender, "command.created",
                            Map.of("slug", t.slug(), "id", IdMatcher.shortId(t.id())),
                            Map.of("name", messages.parse(t.displayName())));
                }));
            }
        };
    }

    private SubCommand editCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                Player player = (Player) sender;
                if (args.length == 0 || args[0].isBlank()) {
                    templateListGui.open(player, 1, TemplateListGui.FilterMode.ALL);
                    return;
                }
                TraderTemplate t = resolveOrFail(player, args[0]);
                if (t != null) {
                    editorGui.open(player, t.id());
                }
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private SubCommand offersCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-id", Map.of("id", ""));
                    return;
                }
                Player player = (Player) sender;
                TraderTemplate t = resolveOrFail(player, args[0]);
                if (t != null) {
                    offerListGui.open(player, t.id(), 1);
                }
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private SubCommand renameCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 2) {
                    messages.send(sender, "common.invalid-name");
                    return;
                }
                TraderTemplate t = resolveOrFail(sender, args[0]);
                if (t == null) {
                    return;
                }
                String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
                if (name.isEmpty() || name.length() > 255) {
                    messages.send(sender, "common.invalid-name");
                    return;
                }
                long rev = t.revision();
                TraderTemplate copy = t.copy();
                copy.displayName(name);
                lifecycle.saveTemplate(copy, rev).thenAccept(ok -> scheduler.runSync(() -> {
                    if (Boolean.TRUE.equals(ok)) {
                        messages.send(sender, "command.renamed", Map.of(), Map.of("name", messages.parse(name)));
                    } else {
                        messages.send(sender, "common.stale-data");
                    }
                }));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private SubCommand deleteCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.REMOVE;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-id", Map.of("id", ""));
                    return;
                }
                TraderTemplate t = resolveOrFail(sender, args[0]);
                if (t == null) {
                    return;
                }
                lifecycle.deleteTemplate(t).thenAccept(ok -> scheduler.runSync(() -> {
                    if (Boolean.TRUE.equals(ok)) {
                        messages.send(sender, "command.deleted", Map.of(), Map.of("name", messages.parse(t.displayName())));
                    } else {
                        messages.send(sender, "common.stale-data");
                    }
                }));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private SubCommand listCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                List<TraderTemplate> all = lifecycle.templates();
                messages.send(sender, "command.list-header", Map.of("count", Integer.toString(all.size())));
                if (all.isEmpty()) {
                    messages.send(sender, "command.list-empty");
                    return;
                }
                for (TraderTemplate t : all) {
                    messages.send(sender, "command.list-entry", Map.of(
                            "slug", t.slug(),
                            "offers", Integer.toString(t.offers().size()),
                            "instances", Integer.toString(lifecycle.instanceCountForTemplate(t.id()))
                    ), Map.of(
                            "name", messages.parse(t.displayName()),
                            "rarity", rarityComponent(t)
                    ));
                }
            }
        };
    }

    private SubCommand infoCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-id", Map.of("id", ""));
                    return;
                }
                TraderTemplate t = resolveOrFail(sender, args[0]);
                if (t == null) {
                    return;
                }
                PluginSettings.Snapshot cfg = settings.get();
                double chancePct = (t.randomChance() < 0 ? cfg.defaultRandomChance() : t.randomChance()) * 100.0;
                int interval = t.randomIntervalSeconds() > 0 ? t.randomIntervalSeconds() : cfg.defaultRandomIntervalSeconds();
                messages.send(sender, "command.info-header", Map.of(), Map.of("name", messages.parse(t.displayName())));
                Map<String, String> strArgs = Map.ofEntries(
                        Map.entry("slug", t.slug()),
                        Map.entry("id", IdMatcher.shortId(t.id())),
                        Map.entry("mode", t.tradeMode().name()),
                        Map.entry("behavior", t.behaviorProfile().name()),
                        Map.entry("radius", Integer.toString(t.wanderRadius())),
                        Map.entry("offers", Integer.toString(t.offers().size())),
                        Map.entry("pool", t.offerPoolMode().name() + "(" + (t.offerPoolSize() <= 0 ? "all" : t.offerPoolSize()) + ")"),
                        Map.entry("instances", Integer.toString(lifecycle.instanceCountForTemplate(t.id()))),
                        Map.entry("interval", Integer.toString(interval)),
                        Map.entry("chance", CHANCE_FMT.format(chancePct)),
                        Map.entry("global_uses", Integer.toString(usageService.globalUses(t.id())))
                );
                Map<String, Component> compArgs = Map.of(
                        "rarity", rarityComponent(t),
                        "ai", messages.getMessage(t.aiEnabled() ? "editor.toggle-on" : "editor.toggle-off"),
                        "random", messages.getMessage(t.randomSpawnEnabled() ? "editor.toggle-on" : "editor.toggle-off"),
                        "lifetime", t.lifetimeMinutes() <= 0 ? messages.getMessage("common.inherit") : Component.text(t.lifetimeMinutes() + "m"),
                        "restock", t.restockIntervalMinutes() <= 0 ? messages.getMessage("common.none") : Component.text(t.restockIntervalMinutes() + "m"),
                        "global_limit", t.globalMaxTrades() <= 0 ? messages.getMessage("common.unlimited") : Component.text(Integer.toString(t.globalMaxTrades())),
                        "player_limit", t.playerMaxTrades() <= 0 ? messages.getMessage("common.unlimited") : Component.text(Integer.toString(t.playerMaxTrades()))
                );
                for (String raw : messages.getRawList("command.info-lines")) {
                    sender.sendMessage(messages.parse(raw, strArgs, compArgs));
                }
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private SubCommand waypointCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 2) {
                    messages.send(sender, "command.waypoint-empty");
                    return;
                }
                String sub = args[0].toLowerCase(Locale.ROOT);
                TraderTemplate t = resolveOrFail(sender, args[1]);
                if (t == null) {
                    return;
                }
                switch (sub) {
                    case "add" -> {
                        if (!(sender instanceof Player p)) {
                            messages.send(sender, "common.player-only");
                            return;
                        }
                        int pause = 5;
                        if (args.length >= 3) {
                            try {
                                pause = Math.max(0, Math.min(3600, Integer.parseInt(args[2])));
                            } catch (NumberFormatException ex) {
                                messages.send(p, "common.invalid-number", Map.of("value", args[2]));
                                return;
                            }
                        }
                        Location loc = p.getLocation();
                        List<WaypointNode> next = new ArrayList<>(t.waypoints());
                        next.add(new WaypointNode(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), pause));
                        long rev = t.revision();
                        TraderTemplate copy = t.copy();
                        copy.waypoints(next);
                        lifecycle.saveTemplate(copy, rev).thenAccept(ok -> scheduler.runSync(() -> {
                            if (Boolean.TRUE.equals(ok)) {
                                messages.send(p, "command.waypoint-added", Map.of(
                                        "index", Integer.toString(next.size()),
                                        "x", Integer.toString(loc.getBlockX()),
                                        "y", Integer.toString(loc.getBlockY()),
                                        "z", Integer.toString(loc.getBlockZ())
                                ), Map.of("name", messages.parse(copy.displayName())));
                            } else {
                                messages.send(p, "common.stale-data");
                            }
                        }));
                    }
                    case "clear" -> {
                        int count = t.waypoints().size();
                        long rev = t.revision();
                        TraderTemplate copy = t.copy();
                        copy.waypoints(List.of());
                        lifecycle.saveTemplate(copy, rev).thenAccept(ok -> scheduler.runSync(() ->
                                messages.send(sender, Boolean.TRUE.equals(ok) ? "command.waypoint-cleared" : "common.stale-data",
                                        Map.of("count", Integer.toString(count)),
                                        Map.of("name", messages.parse(copy.displayName())))));
                    }
                    case "list" -> {
                        if (t.waypoints().isEmpty()) {
                            messages.send(sender, "command.waypoint-empty");
                            return;
                        }
                        for (int i = 0; i < t.waypoints().size(); i++) {
                            WaypointNode node = t.waypoints().get(i);
                            messages.send(sender, "command.waypoint-entry", Map.of(
                                    "index", Integer.toString(i + 1),
                                    "world", node.worldName(),
                                    "x", Integer.toString((int) Math.floor(node.x())),
                                    "y", Integer.toString((int) Math.floor(node.y())),
                                    "z", Integer.toString((int) Math.floor(node.z())),
                                    "pause", Integer.toString(node.pauseSeconds())
                            ));
                        }
                    }
                    default -> messages.send(sender, "command.waypoint-empty");
                }
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                if (args.length == 1) {
                    String prefix = args[0].toLowerCase(Locale.ROOT);
                    List<String> out = new ArrayList<>();
                    for (String op : List.of("add", "clear", "list")) {
                        if (op.startsWith(prefix)) {
                            out.add(op);
                        }
                    }
                    return out;
                }
                if (args.length == 2) {
                    return suggestTemplates(args[1]);
                }
                return List.of();
            }
        };
    }

    private SubCommand usageCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.EDIT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-id", Map.of("id", ""));
                    return;
                }
                TraderTemplate t = resolveOrFail(sender, args[0]);
                if (t == null) {
                    return;
                }
                String unlimited = messages.getRaw("common.unlimited", "Unlimited");
                messages.send(sender, "command.usage-header", Map.of(
                        "used", Integer.toString(usageService.globalUses(t.id())),
                        "limit", t.globalMaxTrades() <= 0 ? unlimited : Integer.toString(t.globalMaxTrades())
                ), Map.of("name", messages.parse(t.displayName())));
                if (args.length >= 2 && !args[1].isBlank()) {
                    String target = args[1];
                    UUID pUuid = resolvePlayerUuid(target);
                    if (pUuid == null) {
                        messages.send(sender, "common.invalid-player", Map.of("player", target));
                        return;
                    }
                    messages.send(sender, "command.usage-player", Map.of(
                            "player", target,
                            "used", Integer.toString(usageService.playerUses(t.id(), pUuid)),
                            "limit", t.playerMaxTrades() <= 0 ? unlimited : Integer.toString(t.playerMaxTrades())
                    ));
                }
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private SubCommand resetUsageCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.RESET_USAGE;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-id", Map.of("id", ""));
                    return;
                }
                TraderTemplate t = resolveOrFail(sender, args[0]);
                if (t == null) {
                    return;
                }
                String target = args.length >= 2 ? args[1] : null;
                Component name = messages.parse(t.displayName());
                if (target == null || "all".equalsIgnoreCase(target)) {
                    usageService.resetAllUsage(t.id()).thenRun(() -> scheduler.runSync(() ->
                            messages.send(sender, "command.usage-reset-all", Map.of(), Map.of("name", name))));
                    return;
                }
                if ("global".equalsIgnoreCase(target)) {
                    usageService.resetGlobalUsage(t.id()).thenRun(() -> scheduler.runSync(() ->
                            messages.send(sender, "command.usage-reset-global", Map.of(), Map.of("name", name))));
                    return;
                }
                UUID pUuid = resolvePlayerUuid(target);
                if (pUuid == null) {
                    messages.send(sender, "common.invalid-player", Map.of("player", target));
                    return;
                }
                usageService.resetPlayerUsage(t.id(), pUuid).thenRun(() -> scheduler.runSync(() ->
                        messages.send(sender, "command.usage-reset-player", Map.of("player", target), Map.of("name", name))));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                if (args.length == 1) {
                    return suggestTemplates(args[0]);
                }
                if (args.length == 2) {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    List<String> out = new ArrayList<>();
                    for (String opt : List.of("all", "global")) {
                        if (opt.startsWith(prefix)) {
                            out.add(opt);
                        }
                    }
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                            out.add(p.getName());
                        }
                    }
                    return out;
                }
                return List.of();
            }
        };
    }

    private SubCommand importCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.IMPORT_EXPORT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "command.import-not-found", Map.of("file", ""));
                    return;
                }
                String file = args[0];
                String mode = args.length >= 2 ? args[1] : "";
                boolean overwrite = "--overwrite".equalsIgnoreCase(mode) || "true".equalsIgnoreCase(mode);
                lifecycle.importTemplateYaml(file, overwrite).thenAccept(res -> scheduler.runSync(() -> {
                    if (res.status() == ImportStatus.NOT_FOUND) {
                        messages.send(sender, "command.import-not-found", Map.of("file", res.filePath()));
                    } else if (res.status() == ImportStatus.CONFLICT) {
                        messages.send(sender, "command.import-conflict", Map.of("slug", res.template().slug()));
                    } else if (res.template() != null) {
                        messages.send(sender, "command.imported", Map.of("file", res.filePath()),
                                Map.of("name", messages.parse(res.template().displayName())));
                    }
                }));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                if (args.length == 1) {
                    return suggestPresets(args[0]);
                }
                if (args.length == 2 && "--overwrite".startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    return List.of("--overwrite");
                }
                return List.of();
            }
        };
    }

    private SubCommand exportCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.IMPORT_EXPORT;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "common.invalid-id", Map.of("id", ""));
                    return;
                }
                TraderTemplate t = resolveOrFail(sender, args[0]);
                if (t == null) {
                    return;
                }
                lifecycle.exportTemplateYaml(t);
                messages.send(sender, "command.exported", Map.of("file", t.slug()),
                        Map.of("name", messages.parse(t.displayName())));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestTemplates(args[0]) : List.of();
            }
        };
    }

    private TraderTemplate resolveOrFail(CommandSender sender, String input) {
        TraderTemplate t = lifecycle.resolveTemplate(input);
        if (t == null) {
            messages.send(sender, "common.invalid-id", Map.of("id", input));
        }
        return t;
    }

    private Component rarityComponent(TraderTemplate t) {
        return messages.getMessage("rarity." + t.rarity().name().toLowerCase(Locale.ROOT));
    }

    private List<String> suggestTemplates(String prefix) {
        int cap = settings.get().maxCommandSuggestions();
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (TraderTemplate t : lifecycle.templates()) {
            if (out.size() >= cap) {
                break;
            }
            if (t.slug().startsWith(lower)) {
                out.add(t.slug());
            }
        }
        return out;
    }

    private List<String> suggestPresets(String prefix) {
        int cap = settings.get().maxCommandSuggestions();
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        File dir = new File(plugin.getDataFolder(), "traders");
        File[] files = dir.isDirectory() ? dir.listFiles((d, name) -> name.endsWith(".yml") || name.endsWith(".yaml")) : null;
        if (files != null) {
            for (File f : files) {
                if (out.size() >= cap) {
                    break;
                }
                if (f.getName().toLowerCase(Locale.ROOT).startsWith(lower)) {
                    out.add(f.getName());
                }
            }
        }
        return out;
    }

    private static UUID resolvePlayerUuid(String nameOrUuid) {
        try {
            return UUID.fromString(nameOrUuid.trim());
        } catch (IllegalArgumentException ignored) {
        }
        Player online = Bukkit.getPlayerExact(nameOrUuid);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(nameOrUuid);
        return cached != null ? cached.getUniqueId() : null;
    }
}
