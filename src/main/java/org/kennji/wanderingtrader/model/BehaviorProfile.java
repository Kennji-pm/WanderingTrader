package org.kennji.wanderingtrader.model;

import java.util.Locale;

public enum BehaviorProfile {
    WANDER_ANCHORED,
    WAYPOINT_PATROL,
    STATIONARY_LOOK,
    VANILLA_FREE;

    public static BehaviorProfile parse(String raw, BehaviorProfile fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
