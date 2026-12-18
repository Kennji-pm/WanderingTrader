package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderRadarService;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TimeFormat;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class ActiveTradersDirectoryGui {
    private final GuiTheme theme;
    private final TraderLifecycleService lifecycle;
    private final TraderRadarService radar;

    public ActiveTradersDirectoryGui(
            GuiTheme theme,
            TraderLifecycleService lifecycle,
            TraderRadarService radar
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.radar = Objects.requireNonNull(radar, "radar");
    }

    public void open(Player player, int requestedPage) {
        if (!lifecycle.isReady()) {
            theme.messages().send(player, "common.not-ready");
            return;
        }
        List<TraderInstance> list = sortedInstances();
        int[] contentSlots = theme.contentSlots("directory");
        int pages = GuiTheme.totalPages(list.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));
        int infoSlot = theme.slot("directory.info.slot", 4);
        long refreshTicks = theme.config().getLong("directory.refresh-ticks", 20L);

        String title = theme.formatTitle("directory.title",
                Map.of("page", Integer.toString(page), "pages", Integer.toString(pages)));

        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("directory"), true)
                .permission(Permissions.BROWSE)
                .liveRefresh(refreshTicks, (viewer, session) -> refreshInPlace(viewer, session, contentSlots, infoSlot));

        spec.dynamic(theme.slot("directory.radar-clear.slot", 48),
                s -> theme.renderItem("directory.radar-clear", Map.of(), Map.of()),
                click -> {
                    radar.clearPlayer(click.player(), true);
                    refreshInPlace(click.player(), click.session(), contentSlots, infoSlot);
                });

        spec.dynamic(theme.slot("directory.refresh.slot", 49),
                s -> theme.renderItem("directory.refresh", Map.of(), Map.of()),
                click -> refreshInPlace(click.player(), click.session(), contentSlots, infoSlot));

        theme.addCloseButton(spec, "directory", 50);
        theme.addPagination(spec, "directory", page, pages, next -> open(player, next));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }

    private void refreshInPlace(Player player, GuiSpec.Session session, int[] contentSlots, int infoSlot) {
        List<TraderInstance> list = sortedInstances();
        int pages = GuiTheme.totalPages(list.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, session.intOr("page", 1)));
        long now = System.currentTimeMillis();

        UUID radarId = radar.targetInstance(player.getUniqueId()).map(TraderInstance::entityId).orElse(null);
        String infoSig = list.size() + "|" + radarId;
        session.setSlotIfChanged(infoSlot, infoSig, () -> theme.renderItem(
                "directory.info",
                Map.of("total", Integer.toString(list.size())),
                Map.of("radar_target", radarTargetComponent(player))));

        ItemStack background = session.spec().background();
        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int slot = contentSlots[i];
            int idx = start + i;
            if (idx >= list.size()) {
                session.setSlotIfChanged(slot, "EMPTY", () -> background == null ? null : background.clone());
                session.setClickHandler(slot, null);
                continue;
            }
            TraderInstance inst = list.get(idx);
            TraderTemplate t = lifecycle.template(inst.templateId()).orElse(null);
            String distText = formatDistance(player.getLocation(), inst);
            String countdown = TimeFormat.countdown(inst.despawnAt(), now);
            int offerCount = inst.activeOfferIds().isEmpty() && t != null ? t.offers().size() : inst.activeOfferIds().size();
            String sig = inst.entityId() + "|" + inst.worldName() + "|" + distText + "|" + countdown + "|" + offerCount;
            session.setSlotIfChanged(slot, sig, () -> renderEntry(inst, t, distText, countdown, offerCount));
            session.setClickHandler(slot, click -> {
                radar.enableTarget(click.player(), inst);
                refreshInPlace(click.player(), click.session(), contentSlots, infoSlot);
            });
        }
    }

    private List<TraderInstance> sortedInstances() {
        return lifecycle.instances().stream()
                .sorted(Comparator.comparing(TraderInstance::worldName).thenComparingLong(TraderInstance::spawnedAt))
                .toList();
    }

    private ItemStack renderEntry(TraderInstance inst, TraderTemplate t, String distText, String countdown, int offerCount) {
        Component name = t == null ? theme.messages().getMessage("common.unknown-trader") : theme.messages().parse(t.displayName());
        Component rarity = t == null ? Component.text("-") : theme.rarityComponent(t.rarity());
        return theme.renderItem("directory.entry",
                Map.of(
                        "world", inst.worldName(),
                        "distance", distText,
                        "x", Integer.toString((int) Math.floor(inst.x())),
                        "y", Integer.toString((int) Math.floor(inst.y())),
                        "z", Integer.toString((int) Math.floor(inst.z())),
                        "countdown", countdown,
                        "offers", Integer.toString(offerCount)
                ),
                Map.of("name", name, "rarity", rarity));
    }

    private Component radarTargetComponent(Player player) {
        return radar.targetInstance(player.getUniqueId())
                .flatMap(inst -> lifecycle.template(inst.templateId()))
                .map(t -> theme.messages().parse(t.displayName()))
                .orElseGet(() -> theme.messages().getMessage("common.none"));
    }

    private String formatDistance(Location loc, TraderInstance inst) {
        if (loc.getWorld() == null || !loc.getWorld().getName().equals(inst.worldName())) {
            return theme.str("directory.different-world", "Different World");
        }
        double dist = Math.hypot(loc.getX() - inst.x(), loc.getZ() - inst.z());
        return Math.round(dist) + "m";
    }
}
