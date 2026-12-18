package org.kennji.wanderingtrader.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.economy.EconomyGateway;
import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.OfferPoolSelector;
import org.kennji.wanderingtrader.service.StockUsageService;
import org.kennji.wanderingtrader.service.TradeTransactionService;
import org.kennji.wanderingtrader.service.TraderEntitySpawner;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.ItemCodec;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TimeFormat;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class TraderShopGui {
    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.##");

    public enum FilterMode {
        ALL,
        AFFORDABLE,
        IN_STOCK;

        public FilterMode next() {
            FilterMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    private final GuiTheme theme;
    private final PluginSettings settings;
    private final TraderLifecycleService lifecycle;
    private final StockUsageService usageService;
    private final OfferPoolSelector poolSelector;
    private final TraderEntitySpawner spawner;
    private final EconomyGateway economy;
    private final TradeTransactionService tradeService;
    private TradeConfirmGui confirmGui;

    public TraderShopGui(
            GuiTheme theme,
            PluginSettings settings,
            TraderLifecycleService lifecycle,
            StockUsageService usageService,
            OfferPoolSelector poolSelector,
            TraderEntitySpawner spawner,
            EconomyGateway economy,
            TradeTransactionService tradeService
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
        this.poolSelector = Objects.requireNonNull(poolSelector, "poolSelector");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.economy = Objects.requireNonNull(economy, "economy");
        this.tradeService = Objects.requireNonNull(tradeService, "tradeService");
    }

    public void attachConfirmGui(TradeConfirmGui confirmGui) {
        this.confirmGui = confirmGui;
    }

    public void open(Player player, UUID instanceId, int requestedPage, FilterMode requestedFilter) {
        if (!lifecycle.isReady()) {
            theme.messages().send(player, "common.not-ready");
            return;
        }
        if (!player.hasPermission(Permissions.TRADE)) {
            theme.messages().send(player, "trade.no-permission");
            return;
        }
        TraderInstance instance = lifecycle.instance(instanceId).orElse(null);
        TraderTemplate template = instance == null ? null : lifecycle.template(instance.templateId()).orElse(null);
        if (instance == null || template == null) {
            theme.messages().send(player, "command.instance-not-found");
            return;
        }
        List<TradeOffer> active = poolSelector.resolveActiveOffers(template, instance);
        if (active.isEmpty()) {
            theme.messages().send(player, "trade.empty");
            return;
        }
        FilterMode filter = Objects.requireNonNullElse(requestedFilter, FilterMode.ALL);
        PluginSettings.Snapshot cfg = settings.get();
        long now = System.currentTimeMillis();
        List<TradeOffer> visible = filterOffers(player, instance, template, active, filter, cfg, now);
        int[] contentSlots = theme.contentSlots("shop");
        int pages = GuiTheme.totalPages(visible.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));

        String title = theme.formatTitle("shop.title", Map.of(
                "name", template.displayName(),
                "page", Integer.toString(page),
                "pages", Integer.toString(pages)
        ));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("shop"), true).permission(Permissions.TRADE);

        spec.dynamic(theme.slot("shop.info.slot", 4), s -> {
            String unlimited = theme.messages().getRaw("common.unlimited", "Unlimited");
            String globalUsage = template.globalMaxTrades() <= 0
                    ? unlimited
                    : usageService.globalUses(template.id()) + "/" + template.globalMaxTrades();
            String playerUsage = template.playerMaxTrades() <= 0
                    ? unlimited
                    : usageService.playerUses(template.id(), player.getUniqueId()) + "/" + template.playerMaxTrades();
            return theme.renderItem("shop.info", Map.of(
                    "plain_name", GuiTheme.plainText(template.displayName()),
                    "countdown", TimeFormat.countdown(instance.despawnAt(), now),
                    "global_usage", globalUsage,
                    "player_usage", playerUsage
            ), Map.of(
                    "name", theme.messages().parse(template.displayName()),
                    "rarity", theme.rarityComponent(template.rarity())
            ));
        }, null);

        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int idx = start + i;
            if (idx >= visible.size()) {
                break;
            }
            TradeOffer offer = visible.get(idx);
            spec.dynamic(contentSlots[i],
                    s -> renderOfferCard(player, instance, template, offer, cfg, now),
                    click -> {
                        if (click.isRightClick() && confirmGui != null) {
                            confirmGui.open(click.player(), instance.entityId(), offer.offerId(), page, filter);
                            return;
                        }
                        TradeTransactionService.TradeOutcome outcome = tradeService.executeCustomTrade(
                                click.player(), instance.entityId(), offer.offerId(), 1
                        );
                        if (outcome.success()) {
                            open(click.player(), instance.entityId(), page, filter);
                        }
                    });
        }

        String filterLabel = theme.str("shop.filter-labels." + filter.name().toLowerCase(Locale.ROOT), filter.name());
        spec.dynamic(theme.slot("shop.filter.slot", 48),
                s -> theme.renderItem("shop.filter", Map.of("filter", filterLabel), Map.of()),
                click -> open(click.player(), instance.entityId(), 1, filter.next()));

        if (template.tradeMode() == TradeMode.HYBRID) {
            spec.dynamic(theme.slot("shop.vanilla-switch.slot", 49),
                    s -> theme.renderItem("shop.vanilla-switch", Map.of(), Map.of()),
                    click -> {
                        Entity e = Bukkit.getEntity(instance.entityId());
                        if (e instanceof WanderingTrader wt) {
                            click.player().closeInventory();
                            click.player().openMerchant(wt, true);
                        }
                    });
        }

        theme.addCloseButton(spec, "shop", 50);
        theme.addPagination(spec, "shop", page, pages, next -> open(player, instance.entityId(), next, filter));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }

    private ItemStack renderOfferCard(
            Player player,
            TraderInstance instance,
            TraderTemplate template,
            TradeOffer offer,
            PluginSettings.Snapshot cfg,
            long now
    ) {
        ItemStack stack = spawner.resolveResult(offer);
        List<Component> lore = new ArrayList<>();
        if (offer.ingredientOne() != null) {
            lore.add(theme.messages().parse(theme.str("shop.offer-card.cost-item-line", "Requires: {amount}x {item}"),
                    Map.of("amount", Integer.toString(offer.ingredientOne().getAmount())),
                    Map.of("item", ItemCodec.displayComponent(offer.ingredientOne()))));
        }
        if (offer.ingredientTwo() != null) {
            lore.add(theme.messages().parse(theme.str("shop.offer-card.cost-item-line", "Requires: {amount}x {item}"),
                    Map.of("amount", Integer.toString(offer.ingredientTwo().getAmount())),
                    Map.of("item", ItemCodec.displayComponent(offer.ingredientTwo()))));
        }
        InstanceOfferStock stock = usageService.stock(instance.entityId(), offer.offerId());
        double money = poolSelector.effectiveMoneyPrice(offer, template, stock, cfg.demandDecayPerMinute(), now);
        if (money > 0.0) {
            String currency = offer.currencyId() != null ? offer.currencyId() : cfg.defaultCurrency();
            lore.add(theme.messages().parse(theme.str("shop.offer-card.cost-money-line", "Price: {amount} {currency}"),
                    Map.of("amount", MONEY_FMT.format(money), "currency", economy.moneySymbol(currency)),
                    Map.of()));
        }
        int points = poolSelector.effectivePointsPrice(offer, template, stock, cfg.demandDecayPerMinute(), now);
        if (points > 0) {
            lore.add(theme.messages().parse(theme.str("shop.offer-card.cost-points-line", "Points: {points}"),
                    Map.of("points", Integer.toString(points)),
                    Map.of()));
        }
        int used = usageService.instanceOfferUsed(instance.entityId(), offer.offerId());
        lore.add(theme.messages().parse(theme.str("shop.offer-card.stock-line", "Stock: {used}/{max}"),
                Map.of("used", Integer.toString(used), "max", Integer.toString(offer.maxUses())),
                Map.of()));
        if (offer.playerMaxUses() > 0) {
            int pUsed = usageService.playerOfferUses(template.id(), offer.offerId(), player.getUniqueId());
            lore.add(theme.messages().parse(theme.str("shop.offer-card.player-limit-line", "Personal: {used}/{max}"),
                    Map.of("used", Integer.toString(pUsed), "max", Integer.toString(offer.playerMaxUses())),
                    Map.of()));
        }
        if (offer.cooldownSeconds() > 0) {
            lore.add(theme.messages().parse(
                    theme.str("shop.offer-card.cooldown-line", "Cooldown: {cooldown}"),
                    Map.of("cooldown", offer.cooldownSeconds() + "s"),
                    Map.of()));
        }
        if (template.dynamicPricingEnabled()) {
            double demand = poolSelector.effectiveDemand(stock, cfg.demandDecayPerMinute(), now);
            String trend = demand <= 0.05
                    ? theme.str("shop.offer-card.demand-stable", "<green>Stable (1.0x)</green>")
                    : "<gold>+" + MONEY_FMT.format(demand * offer.priceMultiplier() * 100.0) + "%</gold>";
            lore.add(theme.messages().parse(
                    theme.str("shop.offer-card.demand-line", "Trend: {trend}"),
                    Map.of(),
                    Map.of("trend", theme.messages().parse(trend))));
        }
        lore.add(theme.messages().parse(statusLine(player, instance, template, offer, cfg, now)));
        theme.appendLore(stack, lore);
        return stack;
    }

    private String statusLine(
            Player player,
            TraderInstance instance,
            TraderTemplate template,
            TradeOffer offer,
            PluginSettings.Snapshot cfg,
            long now
    ) {
        if (offer.requiredPermission() != null && !player.hasPermission(offer.requiredPermission())) {
            return theme.str("shop.offer-card.status-no-permission", "<red>No Permission</red>");
        }
        if (usageService.instanceOfferUsed(instance.entityId(), offer.offerId()) >= offer.maxUses()
                || (template.globalMaxTrades() > 0 && usageService.globalUses(template.id()) >= template.globalMaxTrades())) {
            return theme.str("shop.offer-card.status-out-of-stock", "<red>Out of Stock</red>");
        }
        if ((offer.playerMaxUses() > 0 && usageService.playerOfferUses(template.id(), offer.offerId(), player.getUniqueId()) >= offer.playerMaxUses())
                || (template.playerMaxTrades() > 0 && usageService.playerUses(template.id(), player.getUniqueId()) >= template.playerMaxTrades())) {
            return theme.str("shop.offer-card.status-limit-reached", "<red>Limit Reached</red>");
        }
        long cd = usageService.remainingCooldownSeconds(template.id(), offer.offerId(), player.getUniqueId(), offer.cooldownSeconds(), now);
        if (cd > 0L) {
            return theme.str("shop.offer-card.status-cooldown", "<yellow>Cooldown: {remaining}</yellow>")
                    .replace("{remaining}", cd + "s");
        }
        if (!canAffordOne(player, instance, template, offer, cfg, now)) {
            return theme.str("shop.offer-card.status-cant-afford", "<yellow>Insufficient Resources</yellow>");
        }
        return theme.str("shop.offer-card.status-ready", "<green>Ready</green>");
    }

    private boolean canAffordOne(
            Player player,
            TraderInstance instance,
            TraderTemplate template,
            TradeOffer offer,
            PluginSettings.Snapshot cfg,
            long now
    ) {
        if (!tradeService.hasRequiredIngredients(player.getInventory(), offer, 1)) {
            return false;
        }
        InstanceOfferStock stock = usageService.stock(instance.entityId(), offer.offerId());
        double money = poolSelector.effectiveMoneyPrice(offer, template, stock, cfg.demandDecayPerMinute(), now);
        String currency = offer.currencyId() != null ? offer.currencyId() : cfg.defaultCurrency();
        if (money > 0.0 && !economy.hasMoney(player, money, currency)) {
            return false;
        }
        int pts = poolSelector.effectivePointsPrice(offer, template, stock, cfg.demandDecayPerMinute(), now);
        return pts <= 0 || economy.hasPoints(player, pts);
    }

    private List<TradeOffer> filterOffers(
            Player player,
            TraderInstance instance,
            TraderTemplate template,
            List<TradeOffer> all,
            FilterMode filter,
            PluginSettings.Snapshot cfg,
            long now
    ) {
        if (filter == FilterMode.ALL) {
            return all;
        }
        List<TradeOffer> filtered = new ArrayList<>();
        for (TradeOffer offer : all) {
            boolean inStock = usageService.instanceOfferUsed(instance.entityId(), offer.offerId()) < offer.maxUses();
            if (filter == FilterMode.IN_STOCK && inStock) {
                filtered.add(offer);
            } else if (filter == FilterMode.AFFORDABLE && inStock && canAffordOne(player, instance, template, offer, cfg, now)) {
                filtered.add(offer);
            }
        }
        return filtered;
    }
}
