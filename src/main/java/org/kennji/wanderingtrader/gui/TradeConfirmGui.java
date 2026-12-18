package org.kennji.wanderingtrader.gui;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.economy.EconomyGateway;
import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.OfferPoolSelector;
import org.kennji.wanderingtrader.service.StockUsageService;
import org.kennji.wanderingtrader.service.TradeTransactionService;
import org.kennji.wanderingtrader.service.TraderEntitySpawner;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.Permissions;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class TradeConfirmGui {
    private final GuiTheme theme;
    private final PluginSettings settings;
    private final TraderLifecycleService lifecycle;
    private final StockUsageService usageService;
    private final OfferPoolSelector poolSelector;
    private final TraderEntitySpawner spawner;
    private final EconomyGateway economy;
    private final TradeTransactionService tradeService;
    private final TraderShopGui shopGui;

    public TradeConfirmGui(
            GuiTheme theme,
            PluginSettings settings,
            TraderLifecycleService lifecycle,
            StockUsageService usageService,
            OfferPoolSelector poolSelector,
            TraderEntitySpawner spawner,
            EconomyGateway economy,
            TradeTransactionService tradeService,
            TraderShopGui shopGui
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
        this.poolSelector = Objects.requireNonNull(poolSelector, "poolSelector");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.economy = Objects.requireNonNull(economy, "economy");
        this.tradeService = Objects.requireNonNull(tradeService, "tradeService");
        this.shopGui = Objects.requireNonNull(shopGui, "shopGui");
    }

    public void open(
            Player player,
            UUID instanceId,
            UUID offerId,
            int returnPage,
            TraderShopGui.FilterMode returnFilter
    ) {
        TraderInstance instance = lifecycle.instance(instanceId).orElse(null);
        TraderTemplate template = instance == null ? null : lifecycle.template(instance.templateId()).orElse(null);
        TradeOffer offer = resolveOffer(template, instance, offerId);
        if (instance == null || template == null || offer == null) {
            theme.messages().send(player, "trade.empty");
            return;
        }
        String title = theme.formatTitle("confirm.title", Map.of());
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("confirm"), false).permission(Permissions.TRADE);

        spec.dynamic(3, s -> scaledDisplay(offer.ingredientOne(), s.intOr("qty", 1)), null);
        spec.dynamic(4, s -> scaledDisplay(spawner.resolveResult(offer), s.intOr("qty", 1)), null);
        spec.dynamic(5, s -> scaledDisplay(offer.ingredientTwo(), s.intOr("qty", 1)), null);

        addQtyDeltaButton(spec, "confirm.qty-minus-16", 10, -16, offer, instance, template);
        addQtyDeltaButton(spec, "confirm.qty-minus-1", 11, -1, offer, instance, template);
        addQtyDeltaButton(spec, "confirm.qty-plus-1", 15, 1, offer, instance, template);
        addQtyDeltaButton(spec, "confirm.qty-plus-16", 16, 16, offer, instance, template);

        spec.dynamic(theme.slot("confirm.execute.slot", 13), s -> {
            int qty = s.intOr("qty", 1);
            String summary = buildCostSummary(instance, template, offer, qty);
            return theme.renderItem("confirm.execute",
                    Map.of("qty", Integer.toString(qty), "cost_summary", summary),
                    Map.of());
        }, click -> {
            int qty = click.session().intOr("qty", 1);
            TradeTransactionService.TradeOutcome outcome = tradeService.executeCustomTrade(
                    click.player(), instanceId, offerId, qty
            );
            if (outcome.success()) {
                shopGui.open(click.player(), instanceId, returnPage, returnFilter);
            }
        });

        spec.dynamic(theme.slot("confirm.cancel.slot", 22),
                s -> theme.renderItem("confirm.cancel", Map.of(), Map.of()),
                click -> shopGui.open(click.player(), instanceId, returnPage, returnFilter));

        theme.guiManager().open(player, spec.build(), Map.of("qty", 1));
    }

    private void addQtyDeltaButton(
            GuiSpec.Builder spec,
            String key,
            int fallbackSlot,
            int delta,
            TradeOffer offer,
            TraderInstance instance,
            TraderTemplate template
    ) {
        spec.dynamic(theme.slot(key + ".slot", fallbackSlot),
                s -> theme.renderItem(key, Map.of(), Map.of()),
                click -> {
                    int current = click.session().intOr("qty", 1);
                    int maxCap = maxAllowedQty(click.player(), instance, template, offer);
                    int next = Math.max(1, Math.min(maxCap, current + delta));
                    click.session().setData("qty", next);
                });
    }

    private int maxAllowedQty(Player player, TraderInstance instance, TraderTemplate template, TradeOffer offer) {
        int remainingOffer = Math.max(1, offer.maxUses() - usageService.instanceOfferUsed(instance.entityId(), offer.offerId()));
        int cap = Math.min(64, remainingOffer);
        if (offer.playerMaxUses() > 0) {
            int remPlayer = Math.max(1, offer.playerMaxUses() - usageService.playerOfferUses(template.id(), offer.offerId(), player.getUniqueId()));
            cap = Math.min(cap, remPlayer);
        }
        return cap;
    }

    private String buildCostSummary(TraderInstance instance, TraderTemplate template, TradeOffer offer, int qty) {
        PluginSettings.Snapshot cfg = settings.get();
        long now = System.currentTimeMillis();
        InstanceOfferStock stock = usageService.stock(instance.entityId(), offer.offerId());
        double totalMoney = poolSelector.effectiveMoneyPrice(offer, template, stock, cfg.demandDecayPerMinute(), now) * qty;
        int totalPoints = poolSelector.effectivePointsPrice(offer, template, stock, cfg.demandDecayPerMinute(), now) * qty;
        StringBuilder sb = new StringBuilder();
        if (offer.ingredientOne() != null) {
            sb.append(offer.ingredientOne().getAmount() * qty).append("x ").append(offer.ingredientOne().getType().name());
        }
        if (offer.ingredientTwo() != null) {
            if (!sb.isEmpty()) sb.append(" + ");
            sb.append(offer.ingredientTwo().getAmount() * qty).append("x ").append(offer.ingredientTwo().getType().name());
        }
        if (totalMoney > 0.0) {
            if (!sb.isEmpty()) sb.append(" + ");
            String currency = offer.currencyId() != null ? offer.currencyId() : cfg.defaultCurrency();
            sb.append(economy.formatMoney(totalMoney, currency));
        }
        if (totalPoints > 0) {
            if (!sb.isEmpty()) sb.append(" + ");
            sb.append(totalPoints).append(" ").append(theme.str("confirm.points-unit", "pts"));
        }
        return sb.isEmpty() ? theme.str("confirm.free-cost", "Free") : sb.toString();
    }

    private TradeOffer resolveOffer(TraderTemplate template, TraderInstance instance, UUID offerId) {
        if (template == null || instance == null || offerId == null) {
            return null;
        }
        for (TradeOffer o : poolSelector.resolveActiveOffers(template, instance)) {
            if (o.offerId().equals(offerId)) {
                return o;
            }
        }
        return null;
    }

    private static ItemStack scaledDisplay(ItemStack base, int qty) {
        if (base == null || base.getType().isAir()) {
            return null;
        }
        ItemStack copy = base.clone();
        int amt = Math.min(copy.getMaxStackSize(), Math.max(1, copy.getAmount() * qty));
        copy.setAmount(amt);
        return copy;
    }
}
