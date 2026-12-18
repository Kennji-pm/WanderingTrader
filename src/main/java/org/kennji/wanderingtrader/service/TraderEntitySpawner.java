package org.kennji.wanderingtrader.service;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TraderLlama;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TraderEntitySpawner {
    private static final NamespacedKey INSTANCE_KEY = new NamespacedKey("wanderingtrader", "instance_id");
    private static final NamespacedKey TEMPLATE_KEY = new NamespacedKey("wanderingtrader", "template_id");
    private static final NamespacedKey LLAMA_OWNER_KEY = new NamespacedKey("wanderingtrader", "llama_owner");

    private final MessageService messages;
    private final StockUsageService usageService;
    private final ConcurrentHashMap<UUID, List<UUID>> escortLlamas = new ConcurrentHashMap<>();

    public TraderEntitySpawner(
            MessageService messages,
            StockUsageService usageService
    ) {
        this.messages = Objects.requireNonNull(messages, "messages");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
    }

    public WanderingTrader spawnTraderEntity(
            Location location,
            TraderTemplate template,
            List<TradeOffer> activeOffers,
            PluginSettings.Snapshot cfg
    ) {
        World world = Objects.requireNonNull(location.getWorld(), "world");
        return world.spawn(location, WanderingTrader.class, trader -> {
            PersistentDataContainer pdc = trader.getPersistentDataContainer();
            pdc.set(INSTANCE_KEY, PersistentDataType.STRING, trader.getUniqueId().toString());
            pdc.set(TEMPLATE_KEY, PersistentDataType.STRING, template.id().toString());
            applyEntityProperties(trader, template, activeOffers, cfg);
        });
    }

    public void applyEntityProperties(
            WanderingTrader trader,
            TraderTemplate template,
            List<TradeOffer> activeOffers,
            PluginSettings.Snapshot cfg
    ) {
        if (trader == null || !trader.isValid()) {
            return;
        }
        trader.setInvulnerable(false);
        trader.customName(messages.parse(template.displayName()));
        trader.setCustomNameVisible(false);
        trader.setAI(template.aiEnabled());
        trader.setSilent(cfg.silent());
        trader.setRemoveWhenFarAway(cfg.removeWhenFarAway());
        trader.setPersistent(true);
        trader.setDespawnDelay(0);
        trader.setGlowing(template.visualProfile().glowing());
        if (template.tradeMode().supportsVanillaMerchant()) {
            applyVanillaRecipes(trader, template, activeOffers);
        } else {
            trader.setRecipes(List.of());
        }
    }

    public void applyVanillaRecipes(WanderingTrader trader, TraderTemplate template, List<TradeOffer> activeOffers) {
        List<MerchantRecipe> recipes = new ArrayList<>(activeOffers.size());
        UUID entityId = trader.getUniqueId();
        for (TradeOffer offer : activeOffers) {
            if (!offer.supportsVanillaRecipe()) {
                continue;
            }
            ItemStack result = resolveResult(offer);
            MerchantRecipe recipe = offer.toRecipe(template.experiencePerTrade(), result);
            InstanceOfferStock stock = usageService.stock(entityId, offer.offerId());
            if (stock != null) {
                recipe.setUses(Math.min(offer.maxUses(), stock.globalUsed()));
            }
            recipes.add(recipe);
        }
        trader.setRecipes(recipes);
    }

    public void syncEscortLlamas(WanderingTrader trader, TraderTemplate template) {
        UUID ownerId = trader.getUniqueId();
        if (!template.escortLlamas()) {
            removeEscortLlamas(ownerId);
            return;
        }
        List<UUID> existing = escortLlamas.get(ownerId);
        if (existing != null && existing.stream().anyMatch(id -> Bukkit.getEntity(id) != null)) {
            return;
        }
        World world = trader.getWorld();
        List<UUID> spawnedIds = new ArrayList<>(2);
        for (int i = 0; i < 2; i++) {
            double offsetX = i == 0 ? 1.4 : -1.4;
            Location llamaLoc = trader.getLocation().add(offsetX, 0.0, 0.8);
            TraderLlama llama = world.spawn(llamaLoc, TraderLlama.class, entity -> {
                entity.setInvulnerable(false);
                entity.setPersistent(false);
                entity.setAdult();
                entity.setTamed(true);
                entity.setLeashHolder(trader);
                entity.getPersistentDataContainer().set(LLAMA_OWNER_KEY, PersistentDataType.STRING, ownerId.toString());
            });
            spawnedIds.add(llama.getUniqueId());
        }
        escortLlamas.put(ownerId, List.copyOf(spawnedIds));
    }

    public void removeEscortLlamas(UUID ownerId) {
        List<UUID> ids = escortLlamas.remove(ownerId);
        if (ids == null) {
            return;
        }
        for (UUID id : ids) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) {
                e.remove();
            }
        }
    }

    public void cleanupAllManagedLlamas() {
        for (UUID ownerId : new ArrayList<>(escortLlamas.keySet())) {
            removeEscortLlamas(ownerId);
        }
        for (World world : Bukkit.getWorlds()) {
            for (TraderLlama llama : world.getEntitiesByClass(TraderLlama.class)) {
                if (isManagedLlama(llama)) {
                    llama.remove();
                }
            }
        }
    }

    public boolean isManagedTrader(Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getPersistentDataContainer().has(INSTANCE_KEY, PersistentDataType.STRING);
    }

    public boolean isManagedLlama(Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getPersistentDataContainer().has(LLAMA_OWNER_KEY, PersistentDataType.STRING);
    }

    public Optional<UUID> readInstanceId(Entity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        String raw = entity.getPersistentDataContainer().get(INSTANCE_KEY, PersistentDataType.STRING);
        return parseUuid(raw);
    }

    public Optional<UUID> readTemplateId(Entity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        String raw = entity.getPersistentDataContainer().get(TEMPLATE_KEY, PersistentDataType.STRING);
        return parseUuid(raw);
    }

    public Optional<UUID> readLlamaOwnerId(Entity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        String raw = entity.getPersistentDataContainer().get(LLAMA_OWNER_KEY, PersistentDataType.STRING);
        return parseUuid(raw);
    }

    public ItemStack resolveResult(TradeOffer offer) {
        return offer.result();
    }

    private static Optional<UUID> parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(raw.trim()));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }
}
