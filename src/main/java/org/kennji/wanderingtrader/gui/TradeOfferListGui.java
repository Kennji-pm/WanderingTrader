package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.TraderEntitySpawner;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class TradeOfferListGui {
    private static final DecimalFormat NUM_FMT = new DecimalFormat("0.##");

    private final GuiTheme theme;
    private final PluginSettings settings;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final TraderEntitySpawner spawner;
    private final TemplateEditorGui editorGui;
    private TradeOfferDetailGui detailGui;

    public TradeOfferListGui(
            GuiTheme theme,
            PluginSettings settings,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            TraderEntitySpawner spawner,
            TemplateEditorGui editorGui
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.editorGui = Objects.requireNonNull(editorGui, "editorGui");
    }

    public void attachDetailGui(TradeOfferDetailGui detailGui) {
        this.detailGui = detailGui;
    }

    public void open(Player player, UUID templateId, int requestedPage) {
        TraderTemplate template = lifecycle.template(templateId).orElse(null);
        if (template == null) {
            theme.messages().send(player, "common.invalid-id", Map.of("id", String.valueOf(templateId)));
            return;
        }
        List<TradeOffer> offers = template.offers();
        int[] contentSlots = theme.contentSlots("offers");
        int pages = GuiTheme.totalPages(offers.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));

        String title = theme.formatTitle("offers.title",
                Map.of("name", template.displayName(), "page", Integer.toString(page), "pages", Integer.toString(pages)));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("offers"), false).permission(Permissions.EDIT);

        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int offerIndex = start + i;
            if (offerIndex >= offers.size()) {
                break;
            }
            TradeOffer offer = offers.get(offerIndex);
            spec.dynamic(contentSlots[i],
                    s -> renderOfferEntry(offer),
                    click -> {
                        if (click.clickType() == ClickType.DROP || click.clickType() == ClickType.CONTROL_DROP) {
                            deleteOfferAt(click.player(), template, offerIndex, page);
                            return;
                        }
                        if (detailGui != null) {
                            detailGui.openExisting(click.player(), template.id(), offerIndex, page);
                        }
                    });
        }

        spec.dynamic(theme.slot("offers.add.slot", 49),
                s -> theme.renderItem("offers.add", Map.of(), Map.of()),
                click -> createDraftAndOpen(click.player(), template, page));

        theme.addBackButton(spec, "offers", 46, p -> editorGui.open(p, template.id()));
        theme.addCloseButton(spec, "offers", 53);
        theme.addPagination(spec, "offers", page, pages, next -> open(player, template.id(), next));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }

    private ItemStack renderOfferEntry(TradeOffer offer) {
        ItemStack stack = spawner.resolveResult(offer);
        List<Component> extra = theme.parseLines(
                theme.strList("offers.entry-lore"),
                Map.of(
                        "money", NUM_FMT.format(offer.costMoney()),
                        "points", Integer.toString(offer.costPoints()),
                        "max_uses", Integer.toString(offer.maxUses()),
                        "player_uses", Integer.toString(offer.playerMaxUses()),
                        "weight", NUM_FMT.format(offer.weight()),
                        "cooldown", Integer.toString(offer.cooldownSeconds())
                ),
                Map.of());
        theme.appendLore(stack, extra);
        return stack;
    }

    private void deleteOfferAt(Player player, TraderTemplate current, int offerIndex, int page) {
        List<TradeOffer> mutable = new ArrayList<>(current.offers());
        if (offerIndex < 0 || offerIndex >= mutable.size()) {
            open(player, current.id(), page);
            return;
        }
        mutable.remove(offerIndex);
        long rev = current.revision();
        TraderTemplate next = current.copy();
        next.offers(mutable);
        lifecycle.saveTemplate(next, rev).thenAccept(saved -> scheduler.runSync(() -> {
            if (Boolean.TRUE.equals(saved)) {
                theme.messages().send(player, "trade.saved",
                        Map.of("count", Integer.toString(mutable.size())),
                        Map.of("name", theme.messages().parse(next.displayName())));
            } else {
                theme.messages().send(player, "common.stale-data");
            }
            open(player, current.id(), page);
        }));
    }

    private void createDraftAndOpen(Player player, TraderTemplate template, int returnPage) {
        if (detailGui == null) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        ItemStack hand = player.getInventory().getItemInMainHand();
        ItemStack result = hand.getType().isAir() ? new ItemStack(Material.DIAMOND) : hand.clone();
        TradeOffer draft = new TradeOffer(
                UUID.randomUUID(),
                new ItemStack(Material.EMERALD, 4),
                null,
                result,
                null,
                0.0,
                cfg.defaultCurrency(),
                0,
                100.0,
                cfg.defaultMaxUsesPerOffer(),
                0,
                0,
                cfg.defaultPlayerExperienceReward(),
                cfg.defaultPriceMultiplier(),
                0.5,
                3.0,
                null,
                List.of()
        );
        detailGui.openDraft(player, template.id(), draft, -1, returnPage);
    }
}
