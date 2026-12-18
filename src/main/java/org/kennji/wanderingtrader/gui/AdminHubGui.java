package org.kennji.wanderingtrader.gui;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.economy.EconomyGateway;
import org.kennji.wanderingtrader.model.TraderSchedule;
import org.kennji.wanderingtrader.service.SpawnWaveEngine;
import org.kennji.wanderingtrader.service.TraderBrainController;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderVisualService;
import org.kennji.wanderingtrader.util.Permissions;

import java.io.File;
import java.util.Map;
import java.util.Objects;

public final class AdminHubGui {
    private final JavaPlugin plugin;
    private final GuiTheme theme;
    private final TraderLifecycleService lifecycle;
    private final SpawnWaveEngine spawnEngine;
    private final TraderVisualService visualService;
    private final TraderBrainController brainController;
    private final EconomyGateway economy;
    private final Runnable reloadAction;

    private TemplateListGui templateListGui;
    private InstancesMonitorGui instancesMonitorGui;
    private ScheduleEditorGui scheduleEditorGui;
    private YamlPresetsGui yamlPresetsGui;

    public AdminHubGui(
            JavaPlugin plugin,
            GuiTheme theme,
            TraderLifecycleService lifecycle,
            SpawnWaveEngine spawnEngine,
            TraderVisualService visualService,
            TraderBrainController brainController,
            EconomyGateway economy,
            Runnable reloadAction
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.spawnEngine = Objects.requireNonNull(spawnEngine, "spawnEngine");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.brainController = Objects.requireNonNull(brainController, "brainController");
        this.economy = Objects.requireNonNull(economy, "economy");
        this.reloadAction = Objects.requireNonNull(reloadAction, "reloadAction");
    }

    public void attachSubMenus(
            TemplateListGui templateListGui,
            InstancesMonitorGui instancesMonitorGui,
            ScheduleEditorGui scheduleEditorGui,
            YamlPresetsGui yamlPresetsGui
    ) {
        this.templateListGui = templateListGui;
        this.instancesMonitorGui = instancesMonitorGui;
        this.scheduleEditorGui = scheduleEditorGui;
        this.yamlPresetsGui = yamlPresetsGui;
    }

    public void open(Player player) {
        String title = theme.formatTitle("admin-hub.title", Map.of());
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("admin-hub"), true)
                .permission(Permissions.ADMIN);

        spec.dynamic(theme.slot("admin-hub.templates.slot", 11),
                s -> theme.renderItem("admin-hub.templates",
                        Map.of("templates", Integer.toString(lifecycle.templates().size())), Map.of()),
                click -> {
                    if (templateListGui != null) {
                        templateListGui.open(click.player(), 1, TemplateListGui.FilterMode.ALL);
                    }
                });

        spec.dynamic(theme.slot("admin-hub.instances.slot", 13),
                s -> theme.renderItem("admin-hub.instances",
                        Map.of("instances", Integer.toString(lifecycle.instances().size())), Map.of()),
                click -> {
                    if (instancesMonitorGui != null) {
                        instancesMonitorGui.open(click.player(), 1);
                    }
                });

        long activeSchedules = spawnEngine.schedules().stream().filter(TraderSchedule::enabled).count();
        int totalSchedules = spawnEngine.schedules().size();
        spec.dynamic(theme.slot("admin-hub.schedules.slot", 15),
                s -> theme.renderItem("admin-hub.schedules", Map.of(
                        "schedules_active", Long.toString(activeSchedules),
                        "schedules_total", Integer.toString(totalSchedules)
                ), Map.of()),
                click -> {
                    if (scheduleEditorGui != null) {
                        scheduleEditorGui.open(click.player(), 1);
                    }
                });

        int presetCount = countYamlFiles(new File(plugin.getDataFolder(), "traders"));
        spec.dynamic(theme.slot("admin-hub.presets.slot", 29),
                s -> theme.renderItem("admin-hub.presets",
                        Map.of("presets", Integer.toString(presetCount)), Map.of()),
                click -> {
                    if (yamlPresetsGui != null) {
                        yamlPresetsGui.open(click.player(), 1);
                    }
                });

        spec.slot(theme.slot("admin-hub.reload.slot", 31),
                s -> theme.renderItem("admin-hub.reload", Map.of(), Map.of()),
                click -> {
                    reloadAction.run();
                    theme.messages().send(click.player(), "common.reloaded");
                    open(click.player());
                }, Permissions.RELOAD, 1000L);

        spec.dynamic(theme.slot("admin-hub.health.slot", 33),
                s -> theme.renderItem("admin-hub.health", Map.of(
                        "templates", Integer.toString(lifecycle.templates().size()),
                        "instances", Integer.toString(lifecycle.instances().size()),
                        "nms", brainController.pathfinderLabel(),
                        "protocol", "Paper",
                        "economy", economy.providerSummary(),
                        "nspe", Integer.toString(visualService.activeEffectSessionCount())
                ), Map.of()),
                null);

        theme.addCloseButton(spec, "admin-hub", 40);
        theme.guiManager().open(player, spec.build(), Map.of());
    }

    private static int countYamlFiles(File dir) {
        if (!dir.isDirectory()) {
            return 0;
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".yml") || name.endsWith(".yaml"));
        return files == null ? 0 : files.length;
    }
}
