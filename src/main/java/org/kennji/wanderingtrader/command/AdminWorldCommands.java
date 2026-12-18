package org.kennji.wanderingtrader.command;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.economy.EconomyGateway;
import org.kennji.wanderingtrader.gui.InstancesMonitorGui;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderSchedule;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.SpawnLocationFinder;
import org.kennji.wanderingtrader.service.SpawnWaveEngine;
import org.kennji.wanderingtrader.service.TraderBrainController;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderRadarService;
import org.kennji.wanderingtrader.service.TraderVisualService;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class AdminWorldCommands {
    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final SpawnWaveEngine spawnEngine;
    private final TraderVisualService visualService;
    private final TraderBrainController brainController;
    private final TraderRadarService radarService;
    private final EconomyGateway economy;
    private final InstancesMonitorGui instancesGui;
    private final Runnable reloadAction;

    public AdminWorldCommands(
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            SpawnWaveEngine spawnEngine,
            TraderVisualService visualService,
            TraderBrainController brainController,
            TraderRadarService radarService,
            EconomyGateway economy,
            InstancesMonitorGui instancesGui,
            Runnable reloadAction
    ) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.spawnEngine = Objects.requireNonNull(spawnEngine, "spawnEngine");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.brainController = Objects.requireNonNull(brainController, "brainController");
        this.radarService = Objects.requireNonNull(radarService, "radarService");
        this.economy = Objects.requireNonNull(economy, "economy");
        this.instancesGui = Objects.requireNonNull(instancesGui, "instancesGui");
        this.reloadAction = Objects.requireNonNull(reloadAction, "reloadAction");
    }

    public void registerInto(Map<String, SubCommand> primary, Map<String, SubCommand> dispatch) {
        register(primary, dispatch, "spawn", spawnCommand());
        register(primary, dispatch, "wave", waveCommand());
        register(primary, dispatch, "restock", restockCommand());
        register(primary, dispatch, "despawn", despawnCommand());
        register(primary, dispatch, "tp", tpCommand());
        register(primary, dispatch, "reload", reloadCommand());
        register(primary, dispatch, "health", healthCommand());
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

    private SubCommand spawnCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.SPAWN;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "command.spawn-failed");
                    return;
                }
                String id = args[0];
                TraderTemplate template = lifecycle.resolveTemplate(id);
                if (template == null) {
                    messages.send(sender, "common.invalid-id", Map.of("id", id));
                    return;
                }
                Location targetLoc = resolveSpawnLocation(sender, args);
                if (targetLoc == null) {
                    messages.send(sender, "command.spawn-failed");
                    return;
                }
                PluginSettings.Snapshot cfg = settings.get();
                Location safe = SpawnLocationFinder.findSafeManualLocation(targetLoc, cfg.manualSearchRadius(), cfg);
                if (safe == null) {
                    messages.send(sender, "command.spawn-failed");
                    return;
                }
                lifecycle.spawnInternal(template, safe, TraderInstance.SpawnSource.MANUAL, cfg.manualSpawnsUseLifetime())
                        .thenAccept(inst -> scheduler.runSync(() -> {
                            if (inst == null) {
                                messages.send(sender, "command.spawn-failed");
                            } else {
                                messages.send(sender, "command.spawned",
                                        Map.of("entity", IdMatcher.shortId(inst.entityId())),
                                        Map.of("name", messages.parse(template.displayName())));
                            }
                        }));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                if (args.length == 1) {
                    return suggestTemplates(args[0]);
                }
                if (args.length == 2) {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    List<String> worlds = new ArrayList<>();
                    for (World w : Bukkit.getWorlds()) {
                        if (w.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                            worlds.add(w.getName());
                        }
                    }
                    return worlds;
                }
                return List.of();
            }
        };
    }

    private Location resolveSpawnLocation(CommandSender sender, String[] args) {
        if (args.length >= 5) {
            World world = Bukkit.getWorld(args[1]);
            if (world == null) {
                return null;
            }
            try {
                double x = Double.parseDouble(args[2]);
                double y = Double.parseDouble(args[3]);
                double z = Double.parseDouble(args[4]);
                return new Location(world, x, y, z);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return sender instanceof Player p ? p.getLocation() : null;
    }

    private SubCommand waveCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.SCHEDULE;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "command.spawn-failed");
                    return;
                }
                String target = args[0];
                int spawned = spawnEngine.triggerWaveNow(target);
                messages.send(sender, "command.wave-triggered", Map.of(
                        "target", target,
                        "count", Integer.toString(spawned)
                ));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestWaveTargets(args[0]) : List.of();
            }
        };
    }

    private SubCommand restockCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.RESTOCK;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                if (args.length < 1) {
                    messages.send(sender, "command.instance-not-found");
                    return;
                }
                String target = args[0];
                if ("all".equalsIgnoreCase(target)) {
                    List<TraderInstance> all = List.copyOf(lifecycle.instances());
                    for (TraderInstance inst : all) {
                        lifecycle.restockInstance(inst.entityId());
                    }
                    messages.send(sender, "command.restocked", Map.of("count", Integer.toString(all.size())));
                    return;
                }
                TraderInstance inst = lifecycle.resolveInstance(target);
                if (inst == null) {
                    messages.send(sender, "command.instance-not-found");
                    return;
                }
                lifecycle.restockInstance(inst.entityId()).thenAccept(ok -> scheduler.runSync(() ->
                        messages.send(sender, "command.restocked",
                                Map.of("count", Boolean.TRUE.equals(ok) ? "1" : "0"))));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestInstancesOrAll(args[0]) : List.of();
            }
        };
    }

    private SubCommand despawnCommand() {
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
                    messages.send(sender, "command.instance-not-found");
                    return;
                }
                String target = args[0];
                if ("all".equalsIgnoreCase(target)) {
                    List<TraderInstance> all = List.copyOf(lifecycle.instances());
                    for (TraderInstance inst : all) {
                        lifecycle.despawnTrader(inst.entityId());
                    }
                    messages.send(sender, "command.despawned", Map.of("count", Integer.toString(all.size())));
                    return;
                }
                TraderInstance inst = lifecycle.resolveInstance(target);
                if (inst == null) {
                    messages.send(sender, "command.instance-not-found");
                    return;
                }
                lifecycle.despawnTrader(inst.entityId()).thenAccept(ok -> scheduler.runSync(() ->
                        messages.send(sender, "command.despawned",
                                Map.of("count", Boolean.TRUE.equals(ok) ? "1" : "0"))));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestInstancesOrAll(args[0]) : List.of();
            }
        };
    }

    private SubCommand tpCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.TELEPORT;
            }

            @Override
            public boolean playerOnly() {
                return true;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                Player player = (Player) sender;
                String prefix = args.length > 0 ? args[0] : null;
                if (prefix == null || prefix.isBlank()) {
                    instancesGui.open(player, 1);
                    return;
                }
                TraderInstance inst = lifecycle.resolveInstance(prefix);
                if (inst == null) {
                    messages.send(player, "command.instance-not-found");
                    return;
                }
                Entity entity = Bukkit.getEntity(inst.entityId());
                World world = Bukkit.getWorld(inst.worldName());
                Location dest = entity != null ? entity.getLocation()
                        : (world != null ? new Location(world, inst.x(), inst.y(), inst.z()) : null);
                if (dest == null) {
                    messages.send(player, "editor.missing-entity");
                    return;
                }
                player.teleport(dest);
                Component name = lifecycle.template(inst.templateId())
                        .map(t -> messages.parse(t.displayName()))
                        .orElseGet(() -> messages.getMessage("common.unknown-trader"));
                messages.send(player, "editor.teleported", Map.of(), Map.of("name", name));
            }

            @Override
            public List<String> tabComplete(CommandSender sender, String[] args) {
                return args.length == 1 ? suggestInstances(args[0]) : List.of();
            }
        };
    }

    private SubCommand reloadCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.RELOAD;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                reloadAction.run();
                messages.send(sender, "common.reloaded");
            }
        };
    }

    private SubCommand healthCommand() {
        return new SubCommand() {
            @Override
            public String permission() {
                return Permissions.ADMIN;
            }

            @Override
            public boolean playerOnly() {
                return false;
            }

            @Override
            public void execute(CommandSender sender, String[] args) {
                messages.send(sender, "command.health-header");
                Component status = messages.parse(lifecycle.isReady() ? "<green>READY</green>" : "<red>LOCKED</red>");
                Map<String, String> strArgs = Map.of(
                        "templates", Integer.toString(lifecycle.templates().size()),
                        "instances", Integer.toString(lifecycle.instances().size()),
                        "schedules", Integer.toString(spawnEngine.schedules().size()),
                        "nspe", Integer.toString(visualService.activeEffectSessionCount()),
                        "radars", Integer.toString(radarService.activeRadarCount()),
                        "nms", brainController.pathfinderLabel(),
                        "protocol", "Paper",
                        "economy", economy.providerSummary()
                );
                Map<String, Component> compArgs = Map.of("status", status);
                for (String raw : messages.getRawList("command.health-lines")) {
                    sender.sendMessage(messages.parse(raw, strArgs, compArgs));
                }
            }
        };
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

    private List<String> suggestWaveTargets(String prefix) {
        int cap = settings.get().maxCommandSuggestions();
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (TraderSchedule sched : spawnEngine.schedules()) {
            if (out.size() >= cap) {
                break;
            }
            if (sched.scheduleId().toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(sched.scheduleId());
            }
        }
        for (String slug : suggestTemplates(prefix)) {
            if (out.size() >= cap) {
                break;
            }
            if (!out.contains(slug)) {
                out.add(slug);
            }
        }
        return out;
    }

    private List<String> suggestInstances(String prefix) {
        int cap = settings.get().maxCommandSuggestions();
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (TraderInstance inst : lifecycle.instances()) {
            if (out.size() >= cap) {
                break;
            }
            String id = IdMatcher.shortId(inst.entityId());
            if (id.startsWith(lower)) {
                out.add(id);
            }
        }
        return out;
    }

    private List<String> suggestInstancesOrAll(String prefix) {
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if ("all".startsWith(lower)) {
            out.add("all");
        }
        out.addAll(suggestInstances(prefix));
        return out;
    }
}
