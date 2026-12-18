package org.kennji.wanderingtrader.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class TraderTemplate {
    private final UUID id;
    private String slug;
    private String displayName;
    private RarityTier rarity;
    private TradeMode tradeMode;
    private BehaviorProfile behaviorProfile;
    private OfferPoolMode offerPoolMode;
    private int offerPoolSize;
    private boolean aiEnabled;
    private int wanderRadius;
    private boolean escortLlamas;
    private boolean broadcastOnSpawn;
    private boolean randomSpawnEnabled;
    private int randomIntervalSeconds;
    private double randomChance;
    private int lifetimeMinutes;
    private int restockIntervalMinutes;
    private int globalMaxTrades;
    private int playerMaxTrades;
    private int experiencePerTrade;
    private boolean dynamicPricingEnabled;
    private SpawnRules spawnRules;
    private VisualProfile visualProfile;
    private List<WaypointNode> waypoints;
    private List<TradeOffer> offers;
    private long revision;
    private final long createdAt;
    private long updatedAt;

    public TraderTemplate(
            UUID id,
            String slug,
            String displayName,
            RarityTier rarity,
            TradeMode tradeMode,
            BehaviorProfile behaviorProfile,
            OfferPoolMode offerPoolMode,
            int offerPoolSize,
            boolean aiEnabled,
            int wanderRadius,
            boolean escortLlamas,
            boolean broadcastOnSpawn,
            boolean randomSpawnEnabled,
            int randomIntervalSeconds,
            double randomChance,
            int lifetimeMinutes,
            int restockIntervalMinutes,
            int globalMaxTrades,
            int playerMaxTrades,
            int experiencePerTrade,
            boolean dynamicPricingEnabled,
            SpawnRules spawnRules,
            VisualProfile visualProfile,
            List<WaypointNode> waypoints,
            List<TradeOffer> offers,
            long revision,
            long createdAt,
            long updatedAt
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.slug = validateSlug(slug);
        this.displayName = validateName(displayName);
        this.rarity = Objects.requireNonNullElse(rarity, RarityTier.COMMON);
        this.tradeMode = Objects.requireNonNullElse(tradeMode, TradeMode.CUSTOM_GUI);
        this.behaviorProfile = Objects.requireNonNullElse(behaviorProfile, BehaviorProfile.WANDER_ANCHORED);
        this.offerPoolMode = Objects.requireNonNullElse(offerPoolMode, OfferPoolMode.FIXED);
        this.offerPoolSize = Math.max(0, offerPoolSize);
        this.aiEnabled = aiEnabled;
        this.wanderRadius = range(wanderRadius, 0, 128, "wanderRadius");
        this.escortLlamas = escortLlamas;
        this.broadcastOnSpawn = broadcastOnSpawn;
        this.randomSpawnEnabled = randomSpawnEnabled;
        this.randomIntervalSeconds = nonNegative(randomIntervalSeconds, "randomIntervalSeconds");
        if (!Double.isFinite(randomChance) || randomChance < -1.0 || randomChance > 1.0) {
            throw new IllegalArgumentException("randomChance must be -1 (inherit) or between 0 and 1");
        }
        this.randomChance = randomChance;
        this.lifetimeMinutes = nonNegative(lifetimeMinutes, "lifetimeMinutes");
        this.restockIntervalMinutes = nonNegative(restockIntervalMinutes, "restockIntervalMinutes");
        this.globalMaxTrades = nonNegative(globalMaxTrades, "globalMaxTrades");
        this.playerMaxTrades = nonNegative(playerMaxTrades, "playerMaxTrades");
        this.experiencePerTrade = nonNegative(experiencePerTrade, "experiencePerTrade");
        this.dynamicPricingEnabled = dynamicPricingEnabled;
        this.spawnRules = Objects.requireNonNullElseGet(spawnRules, SpawnRules::defaults);
        this.visualProfile = Objects.requireNonNullElseGet(visualProfile, () -> VisualProfile.defaultsFor(this.rarity));
        this.waypoints = waypoints == null ? new ArrayList<>() : new ArrayList<>(waypoints);
        this.offers = copyOffers(offers);
        this.revision = Math.max(1L, revision);
        if (createdAt <= 0L || updatedAt <= 0L || updatedAt < createdAt) {
            throw new IllegalArgumentException("Invalid template timestamps");
        }
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID id() { return id; }
    public String slug() { return slug; }
    public void slug(String value) { this.slug = validateSlug(value); }
    public String displayName() { return displayName; }
    public void displayName(String value) { this.displayName = validateName(value); }
    public RarityTier rarity() { return rarity; }
    public void rarity(RarityTier value) { this.rarity = Objects.requireNonNull(value); }
    public TradeMode tradeMode() { return tradeMode; }
    public void tradeMode(TradeMode value) { this.tradeMode = Objects.requireNonNull(value); }
    public BehaviorProfile behaviorProfile() { return behaviorProfile; }
    public void behaviorProfile(BehaviorProfile value) { this.behaviorProfile = Objects.requireNonNull(value); }
    public OfferPoolMode offerPoolMode() { return offerPoolMode; }
    public void offerPoolMode(OfferPoolMode value) { this.offerPoolMode = Objects.requireNonNull(value); }
    public int offerPoolSize() { return offerPoolSize; }
    public void offerPoolSize(int value) { this.offerPoolSize = Math.max(0, Math.min(54, value)); }
    public boolean aiEnabled() { return aiEnabled; }
    public void aiEnabled(boolean value) { this.aiEnabled = value; }
    public int wanderRadius() { return wanderRadius; }
    public void wanderRadius(int value) { this.wanderRadius = Math.max(0, Math.min(128, value)); }
    public boolean escortLlamas() { return escortLlamas; }
    public void escortLlamas(boolean value) { this.escortLlamas = value; }
    public boolean broadcastOnSpawn() { return broadcastOnSpawn; }
    public void broadcastOnSpawn(boolean value) { this.broadcastOnSpawn = value; }
    public boolean randomSpawnEnabled() { return randomSpawnEnabled; }
    public void randomSpawnEnabled(boolean value) { this.randomSpawnEnabled = value; }
    public int randomIntervalSeconds() { return randomIntervalSeconds; }
    public void randomIntervalSeconds(int value) { this.randomIntervalSeconds = Math.max(0, value); }
    public double randomChance() { return randomChance; }
    public void randomChance(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("randomChance must be finite");
        this.randomChance = Math.max(-1.0, Math.min(1.0, value));
    }
    public int lifetimeMinutes() { return lifetimeMinutes; }
    public void lifetimeMinutes(int value) { this.lifetimeMinutes = Math.max(0, value); }
    public int restockIntervalMinutes() { return restockIntervalMinutes; }
    public void restockIntervalMinutes(int value) { this.restockIntervalMinutes = Math.max(0, value); }
    public int globalMaxTrades() { return globalMaxTrades; }
    public void globalMaxTrades(int value) { this.globalMaxTrades = Math.max(0, value); }
    public int playerMaxTrades() { return playerMaxTrades; }
    public void playerMaxTrades(int value) { this.playerMaxTrades = Math.max(0, value); }
    public int experiencePerTrade() { return experiencePerTrade; }
    public void experiencePerTrade(int value) { this.experiencePerTrade = Math.max(0, value); }
    public boolean dynamicPricingEnabled() { return dynamicPricingEnabled; }
    public void dynamicPricingEnabled(boolean value) { this.dynamicPricingEnabled = value; }
    public SpawnRules spawnRules() { return spawnRules; }
    public void spawnRules(SpawnRules value) { this.spawnRules = Objects.requireNonNull(value); }
    public VisualProfile visualProfile() { return visualProfile; }
    public void visualProfile(VisualProfile value) { this.visualProfile = Objects.requireNonNull(value); }
    public List<WaypointNode> waypoints() { return List.copyOf(waypoints); }
    public void waypoints(List<WaypointNode> value) { this.waypoints = value == null ? new ArrayList<>() : new ArrayList<>(value); }
    public List<TradeOffer> offers() { return List.copyOf(offers); }
    public void offers(List<TradeOffer> values) { this.offers = copyOffers(values); }
    public long revision() { return revision; }
    public long createdAt() { return createdAt; }
    public long updatedAt() { return updatedAt; }

    public void touch() {
        this.revision = revision == Long.MAX_VALUE ? Long.MAX_VALUE : revision + 1L;
        long next = updatedAt == Long.MAX_VALUE ? Long.MAX_VALUE : updatedAt + 1L;
        this.updatedAt = Math.max(System.currentTimeMillis(), Math.max(createdAt, next));
    }

    public TraderTemplate copy() {
        return new TraderTemplate(
                id, slug, displayName, rarity, tradeMode, behaviorProfile, offerPoolMode, offerPoolSize,
                aiEnabled, wanderRadius, escortLlamas, broadcastOnSpawn, randomSpawnEnabled,
                randomIntervalSeconds, randomChance, lifetimeMinutes, restockIntervalMinutes,
                globalMaxTrades, playerMaxTrades, experiencePerTrade, dynamicPricingEnabled,
                spawnRules, visualProfile, waypoints, offers, revision, createdAt, updatedAt
        );
    }

    public static String normalizeSlug(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "_")
                .replaceAll("^_+|_+$", "");
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    private static String validateSlug(String raw) {
        String s = normalizeSlug(raw);
        if (s.isEmpty() || !s.matches("[a-z0-9][a-z0-9_-]{0,63}")) {
            throw new IllegalArgumentException("Invalid template slug: " + raw);
        }
        return s;
    }

    private static String validateName(String value) {
        String normalized = Objects.requireNonNull(value, "displayName").trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException("displayName cannot be blank");
        if (normalized.length() > 256) throw new IllegalArgumentException("displayName cannot exceed 256 characters");
        return normalized;
    }

    private static int nonNegative(int value, String field) {
        if (value < 0) throw new IllegalArgumentException(field + " cannot be negative");
        return value;
    }

    private static int range(int value, int min, int max, String field) {
        if (value < min || value > max) throw new IllegalArgumentException(field + " must be in [" + min + ", " + max + "]");
        return value;
    }

    private static List<TradeOffer> copyOffers(List<TradeOffer> values) {
        Objects.requireNonNull(values, "offers");
        if (values.size() > 10_000) throw new IllegalArgumentException("Too many trade offers");
        List<TradeOffer> copy = new ArrayList<>(values.size());
        for (TradeOffer value : values) {
            copy.add(Objects.requireNonNull(value, "offer").copy());
        }
        return copy;
    }
}
