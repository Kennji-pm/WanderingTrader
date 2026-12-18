package org.kennji.wanderingtrader.model;

import java.util.Locale;

public enum RarityTier {
    COMMON("<#9CA3AF>Common</#9CA3AF>", false, "trader_aura", "trader_arrival", "trader_departure"),
    UNCOMMON("<#34D399>Uncommon</#34D399>", false, "trader_aura", "trader_arrival", "trader_departure"),
    RARE("<#38BDF8>Rare</#38BDF8>", true, "trader_aura", "trader_arrival", "trader_departure"),
    EPIC("<gradient:#A78BFA:#EC4899>Epic</gradient>", true, "trader_aura", "trader_arrival", "trader_departure"),
    MYTHIC("<gradient:#F59E0B:#FB7185><bold>MYTHIC</bold></gradient>", true, "trader_aura", "trader_arrival", "trader_departure");

    private final String defaultBadge;
    private final boolean defaultGlow;
    private final String defaultAuraEffect;
    private final String defaultArrivalEffect;
    private final String defaultDepartureEffect;

    RarityTier(String defaultBadge, boolean defaultGlow, String defaultAuraEffect,
               String defaultArrivalEffect, String defaultDepartureEffect) {
        this.defaultBadge = defaultBadge;
        this.defaultGlow = defaultGlow;
        this.defaultAuraEffect = defaultAuraEffect;
        this.defaultArrivalEffect = defaultArrivalEffect;
        this.defaultDepartureEffect = defaultDepartureEffect;
    }

    public String defaultBadge() { return defaultBadge; }
    public boolean defaultGlow() { return defaultGlow; }
    public String defaultAuraEffect() { return defaultAuraEffect; }
    public String defaultArrivalEffect() { return defaultArrivalEffect; }
    public String defaultDepartureEffect() { return defaultDepartureEffect; }

    public static RarityTier parse(String raw, RarityTier fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
