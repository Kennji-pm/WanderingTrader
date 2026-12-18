package org.kennji.wanderingtrader.service;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.PlayerInventory;
import org.kennji.wanderingtrader.api.TraderPostTradeEvent;
import org.kennji.wanderingtrader.api.TraderPreTradeEvent;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.economy.EconomyGateway;
import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.StockUsageService.Reservation;
import org.kennji.wanderingtrader.service.StockUsageService.ReservationResult;
import org.kennji.wanderingtrader.util.ItemCodec;
import org.kennji.wanderingtrader.util.Permissions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class TradeTransactionService {
    private final PluginSettings settings;
    private final MessageService messages;
    private final EconomyGateway economy;
    private final StockUsageService usageService;
    private final TraderLifecycleService lifecycle;
    private final TraderEntitySpawner spawner;
    private final TraderVisualService visualService;
    private final OfferPoolSelector poolSelector;
    private final Logger logger;

    public TradeTransactionService(
            PluginSettings settings,
            MessageService messages,
            EconomyGateway economy,
            StockUsageService usageService,
            TraderLifecycleService lifecycle,
            TraderEntitySpawner spawner,
            TraderVisualService visualService,
            OfferPoolSelector poolSelector,
            Logger logger
    ) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.economy = Objects.requireNonNull(economy, "economy");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.poolSelector = Objects.requireNonNull(poolSelector, "poolSelector");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public TradeOutcome executeCustomTrade(Player player, UUID instanceId, UUID offerId, int requestedQty) {
        if (!lifecycle.isReady()) {
            return denied(player, "common.not-ready");
        }
        if (!player.hasPermission(Permissions.TRADE)) {
            return denied(player, "trade.no-permission");
        }
        TraderInstance instance = lifecycle.instance(instanceId).orElse(null);
        TraderTemplate template = instance == null ? null : lifecycle.template(instance.templateId()).orElse(null);
        if (instance == null || template == null || !template.tradeMode().supportsCustomGui()) {
            return denied(player, "command.instance-not-found");
        }
        TradeOffer offer = findActiveOffer(template, instance, offerId);
        if (offer == null) {
            return denied(player, "trade.empty");
        }
        if (offer.requiredPermission() != null && !player.hasPermission(offer.requiredPermission())) {
            return denied(player, "trade.offer-no-permission");
        }

        int qty = Math.max(1, Math.min(64, requestedQty));
        PluginSettings.Snapshot cfg = settings.get();
        long now = System.currentTimeMillis();
        InstanceOfferStock currentStock = usageService.stock(instanceId, offer.offerId());
        double unitMoney = poolSelector.effectiveMoneyPrice(offer, template, currentStock, cfg.demandDecayPerMinute(), now);
        int unitPoints = poolSelector.effectivePointsPrice(offer, template, currentStock, cfg.demandDecayPerMinute(), now);
        double totalMoney = Math.round(unitMoney * qty * 100.0) / 100.0;
        int totalPoints = unitPoints * qty;
        String currency = offer.currencyId() != null ? offer.currencyId() : cfg.defaultCurrency();

        ReservationResult res = usageService.reserve(
                instanceId, template, offer, player.getUniqueId(), player.getName(), qty, 0.25, now
        );
        if (!res.allowed()) {
            messages.send(player, res.denialMessageKey(), Map.of("remaining", res.cooldownSeconds() + "s"), Map.of());
            return new TradeOutcome(false, res.denialMessageKey());
        }

        Reservation reservation = res.reservation();
        try {
            return processReservedCustomTrade(player, instance, template, offer, qty, totalMoney, totalPoints, currency, cfg, reservation);
        } catch (RuntimeException ex) {
            usageService.release(reservation);
            logger.log(Level.SEVERE, "Unexpected failure executing custom trade for offer " + offer.offerId() + " by " + player.getName(), ex);
            return denied(player, "common.database-error");
        }
    }

    public boolean validateAndRecordVanillaTrade(Player player, WanderingTrader traderEntity, MerchantRecipe recipe) {
        if (!lifecycle.isReady() || !player.hasPermission(Permissions.TRADE)) {
            messages.send(player, "trade.no-permission");
            return false;
        }
        TraderInstance instance = lifecycle.instance(traderEntity.getUniqueId()).orElse(null);
        TraderTemplate template = instance == null ? null : lifecycle.template(instance.templateId()).orElse(null);
        if (instance == null || template == null || !template.tradeMode().supportsVanillaMerchant()) {
            return false;
        }
        TradeOffer offer = matchVanillaOffer(template, instance, recipe);
        if (offer == null) {
            return true;
        }
        if (offer.requiredPermission() != null && !player.hasPermission(offer.requiredPermission())) {
            messages.send(player, "trade.offer-no-permission");
            return false;
        }
        long now = System.currentTimeMillis();
        ReservationResult res = usageService.reserve(
                instance.entityId(), template, offer, player.getUniqueId(), player.getName(), 1, 0.25, now
        );
        if (!res.allowed()) {
            messages.send(player, res.denialMessageKey(), Map.of("remaining", res.cooldownSeconds() + "s"), Map.of());
            return false;
        }
        Reservation reservation = res.reservation();
        TraderPreTradeEvent pre = new TraderPreTradeEvent(player, template, instance, offer, 1, 0.0, 0);
        Bukkit.getPluginManager().callEvent(pre);
        if (pre.isCancelled()) {
            usageService.release(reservation);
            messages.send(player, "trade.cancelled-by-hook");
            return false;
        }
        usageService.commit(reservation, 0.0, 0);
        executeRewardCommands(player, template, traderEntity.getWorld(), offer, 1);
        visualService.playTradeFeedback(player, template, traderEntity);
        Bukkit.getPluginManager().callEvent(new TraderPostTradeEvent(player, template, instance, offer, 1, 0.0, 0));
        return true;
    }

    private TradeOutcome processReservedCustomTrade(
            Player player,
            TraderInstance instance,
            TraderTemplate template,
            TradeOffer offer,
            int qty,
            double totalMoney,
            int totalPoints,
            String currency,
            PluginSettings.Snapshot cfg,
            Reservation reservation
    ) {
        TraderPreTradeEvent pre = new TraderPreTradeEvent(player, template, instance, offer, qty, totalMoney, totalPoints);
        Bukkit.getPluginManager().callEvent(pre);
        if (pre.isCancelled()) {
            usageService.release(reservation);
            return denied(player, "trade.cancelled-by-hook");
        }
        if (!hasRequiredIngredients(player.getInventory(), offer, qty)) {
            usageService.release(reservation);
            return denied(player, "trade.missing-items");
        }
        if (totalMoney > 0.0 && !economy.hasMoney(player, totalMoney, currency)) {
            usageService.release(reservation);
            messages.send(player, "trade.missing-money", Map.of("amount", economy.formatMoney(totalMoney, currency)), Map.of());
            return new TradeOutcome(false, "trade.missing-money");
        }
        if (totalPoints > 0 && !economy.hasPoints(player, totalPoints)) {
            usageService.release(reservation);
            messages.send(player, "trade.missing-points", Map.of("points", Integer.toString(totalPoints)), Map.of());
            return new TradeOutcome(false, "trade.missing-points");
        }

        ItemStack unitResult = spawner.resolveResult(offer);
        List<ItemStack> deliveries = splitDeliveries(unitResult, qty);
        if (!cfg.dropIfInventoryFull() && !canFitAll(player.getInventory(), deliveries)) {
            usageService.release(reservation);
            return denied(player, "trade.inventory-full");
        }

        List<ItemStack> deductedItems = deductIngredients(player.getInventory(), offer, qty);
        if (totalMoney > 0.0 && !economy.withdrawMoney(player, totalMoney, currency)) {
            giveOrDropItems(player, deductedItems);
            usageService.release(reservation);
            return denied(player, "trade.missing-money");
        }
        if (totalPoints > 0 && !economy.withdrawPoints(player, totalPoints)) {
            if (totalMoney > 0.0) {
                economy.depositMoney(player, totalMoney, currency);
            }
            giveOrDropItems(player, deductedItems);
            usageService.release(reservation);
            return denied(player, "trade.missing-points");
        }

        giveOrDropItems(player, deliveries);
        if (offer.experienceReward() && template.experiencePerTrade() > 0) {
            player.giveExp(template.experiencePerTrade() * qty);
        }
        executeRewardCommands(player, template, player.getWorld(), offer, qty);
        usageService.commit(reservation, totalMoney, totalPoints);

        Entity entity = Bukkit.getEntity(instance.entityId());
        if (entity instanceof WanderingTrader trader && trader.isValid() && template.tradeMode().supportsVanillaMerchant()) {
            spawner.applyVanillaRecipes(trader, template, poolSelector.resolveActiveOffers(template, instance));
        }
        visualService.playTradeFeedback(player, template, entity);

        Component itemComp = ItemCodec.displayComponent(unitResult);
        messages.send(player, "trade.success", Map.of("qty", Integer.toString(qty)), Map.of("item", itemComp));
        Bukkit.getPluginManager().callEvent(new TraderPostTradeEvent(player, template, instance, offer, qty, totalMoney, totalPoints));
        return new TradeOutcome(true, null);
    }

    private TradeOffer findActiveOffer(TraderTemplate template, TraderInstance instance, UUID offerId) {
        for (TradeOffer offer : poolSelector.resolveActiveOffers(template, instance)) {
            if (offer.offerId().equals(offerId)) {
                return offer;
            }
        }
        return null;
    }

    private TradeOffer matchVanillaOffer(TraderTemplate template, TraderInstance instance, MerchantRecipe recipe) {
        ItemStack targetResult = recipe.getResult();
        for (TradeOffer offer : poolSelector.resolveActiveOffers(template, instance)) {
            if (!offer.supportsVanillaRecipe()) {
                continue;
            }
            ItemStack candidate = spawner.resolveResult(offer);
            if (candidate.isSimilar(targetResult) && candidate.getAmount() == targetResult.getAmount()) {
                return offer;
            }
        }
        return null;
    }

    public boolean hasRequiredIngredients(PlayerInventory inv, TradeOffer offer, int qty) {
        ItemStack one = offer.ingredientOne();
        ItemStack two = offer.ingredientTwo();
        if (one != null && countSimilar(inv, one) < one.getAmount() * qty) {
            return false;
        }
        if (two != null) {
            int requiredTwo = two.getAmount() * qty;
            if (one != null && one.isSimilar(two)) {
                return countSimilar(inv, one) >= (one.getAmount() + two.getAmount()) * qty;
            }
            return countSimilar(inv, two) >= requiredTwo;
        }
        return true;
    }

    private static int countSimilar(Inventory inv, ItemStack target) {
        int count = 0;
        for (ItemStack item : inv.getStorageContents()) {
            if (item != null && !item.getType().isAir() && item.isSimilar(target)) {
                count += item.getAmount();
            }
        }
        return count;
    }

    private static List<ItemStack> deductIngredients(PlayerInventory inv, TradeOffer offer, int qty) {
        List<ItemStack> removed = new ArrayList<>();
        if (offer.ingredientOne() != null) {
            removed.addAll(removeExact(inv, offer.ingredientOne(), offer.ingredientOne().getAmount() * qty));
        }
        if (offer.ingredientTwo() != null) {
            removed.addAll(removeExact(inv, offer.ingredientTwo(), offer.ingredientTwo().getAmount() * qty));
        }
        return removed;
    }

    private static List<ItemStack> removeExact(Inventory inv, ItemStack template, int remaining) {
        List<ItemStack> taken = new ArrayList<>();
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType().isAir() || !item.isSimilar(template)) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            ItemStack slice = item.clone();
            slice.setAmount(take);
            taken.add(slice);
            if (take >= item.getAmount()) {
                inv.setItem(i, null);
            } else {
                item.setAmount(item.getAmount() - take);
                inv.setItem(i, item);
            }
            remaining -= take;
        }
        return taken;
    }

    private static boolean canFitAll(PlayerInventory inv, List<ItemStack> stacks) {
        ItemStack[] sim = inv.getStorageContents().clone();
        for (int i = 0; i < sim.length; i++) {
            sim[i] = sim[i] == null ? null : sim[i].clone();
        }
        for (ItemStack incoming : stacks) {
            int rem = incoming.getAmount();
            int maxStack = Math.max(1, incoming.getMaxStackSize());
            for (int i = 0; i < sim.length && rem > 0; i++) {
                if (sim[i] == null || sim[i].getType().isAir()) {
                    int put = Math.min(maxStack, rem);
                    sim[i] = incoming.clone();
                    sim[i].setAmount(put);
                    rem -= put;
                } else if (sim[i].isSimilar(incoming) && sim[i].getAmount() < maxStack) {
                    int put = Math.min(maxStack - sim[i].getAmount(), rem);
                    sim[i].setAmount(sim[i].getAmount() + put);
                    rem -= put;
                }
            }
            if (rem > 0) {
                return false;
            }
        }
        return true;
    }

    private static List<ItemStack> splitDeliveries(ItemStack unit, int qty) {
        int totalAmount = Math.max(1, unit.getAmount()) * qty;
        int maxStack = Math.max(1, unit.getMaxStackSize());
        List<ItemStack> out = new ArrayList<>();
        while (totalAmount > 0) {
            int batch = Math.min(maxStack, totalAmount);
            ItemStack clone = unit.clone();
            clone.setAmount(batch);
            out.add(clone);
            totalAmount -= batch;
        }
        return out;
    }

    private static void giveOrDropItems(Player player, List<ItemStack> items) {
        for (ItemStack item : items) {
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }
    }

    private static void executeRewardCommands(
            Player player,
            TraderTemplate template,
            World world,
            TradeOffer offer,
            int qty
    ) {
        if (offer.commands().isEmpty()) {
            return;
        }
        for (String rawCmd : offer.commands()) {
            String cmd = rawCmd.trim();
            if (cmd.startsWith("/")) {
                cmd = cmd.substring(1);
            }
            String formatted = cmd
                    .replace("{player}", player.getName())
                    .replace("{uuid}", player.getUniqueId().toString())
                    .replace("{qty}", Integer.toString(qty))
                    .replace("{trader}", template.slug())
                    .replace("{world}", world != null ? world.getName() : "world");
            if (!formatted.isBlank()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted);
            }
        }
    }

    private TradeOutcome denied(Player player, String key) {
        messages.send(player, key);
        return new TradeOutcome(false, key);
    }

    public record TradeOutcome(boolean success, String messageKey) {}
}
