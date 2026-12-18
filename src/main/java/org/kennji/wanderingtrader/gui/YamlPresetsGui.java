package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.config.TemplateYamlCodec;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.io.File;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class YamlPresetsGui {
    private final JavaPlugin plugin;
    private final GuiTheme theme;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final TemplateYamlCodec codec;
    private final AdminHubGui adminHub;

    public YamlPresetsGui(
            JavaPlugin plugin,
            GuiTheme theme,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            TemplateYamlCodec codec,
            AdminHubGui adminHub
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.codec = Objects.requireNonNull(codec, "codec");
        this.adminHub = Objects.requireNonNull(adminHub, "adminHub");
    }

    public void open(Player player, int requestedPage) {
        Map<String, YamlConfiguration> files = loadTradersDirectory(new File(plugin.getDataFolder(), "traders"));
        List<Map.Entry<String, YamlConfiguration>> list = files.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .toList();
        int[] contentSlots = theme.contentSlots("presets");
        int pages = GuiTheme.totalPages(list.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));

        String title = theme.formatTitle("presets.title",
                Map.of("page", Integer.toString(page), "pages", Integer.toString(pages)));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("presets"), true).permission(Permissions.IMPORT_EXPORT);

        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int idx = start + i;
            if (idx >= list.size()) {
                break;
            }
            Map.Entry<String, YamlConfiguration> entry = list.get(idx);
            TraderTemplate decoded = codec.decode(entry.getKey(), entry.getValue()).template();
            boolean inDb = lifecycle.templateBySlug(decoded.slug()).isPresent();
            Component dbStatus = theme.messages().parse(theme.str(
                    inDb ? "presets.in-db" : "presets.not-in-db",
                    inDb ? "<green>In DB</green>" : "<yellow>Not Imported</yellow>"));
            spec.dynamic(contentSlots[i],
                    s -> theme.renderItem("presets.entry", Map.of(
                            "file", entry.getKey(),
                            "slug", decoded.slug()
                    ), Map.of("db_status", dbStatus)),
                    click -> lifecycle.importTemplateYaml(entry.getKey(), true).thenAccept(res ->
                            scheduler.runSync(() -> {
                                if (res.template() != null) {
                                    theme.messages().send(click.player(), "command.imported",
                                            Map.of("file", entry.getKey()),
                                            Map.of("name", theme.messages().parse(res.template().displayName())));
                                }
                                open(click.player(), page);
                            })));
        }

        theme.addBackButton(spec, "presets", 46, adminHub::open);
        spec.dynamic(theme.slot("presets.refresh.slot", 49),
                s -> theme.renderItem("presets.refresh", Map.of(), Map.of()),
                click -> open(click.player(), page));
        theme.addCloseButton(spec, "presets", 50);
        theme.addPagination(spec, "presets", page, pages, next -> open(player, next));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }

    private static Map<String, YamlConfiguration> loadTradersDirectory(File dir) {
        Map<String, YamlConfiguration> result = new LinkedHashMap<>();
        if (!dir.isDirectory()) {
            return result;
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".yml") || name.endsWith(".yaml"));
        if (files == null) {
            return result;
        }
        for (File f : files) {
            result.put(f.getName(), YamlConfiguration.loadConfiguration(f));
        }
        return result;
    }
}
