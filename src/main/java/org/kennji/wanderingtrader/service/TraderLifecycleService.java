package org.kennji.wanderingtrader.service;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.api.GlobalTraderAnnouncementEvent;
import org.kennji.wanderingtrader.api.TraderDespawnEvent;
import org.kennji.wanderingtrader.api.TraderRestockEvent;
import org.kennji.wanderingtrader.api.TraderSpawnEvent;
import org.kennji.wanderingtrader.api.WanderingTraderAPI;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.config.TemplateYamlCodec;
import org.kennji.wanderingtrader.database.TraderRepository;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.SpawnRules;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.VisualProfile;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class TraderLifecycleService implements WanderingTraderAPI {
    private final JavaPlugin plugin;
    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final TraderRepository repository;
    private final StockUsageService usageService;
    private final TemplateYamlCodec yamlCodec;
    private final OfferPoolSelector poolSelector;
    private final TraderEntitySpawner spawner;
    private final TraderVisualService visualService;
    private final Logger logger;

    private final ConcurrentHashMap<UUID, TraderTemplate> templatesById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, UUID> templateIdsBySlug = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, TraderInstance> instancesByEntityId = new ConcurrentHashMap<>();

    private volatile boolean ready;

    public TraderLifecycleService(
            JavaPlugin plugin,
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            TraderRepository repository,
            StockUsageService usageService,
            TemplateYamlCodec yamlCodec,
            OfferPoolSelector poolSelector,
            TraderEntitySpawner spawner,
            TraderVisualService visualService,
            Logger logger
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.usageService = Objects.requireNonNull(usageService, "usageService");
        this.yamlCodec = Objects.requireNonNull(yamlCodec, "yamlCodec");
        this.poolSelector = Objects.requireNonNull(poolSelector, "poolSelector");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public boolean isReady() {
        return ready;
    }

    public void setReady(boolean ready) {
        this.ready = ready;
    }

    public CompletableFuture<Void> loadAndSyncPresets(boolean syncDiskPresets) {
        return repository.loadTemplates().thenCompose(dbTemplates -> {
            replaceTemplatesCache(dbTemplates);
            if (!syncDiskPresets) {
                return CompletableFuture.completedFuture(null);
            }
            Map<String, YamlConfiguration> files = loadYamlDirectory("traders");
            List<CompletableFuture<?>> ops = new ArrayList<>();
            for (Map.Entry<String, YamlConfiguration> entry : files.entrySet()) {
                TemplateYamlCodec.ParsedPreset parsed = yamlCodec.decode(entry.getKey(), entry.getValue());
                TraderTemplate preset = parsed.template();
                TraderTemplate existing = findExistingForPreset(preset);
                if (existing == null) {
                    ops.add(repository.insertTemplate(preset).thenAccept(inserted -> {
                        if (Boolean.TRUE.equals(inserted)) {
                            putTemplateCache(preset);
                        }
                    }));
                } else if (parsed.autoSync()) {
                    TraderTemplate merged = mergePreset(existing, preset);
                    ops.add(repository.upsertTemplateUnchecked(merged).thenAccept(ok -> {
                        if (Boolean.TRUE.equals(ok)) {
                            putTemplateCache(merged);
                        }
                    }));
                }
            }
            return CompletableFuture.allOf(ops.toArray(CompletableFuture[]::new));
        });
    }

    public void replaceInstancesCache(List<TraderInstance> loaded) {
        instancesByEntityId.clear();
        for (TraderInstance instance : loaded) {
            instancesByEntityId.put(instance.entityId(), instance);
        }
    }

    @Override
    public List<TraderTemplate> templates() {
        return templatesById.values().stream()
                .map(TraderTemplate::copy)
                .sorted(Comparator.comparing(TraderTemplate::slug))
                .toList();
    }

    @Override
    public Optional<TraderTemplate> template(UUID id) {
        if (id == null) {
            return Optional.empty();
        }
        TraderTemplate t = templatesById.get(id);
        return t == null ? Optional.empty() : Optional.of(t.copy());
    }

    @Override
    public Optional<TraderTemplate> templateBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        UUID id = templateIdsBySlug.get(TraderTemplate.normalizeSlug(slug));
        return id == null ? Optional.empty() : template(id);
    }

    public TraderTemplate resolveTemplate(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        TraderTemplate matched = IdMatcher.bySlugOrId(input, templatesById.values(), TraderTemplate::slug, TraderTemplate::id);
        return matched == null ? null : matched.copy();
    }

    @Override
    public Collection<TraderInstance> instances() {
        return List.copyOf(instancesByEntityId.values());
    }

    @Override
    public Optional<TraderInstance> instance(UUID entityId) {
        if (entityId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(instancesByEntityId.get(entityId));
    }

    public TraderInstance resolveInstance(String prefixOrUuid) {
        return IdMatcher.uniquePrefix(prefixOrUuid, instancesByEntityId.values(), TraderInstance::entityId);
    }

    public int instanceCountInWorld(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return 0;
        }
        int count = 0;
        for (TraderInstance instance : instancesByEntityId.values()) {
            if (worldName.equalsIgnoreCase(instance.worldName())) {
                count++;
            }
        }
        return count;
    }

    public int instanceCountForTemplate(UUID templateId) {
        if (templateId == null) {
            return 0;
        }
        int count = 0;
        for (TraderInstance instance : instancesByEntityId.values()) {
            if (templateId.equals(instance.templateId())) {
                count++;
            }
        }
        return count;
    }

    public CompletableFuture<Optional<TraderTemplate>> createTemplate(String slug, String displayName) {
        String cleanSlug = TraderTemplate.normalizeSlug(slug);
        if (cleanSlug.isEmpty() || templateIdsBySlug.containsKey(cleanSlug)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        PluginSettings.Snapshot cfg = settings.get();
        String name = displayName == null || displayName.isBlank() ? cfg.defaultName() : displayName.trim();
        long now = System.currentTimeMillis();
        TraderTemplate template = new TraderTemplate(
                UUID.randomUUID(),
                cleanSlug,
                name,
                cfg.defaultRarity(),
                cfg.defaultTradeMode(),
                cfg.defaultBehavior(),
                OfferPoolMode.FIXED,
                0,
                cfg.defaultAiEnabled(),
                cfg.defaultWanderRadius(),
                false,
                cfg.defaultRarity().ordinal() >= RarityTier.RARE.ordinal(),
                false,
                cfg.defaultRandomIntervalSeconds(),
                -1.0,
                0,
                0,
                cfg.defaultGlobalMaxTrades(),
                cfg.defaultPlayerMaxTrades(),
                cfg.defaultVillagerExperience(),
                false,
                SpawnRules.defaults(),
                VisualProfile.defaultsFor(cfg.defaultRarity()),
                List.of(),
                List.of(),
                1L,
                now,
                now
        );
        return repository.insertTemplate(template).thenApply(inserted -> {
            if (!Boolean.TRUE.equals(inserted)) {
                return Optional.empty();
            }
            putTemplateCache(template);
            return Optional.of(template.copy());
        });
    }

    public CompletableFuture<Boolean> saveTemplate(TraderTemplate modified, long expectedRevision) {
        TraderTemplate snapshot = modified.copy();
        snapshot.touch();
        return repository.updateTemplate(snapshot, expectedRevision).thenApply(updated -> {
            if (Boolean.TRUE.equals(updated)) {
                putTemplateCache(snapshot);
                scheduler.runSync(() -> syncLiveEntitiesForTemplate(snapshot));
            }
            return Boolean.TRUE.equals(updated);
        });
    }

    public CompletableFuture<Boolean> deleteTemplate(TraderTemplate template) {
        return repository.deleteTemplate(template.id(), template.revision()).thenCompose(deleted -> {
            if (!Boolean.TRUE.equals(deleted)) {
                return CompletableFuture.completedFuture(false);
            }
            removeTemplateCache(template.id());
            List<TraderInstance> matching = instancesByEntityId.values().stream()
                    .filter(i -> template.id().equals(i.templateId()))
                    .toList();
            List<CompletableFuture<Boolean>> despawns = new ArrayList<>(matching.size());
            for (TraderInstance inst : matching) {
                despawns.add(despawnTraderWithReason(inst.entityId(), TraderDespawnEvent.Reason.TEMPLATE_DELETED));
            }
            return CompletableFuture.allOf(despawns.toArray(CompletableFuture[]::new)).thenApply(ignored -> true);
        });
    }

    public void exportTemplateYaml(TraderTemplate template) {
        File file = new File(plugin.getDataFolder(), "traders/" + template.slug() + ".yml");
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        YamlConfiguration config = new YamlConfiguration();
        yamlCodec.encode(template, config);
        try {
            config.save(file);
        } catch (IOException ex) {
            logger.log(Level.SEVERE, "Failed exporting template YAML " + file.getName(), ex);
        }
    }

    public CompletableFuture<ImportResult> importTemplateYaml(String nameOrFile, boolean overwrite) {
        String clean = nameOrFile.trim().replace('\\', '/');
        String rel = clean.startsWith("traders/") ? clean : "traders/" + (clean.endsWith(".yml") ? clean : clean + ".yml");
        Map<String, YamlConfiguration> files = loadYamlDirectory("traders");
        YamlConfiguration found = files.get(rel);
        if (found == null) {
            found = files.get(rel.substring("traders/".length()));
        }
        if (found == null) {
            return CompletableFuture.completedFuture(new ImportResult(ImportStatus.NOT_FOUND, null, rel));
        }
        TraderTemplate decoded = yamlCodec.decode(rel, found).template();
        TraderTemplate existing = findExistingForPreset(decoded);
        if (existing != null && !overwrite) {
            return CompletableFuture.completedFuture(new ImportResult(ImportStatus.CONFLICT, existing, rel));
        }
        if (existing == null) {
            return repository.insertTemplate(decoded).thenApply(ok -> {
                if (Boolean.TRUE.equals(ok)) {
                    putTemplateCache(decoded);
                }
                return new ImportResult(ImportStatus.IMPORTED, decoded, rel);
            });
        }
        TraderTemplate merged = mergePreset(existing, decoded);
        return repository.upsertTemplateUnchecked(merged).thenApply(ok -> {
            if (Boolean.TRUE.equals(ok)) {
                putTemplateCache(merged);
                scheduler.runSync(() -> syncLiveEntitiesForTemplate(merged));
            }
            return new ImportResult(ImportStatus.IMPORTED, merged, rel);
        });
    }

    @Override
    public CompletableFuture<TraderInstance> spawnTrader(String slugOrId, Location location) {
        TraderTemplate template = resolveTemplate(slugOrId);
        if (template == null || location == null || location.getWorld() == null) {
            return CompletableFuture.completedFuture(null);
        }
        return spawnInternal(template, location, TraderInstance.SpawnSource.MANUAL, false);
    }

    public CompletableFuture<TraderInstance> spawnInternal(
            TraderTemplate template,
            Location location,
            TraderInstance.SpawnSource source,
            boolean forceLifetime
    ) {
        if (!ready || template == null || location == null || location.getWorld() == null) {
            return CompletableFuture.completedFuture(null);
        }
        PluginSettings.Snapshot cfg = settings.get();
        if (cfg.rejectEmptyTemplate() && template.offers().isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        if (instanceCountInWorld(location.getWorld().getName()) >= cfg.maxPerWorld()) {
            return CompletableFuture.completedFuture(null);
        }
        int templateLimit = template.spawnRules().maxPerTemplate();
        if (templateLimit > 0 && instanceCountForTemplate(template.id()) >= templateLimit) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<TraderInstance> resultFuture = new CompletableFuture<>();
        scheduler.runSync(() -> {
            try {
                TraderInstance spawned = spawnOnMainThread(template, location, source, forceLifetime, cfg);
                resultFuture.complete(spawned);
            } catch (RuntimeException ex) {
                resultFuture.completeExceptionally(ex);
            }
        });
        return resultFuture;
    }

    @Override
    public CompletableFuture<Boolean> despawnTrader(UUID entityId) {
        return despawnTraderWithReason(entityId, TraderDespawnEvent.Reason.MANUAL);
    }

    public CompletableFuture<Boolean> despawnTraderWithReason(UUID entityId, TraderDespawnEvent.Reason reason) {
        TraderInstance instance = instancesByEntityId.remove(entityId);
        if (instance == null) {
            return CompletableFuture.completedFuture(false);
        }
        TraderTemplate template = templatesById.get(instance.templateId());
        scheduler.runSync(() -> {
            Entity entity = Bukkit.getEntity(entityId);
            Location loc = entity != null ? entity.getLocation() : resolveStoredLocation(instance);
            visualService.playDespawnVisuals(entityId, template, loc);
            spawner.removeEscortLlamas(entityId);
            if (entity != null) {
                entity.remove();
            }
            Bukkit.getPluginManager().callEvent(new TraderDespawnEvent(instance, reason));
        });
        return repository.deleteInstance(entityId).thenApply(v -> true);
    }

    @Override
    public CompletableFuture<Boolean> restockInstance(UUID entityId) {
        TraderInstance instance = instancesByEntityId.get(entityId);
        if (instance == null) {
            return CompletableFuture.completedFuture(false);
        }
        TraderTemplate template = templatesById.get(instance.templateId());
        if (template == null) {
            return CompletableFuture.completedFuture(false);
        }
        long now = System.currentTimeMillis();
        List<UUID> nextIds = poolSelector.selectActiveOfferIds(template, ThreadLocalRandom.current());
        long nextRestock = template.restockIntervalMinutes() > 0
                ? now + template.restockIntervalMinutes() * 60_000L
                : 0L;
        TraderInstance updated = instance.withRestocked(nextIds, nextRestock);
        instancesByEntityId.put(entityId, updated);
        return usageService.resetInstanceStock(entityId)
                .thenCompose(v -> repository.saveInstance(updated))
                .thenApply(v -> {
                    scheduler.runSync(() -> {
                        Entity entity = Bukkit.getEntity(entityId);
                        if (entity instanceof WanderingTrader trader && trader.isValid()) {
                            List<TradeOffer> offers = poolSelector.resolveActiveOffers(template, updated);
                            spawner.applyEntityProperties(trader, template, offers, settings.get());
                            visualService.playRestockFeedback(template, trader);
                        }
                        Bukkit.getPluginManager().callEvent(new TraderRestockEvent(template, updated));
                    });
                    return true;
                });
    }

    public void updateRuntimeInstance(TraderInstance updated) {
        if (updated != null && instancesByEntityId.containsKey(updated.entityId())) {
            instancesByEntityId.put(updated.entityId(), updated);
        }
    }

    public CompletableFuture<Void> persistInstanceState(TraderInstance updated) {
        instancesByEntityId.put(updated.entityId(), updated);
        return repository.saveInstance(updated);
    }

    public void reconcileLoadedEntity(Entity entity) {
        if (spawner.isManagedLlama(entity)) {
            Optional<UUID> ownerId = spawner.readLlamaOwnerId(entity);
            if (ownerId.isEmpty() || !instancesByEntityId.containsKey(ownerId.get())) {
                entity.remove();
            }
            return;
        }
        if (!spawner.isManagedTrader(entity) || !(entity instanceof WanderingTrader trader)) {
            return;
        }
        Optional<UUID> instanceId = spawner.readInstanceId(trader);
        TraderInstance instance = instanceId.map(instancesByEntityId::get).orElse(null);
        if (instance == null) {
            trader.remove();
            return;
        }
        TraderTemplate template = templatesById.get(instance.templateId());
        if (template == null) {
            despawnTraderWithReason(instance.entityId(), TraderDespawnEvent.Reason.TEMPLATE_DELETED);
            return;
        }
        List<TradeOffer> offers = poolSelector.resolveActiveOffers(template, instance);
        spawner.applyEntityProperties(trader, template, offers, settings.get());
        spawner.syncEscortLlamas(trader, template);
        visualService.attachVisuals(instance, template, trader, false);
    }

    public void reconcileLoadedWorlds() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (spawner.isManagedTrader(entity) || spawner.isManagedLlama(entity)) {
                    reconcileLoadedEntity(entity);
                }
            }
        }
    }

    public void shutdownCleanup() {
        spawner.cleanupAllManagedLlamas();
        visualService.cleanupAllEntities();
    }

    public boolean isManagedTraderEntity(Entity entity) {
        return spawner.isManagedTrader(entity);
    }

    public Optional<TraderInstance> instanceFromEntity(Entity entity) {
        return spawner.readInstanceId(entity).map(instancesByEntityId::get);
    }

    private Map<String, YamlConfiguration> loadYamlDirectory(String relativeDir) {
        File dir = new File(plugin.getDataFolder(), relativeDir);
        if (!dir.isDirectory()) {
            return Map.of();
        }
        Map<String, YamlConfiguration> out = new LinkedHashMap<>();
        collectYamlFiles(dir, relativeDir, out);
        return out;
    }

    private void collectYamlFiles(File dir, String prefix, Map<String, YamlConfiguration> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                collectYamlFiles(child, prefix + "/" + child.getName(), out);
            } else if (child.isFile() && child.getName().endsWith(".yml")) {
                out.put(prefix + "/" + child.getName(), YamlConfiguration.loadConfiguration(child));
            }
        }
    }

    private TraderInstance spawnOnMainThread(
            TraderTemplate template,
            Location location,
            TraderInstance.SpawnSource source,
            boolean forceLifetime,
            PluginSettings.Snapshot cfg
    ) {
        List<UUID> activeIds = poolSelector.selectActiveOfferIds(template, ThreadLocalRandom.current());
        long now = System.currentTimeMillis();
        long despawnAt = resolveDespawnTimestamp(template, forceLifetime || source != TraderInstance.SpawnSource.MANUAL, cfg, now);
        long restockAt = template.restockIntervalMinutes() > 0
                ? now + template.restockIntervalMinutes() * 60_000L
                : 0L;

        List<TradeOffer> activeOffers = activeOffersFromIds(template, activeIds);
        WanderingTrader entity = spawner.spawnTraderEntity(location, template, activeOffers, cfg);
        spawner.syncEscortLlamas(entity, template);

        TraderInstance instance = new TraderInstance(
                entity.getUniqueId(),
                template.id(),
                location.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getX(),
                location.getY(),
                location.getZ(),
                source,
                activeIds,
                now,
                despawnAt,
                restockAt,
                false,
                TraderInstance.InstanceState.ACTIVE
        );
        instancesByEntityId.put(instance.entityId(), instance);
        repository.saveInstance(instance).exceptionally(err -> {
            logger.log(Level.SEVERE, "Failed persisting spawned trader instance " + instance.entityId(), err);
            return null;
        });
        visualService.attachVisuals(instance, template, entity, true);
        announceSpawn(instance, template, location, cfg);
        Bukkit.getPluginManager().callEvent(new TraderSpawnEvent(template, instance));
        return instance;
    }

    private void announceSpawn(
            TraderInstance instance,
            TraderTemplate template,
            Location loc,
            PluginSettings.Snapshot cfg
    ) {
        if (!template.broadcastOnSpawn()) {
            return;
        }
        Map<String, String> texts = Map.of(
                "entity", IdMatcher.shortId(instance.entityId()),
                "world", loc.getWorld().getName(),
                "x", Integer.toString(loc.getBlockX()),
                "y", Integer.toString(loc.getBlockY()),
                "z", Integer.toString(loc.getBlockZ())
        );
        Map<String, Component> comps = Map.of(
                "name", messages.parse(template.displayName()),
                "rarity", messages.getMessage("rarity." + template.rarity().name().toLowerCase(Locale.ROOT))
        );
        Component broadcast = messages.getMessage("spawn.broadcast", texts, comps);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(broadcast);
        }
        if (cfg.broadcastRareSpawns() && template.rarity().ordinal() >= RarityTier.RARE.ordinal()) {
            Bukkit.getPluginManager().callEvent(new GlobalTraderAnnouncementEvent(
                    Bukkit.getServer().getName(),
                    template.slug(),
                    template.displayName(),
                    template.rarity().name(),
                    loc.getWorld().getName(),
                    loc.getBlockX(),
                    loc.getBlockY(),
                    loc.getBlockZ()
            ));
        }
    }

    private void syncLiveEntitiesForTemplate(TraderTemplate template) {
        PluginSettings.Snapshot cfg = settings.get();
        for (TraderInstance instance : instancesByEntityId.values()) {
            if (!template.id().equals(instance.templateId())) {
                continue;
            }
            Entity entity = Bukkit.getEntity(instance.entityId());
            if (entity instanceof WanderingTrader trader && trader.isValid()) {
                List<TradeOffer> offers = poolSelector.resolveActiveOffers(template, instance);
                spawner.applyEntityProperties(trader, template, offers, cfg);
                spawner.syncEscortLlamas(trader, template);
                visualService.syncTick(instance, template, trader, System.currentTimeMillis());
            }
        }
    }

    private long resolveDespawnTimestamp(
            TraderTemplate template,
            boolean applyLifetime,
            PluginSettings.Snapshot cfg,
            long now
    ) {
        if (!cfg.lifetimeEnabled() || !applyLifetime) {
            return 0L;
        }
        int minutes = template.lifetimeMinutes();
        if (minutes <= 0) {
            int min = cfg.lifetimeMinMinutes();
            int max = cfg.lifetimeMaxMinutes();
            minutes = min >= max ? min : ThreadLocalRandom.current().nextInt(min, max + 1);
        }
        return now + minutes * 60_000L;
    }

    private List<TradeOffer> activeOffersFromIds(TraderTemplate template, List<UUID> ids) {
        return poolSelector.resolveActiveOffers(template, new TraderInstance(
                UUID.randomUUID(), template.id(), "world", 0, 0, 0, 0, 0, 0,
                TraderInstance.SpawnSource.MANUAL, ids, 1L, 0L, 0L, false, TraderInstance.InstanceState.ACTIVE
        ));
    }

    private Location resolveStoredLocation(TraderInstance instance) {
        World world = Bukkit.getWorld(instance.worldName());
        return world == null ? null : new Location(world, instance.x(), instance.y(), instance.z());
    }

    private TraderTemplate findExistingForPreset(TraderTemplate preset) {
        TraderTemplate byId = templatesById.get(preset.id());
        if (byId != null) {
            return byId;
        }
        UUID slugId = templateIdsBySlug.get(preset.slug());
        return slugId == null ? null : templatesById.get(slugId);
    }

    private static TraderTemplate mergePreset(TraderTemplate existing, TraderTemplate preset) {
        long now = System.currentTimeMillis();
        return new TraderTemplate(
                existing.id(),
                preset.slug(),
                preset.displayName(),
                preset.rarity(),
                preset.tradeMode(),
                preset.behaviorProfile(),
                preset.offerPoolMode(),
                preset.offerPoolSize(),
                preset.aiEnabled(),
                preset.wanderRadius(),
                preset.escortLlamas(),
                preset.broadcastOnSpawn(),
                preset.randomSpawnEnabled(),
                preset.randomIntervalSeconds(),
                preset.randomChance(),
                preset.lifetimeMinutes(),
                preset.restockIntervalMinutes(),
                preset.globalMaxTrades(),
                preset.playerMaxTrades(),
                preset.experiencePerTrade(),
                preset.dynamicPricingEnabled(),
                preset.spawnRules(),
                preset.visualProfile(),
                preset.waypoints(),
                preset.offers(),
                existing.revision() + 1L,
                existing.createdAt(),
                Math.max(existing.updatedAt() + 1L, now)
        );
    }

    private void replaceTemplatesCache(List<TraderTemplate> loaded) {
        templatesById.clear();
        templateIdsBySlug.clear();
        for (TraderTemplate template : loaded) {
            putTemplateCache(template);
        }
    }

    private void putTemplateCache(TraderTemplate template) {
        TraderTemplate copy = template.copy();
        templatesById.put(copy.id(), copy);
        templateIdsBySlug.put(copy.slug(), copy.id());
    }

    private void removeTemplateCache(UUID id) {
        TraderTemplate removed = templatesById.remove(id);
        if (removed != null) {
            templateIdsBySlug.remove(removed.slug());
        }
    }

    public enum ImportStatus {
        IMPORTED, NOT_FOUND, CONFLICT
    }

    public record ImportResult(ImportStatus status, TraderTemplate template, String filePath) {}
}
