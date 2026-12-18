package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;
import org.kennji.wanderingtrader.util.TimeFormat;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class InstancesMonitorGui {
    private final GuiTheme theme;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final AdminHubGui adminHub;

    public InstancesMonitorGui(
            GuiTheme theme,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            AdminHubGui adminHub
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.adminHub = Objects.requireNonNull(adminHub, "adminHub");
    }

    public void open(Player player, int requestedPage) {
        List<TraderInstance> list = lifecycle.instances().stream()
                .sorted(Comparator.comparing(TraderInstance::worldName).thenComparingLong(TraderInstance::spawnedAt))
                .toList();
        int[] contentSlots = theme.contentSlots("instances");
        int pages = GuiTheme.totalPages(list.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));

        String title = theme.formatTitle("instances.title",
                Map.of("page", Integer.toString(page), "pages", Integer.toString(pages)));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("instances"), true).permission(Permissions.ADMIN);

        long now = System.currentTimeMillis();
        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int idx = start + i;
            if (idx >= list.size()) {
                break;
            }
            TraderInstance inst = list.get(idx);
            spec.dynamic(contentSlots[i],
                    s -> renderInstanceItem(inst, now),
                    click -> handleInstanceClick(click.player(), inst, click.isShiftClick(), click.isRightClick(), page));
        }

        spec.slot(theme.slot("instances.restock-all.slot", 49),
                s -> theme.renderItem("instances.restock-all", Map.of(), Map.of()),
                click -> {
                    for (TraderInstance inst : list) {
                        lifecycle.restockInstance(inst.entityId());
                    }
                    theme.messages().send(click.player(), "command.restocked", Map.of("count", Integer.toString(list.size())));
                    open(click.player(), page);
                }, Permissions.RESTOCK, 500L);

        theme.addBackButton(spec, "instances", 46, adminHub::open);
        theme.addCloseButton(spec, "instances", 50);
        theme.addPagination(spec, "instances", page, pages, next -> open(player, next));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }

    private void handleInstanceClick(Player player, TraderInstance inst, boolean shift, boolean right, int page) {
        if (shift && right) {
            if (!player.hasPermission(Permissions.REMOVE)) {
                theme.messages().send(player, "common.no-permission");
                return;
            }
            lifecycle.despawnTrader(inst.entityId()).thenAccept(ok -> scheduler.runSync(() -> {
                theme.messages().send(player, "command.despawned", Map.of("count", Boolean.TRUE.equals(ok) ? "1" : "0"));
                open(player, page);
            }));
            return;
        }
        if (shift) {
            if (!player.hasPermission(Permissions.RESTOCK)) {
                theme.messages().send(player, "common.no-permission");
                return;
            }
            lifecycle.restockInstance(inst.entityId()).thenAccept(ok -> scheduler.runSync(() -> {
                theme.messages().send(player, "command.restocked", Map.of("count", Boolean.TRUE.equals(ok) ? "1" : "0"));
                open(player, page);
            }));
            return;
        }
        if (!player.hasPermission(Permissions.TELEPORT)) {
            theme.messages().send(player, "common.no-permission");
            return;
        }
        Entity entity = Bukkit.getEntity(inst.entityId());
        Location dest = entity != null ? entity.getLocation() : resolveLocation(inst);
        if (dest == null) {
            theme.messages().send(player, "editor.missing-entity");
            return;
        }
        player.teleport(dest);
        TraderTemplate template = lifecycle.template(inst.templateId()).orElse(null);
        Component name = template == null ? theme.messages().getMessage("common.unknown-trader") : theme.messages().parse(template.displayName());
        theme.messages().send(player, "editor.teleported", Map.of(), Map.of("name", name));
    }

    private ItemStack renderInstanceItem(TraderInstance inst, long now) {
        TraderTemplate t = lifecycle.template(inst.templateId()).orElse(null);
        Component name = t == null ? theme.messages().getMessage("common.unknown-trader") : theme.messages().parse(t.displayName());
        String sourceKey = "instances.source-" + inst.spawnSource().name().toLowerCase(Locale.ROOT);
        String sourceLabel = theme.str(sourceKey, inst.spawnSource().name());
        World world = Bukkit.getWorld(inst.worldName());
        boolean loaded = world != null && world.isChunkLoaded(((int) Math.floor(inst.x())) >> 4, ((int) Math.floor(inst.z())) >> 4);
        Component chunkStatus = theme.messages().parse(theme.str(loaded ? "instances.chunk-loaded" : "instances.chunk-unloaded", loaded ? "<green>Loaded</green>" : "<gray>Unloaded</gray>"));
        String noRestock = theme.messages().getRaw("common.none", "None");
        return theme.renderItem("instances.instance-item", Map.of(
                "entity", IdMatcher.shortId(inst.entityId()),
                "world", inst.worldName(),
                "x", Integer.toString((int) Math.floor(inst.x())),
                "y", Integer.toString((int) Math.floor(inst.y())),
                "z", Integer.toString((int) Math.floor(inst.z())),
                "source", sourceLabel,
                "countdown", TimeFormat.countdown(inst.despawnAt(), now),
                "restock", inst.nextRestockAt() <= 0L ? noRestock : TimeFormat.countdown(inst.nextRestockAt(), now)
        ), Map.of("name", name, "chunk_status", chunkStatus));
    }

    private static Location resolveLocation(TraderInstance inst) {
        World w = Bukkit.getWorld(inst.worldName());
        return w == null ? null : new Location(w, inst.x(), inst.y(), inst.z());
    }
}
