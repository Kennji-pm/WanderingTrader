package org.kennji.wanderingtrader.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.TradeMode;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class PluginSettings {
    public static final int CURRENT_VERSION = 5;

    private final JavaPlugin plugin;
    private volatile Snapshot snapshot;

    public PluginSettings(JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public void load() {
        plugin.saveDefaultConfig();
        this.snapshot = parse(plugin.getConfig());
    }

    public void reload() {
        plugin.reloadConfig();
        this.snapshot = parse(plugin.getConfig());
    }

    public Snapshot get() {
        Snapshot current = snapshot;
        if (current == null) {
            throw new IllegalStateException("Settings have not been loaded");
        }
        return current;
    }

    private static Snapshot parse(FileConfiguration c) {
        int version = requiredInt(c, "config-version");
        if (version != CURRENT_VERSION) {
            throw new IllegalArgumentException("Unsupported config-version " + version + "; expected " + CURRENT_VERSION);
        }
        Set<Material> allowed = materials(c.getStringList("spawn.allowed-blocks"), "spawn.allowed-blocks");
        Set<Material> forbidden = materials(c.getStringList("spawn.forbidden-blocks"), "spawn.forbidden-blocks");
        EnumSet<Material> overlap = allowed.isEmpty() ? EnumSet.noneOf(Material.class) : EnumSet.copyOf(allowed);
        overlap.retainAll(forbidden);
        if (!overlap.isEmpty()) {
            throw new IllegalArgumentException("Allowed and forbidden spawn blocks overlap: " + overlap);
        }

        Map<String, Double> biomeWeights = new LinkedHashMap<>();
        ConfigurationSection biomeSection = c.getConfigurationSection("spawn.biome-weights");
        if (biomeSection != null) {
            for (String key : biomeSection.getKeys(false)) {
                double weight = biomeSection.getDouble(key, Double.NaN);
                if (!Double.isFinite(weight) || weight < 0.0) {
                    throw new IllegalArgumentException("Invalid biome weight for " + key + ": " + weight);
                }
                biomeWeights.put(key.toUpperCase(Locale.ROOT), weight);
            }
        }

        Snapshot s = new Snapshot(
                requiredString(c, "npc.default-name"),
                RarityTier.parse(c.getString("npc.default-rarity", "COMMON"), RarityTier.COMMON),
                TradeMode.parse(c.getString("npc.default-trade-mode", "CUSTOM_GUI"), TradeMode.CUSTOM_GUI),
                BehaviorProfile.parse(c.getString("npc.default-behavior", "WANDER_ANCHORED"), BehaviorProfile.WANDER_ANCHORED),
                requiredBoolean(c, "npc.default-ai-enabled"),
                rangedInt(c, "npc.default-wander-radius", 0, 128),
                requiredBoolean(c, "npc.silent"),
                requiredBoolean(c, "npc.remove-when-far-away"),
                c.getBoolean("npc.protect-from-damage", false),
                rangedInt(c, "spawn.max-per-world", 1, 10_000),
                requiredBoolean(c, "spawn.require-safe-location"),
                rangedInt(c, "spawn.manual-search-radius", 0, 32),
                rangedInt(c, "spawn.random-search-attempts", 1, 256),
                rangedInt(c, "spawn.random-radius", 4, 256),
                rangedInt(c, "spawn.random-min-radius", 0, 255),
                rangedInt(c, "spawn.avoid-player-radius", 0, 128),
                rangedInt(c, "spawn.avoid-other-trader-radius", 0, 128),
                requiredBoolean(c, "spawn.use-loaded-chunks-only"),
                allowed,
                forbidden,
                Map.copyOf(biomeWeights),
                requiredBoolean(c, "random-spawn.enabled"),
                rangedInt(c, "random-spawn.scheduler-period-seconds", 1, 300),
                rangedInt(c, "random-spawn.default-interval-seconds", 5, 86_400),
                rangedDouble(c, "random-spawn.default-chance", 0.0, 1.0),
                requiredBoolean(c, "random-spawn.require-online-player"),
                requiredBoolean(c, "lifetime.enabled"),
                requiredBoolean(c, "lifetime.manual-spawns-use-lifetime"),
                rangedInt(c, "lifetime.sweep-period-seconds", 1, 300),
                rangedInt(c, "lifetime.default-min-minutes", 1, 5_256_000),
                rangedInt(c, "lifetime.default-max-minutes", 1, 5_256_000),
                rangedInt(c, "lifetime.warning-minutes", 0, 1_440),
                rangedInt(c, "lifetime.warning-radius", 1, 256),
                rangedInt(c, "trade.default-max-uses-per-offer", 1, Integer.MAX_VALUE),
                rangedInt(c, "trade.default-global-max-trades", 0, Integer.MAX_VALUE),
                rangedInt(c, "trade.default-player-max-trades", 0, Integer.MAX_VALUE),
                rangedInt(c, "trade.default-villager-experience", 0, Integer.MAX_VALUE),
                requiredBoolean(c, "trade.default-player-experience-reward"),
                (float) rangedDouble(c, "trade.default-price-multiplier", 0.0, Float.MAX_VALUE),
                requiredBoolean(c, "trade.reject-empty-template"),
                requiredBoolean(c, "trade.drop-if-inventory-full"),
                requiredString(c, "economy.default-currency"),
                requiredBoolean(c, "economy.prefer-excellent-economy"),
                rangedDouble(c, "economy.demand-decay-per-minute", 0.0, 100.0),
                requiredBoolean(c, "visuals.hologram-enabled"),
                rangedInt(c, "visuals.hologram-view-distance", 8, 96),
                requiredBoolean(c, "visuals.nspe-enabled"),
                rangedInt(c, "visuals.aura-period-ticks", 10, 600),
                requiredBoolean(c, "visuals.sounds-enabled"),
                rangedInt(c, "ai.brain-tick-interval-ticks", 5, 100),
                rangedInt(c, "ai.look-at-player-radius", 2, 24),
                requiredBoolean(c, "radar.enabled"),
                rangedInt(c, "radar.particle-trail-interval-ticks", 10, 200),
                requiredBoolean(c, "radar.enable-scoreboard-hud"),
                requiredBoolean(c, "cross-server.broadcast-rare-spawns"),
                requiredBoolean(c, "cross-server.distributed-wave-lock"),
                rangedInt(c, "performance.max-command-suggestions", 5, 200),
                rangedInt(c, "performance.history-page-size", 5, 50)
        );
        if (s.randomMinRadius() >= s.randomRadius()) {
            throw new IllegalArgumentException("spawn.random-min-radius must be smaller than spawn.random-radius");
        }
        if (s.lifetimeMinMinutes() > s.lifetimeMaxMinutes()) {
            throw new IllegalArgumentException("lifetime.default-min-minutes must be <= lifetime.default-max-minutes");
        }
        return s;
    }

    private static String requiredString(ConfigurationSection c, String path) {
        String v = c.getString(path, null);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("Missing/blank config key: " + path);
        }
        return v;
    }

    private static boolean requiredBoolean(ConfigurationSection c, String path) {
        Object v = c.get(path, null);
        if (!(v instanceof Boolean b)) {
            throw new IllegalArgumentException("Missing/invalid boolean config key: " + path);
        }
        return b;
    }

    private static int requiredInt(ConfigurationSection c, String path) {
        Object v = c.get(path, null);
        if (!(v instanceof Number n)) {
            throw new IllegalArgumentException("Missing/invalid integer config key: " + path);
        }
        double d = n.doubleValue();
        int i = n.intValue();
        if (!Double.isFinite(d) || d != i) {
            throw new IllegalArgumentException("Config key must be an integer: " + path);
        }
        return i;
    }

    private static int rangedInt(ConfigurationSection c, String path, int min, int max) {
        int v = requiredInt(c, path);
        if (v < min || v > max) {
            throw new IllegalArgumentException(path + " must be in [" + min + ", " + max + "]");
        }
        return v;
    }

    private static double rangedDouble(ConfigurationSection c, String path, double min, double max) {
        Object v = c.get(path, null);
        if (!(v instanceof Number n)) {
            throw new IllegalArgumentException("Missing/invalid numeric config key: " + path);
        }
        double d = n.doubleValue();
        if (!Double.isFinite(d) || d < min || d > max) {
            throw new IllegalArgumentException(path + " must be in [" + min + ", " + max + "]");
        }
        return d;
    }

    private static Set<Material> materials(List<String> values, String path) {
        EnumSet<Material> set = EnumSet.noneOf(Material.class);
        for (String raw : values) {
            Material m = Material.matchMaterial(raw);
            if (m == null || !m.isBlock()) {
                throw new IllegalArgumentException("Unknown/non-block material at " + path + ": " + raw);
            }
            set.add(m);
        }
        return Collections.unmodifiableSet(set);
    }

    public record Snapshot(
            String defaultName,
            RarityTier defaultRarity,
            TradeMode defaultTradeMode,
            BehaviorProfile defaultBehavior,
            boolean defaultAiEnabled,
            int defaultWanderRadius,
            boolean silent,
            boolean removeWhenFarAway,
            boolean protectFromDamage,
            int maxPerWorld,
            boolean requireSafeLocation,
            int manualSearchRadius,
            int randomSearchAttempts,
            int randomRadius,
            int randomMinRadius,
            int avoidPlayerRadius,
            int avoidOtherTraderRadius,
            boolean useLoadedChunksOnly,
            Set<Material> allowedBlocks,
            Set<Material> forbiddenBlocks,
            Map<String, Double> biomeWeights,
            boolean randomSpawnEnabled,
            int randomSchedulerPeriodSeconds,
            int defaultRandomIntervalSeconds,
            double defaultRandomChance,
            boolean requireOnlinePlayer,
            boolean lifetimeEnabled,
            boolean manualSpawnsUseLifetime,
            int lifetimeSweepPeriodSeconds,
            int lifetimeMinMinutes,
            int lifetimeMaxMinutes,
            int lifetimeWarningMinutes,
            int lifetimeWarningRadius,
            int defaultMaxUsesPerOffer,
            int defaultGlobalMaxTrades,
            int defaultPlayerMaxTrades,
            int defaultVillagerExperience,
            boolean defaultPlayerExperienceReward,
            float defaultPriceMultiplier,
            boolean rejectEmptyTemplate,
            boolean dropIfInventoryFull,
            String defaultCurrency,
            boolean preferExcellentEconomy,
            double demandDecayPerMinute,
            boolean hologramEnabled,
            int hologramViewDistance,
            boolean nspeEnabled,
            int auraPeriodTicks,
            boolean soundsEnabled,
            int brainTickIntervalTicks,
            int lookAtPlayerRadius,
            boolean radarEnabled,
            int radarParticleTrailIntervalTicks,
            boolean enableScoreboardHud,
            boolean broadcastRareSpawns,
            boolean distributedWaveLock,
            int maxCommandSuggestions,
            int historyPageSize
    ) {}
}
