package org.kennji.wanderingtrader.model;

import java.util.Locale;

public enum OfferPoolMode {
    FIXED,
    RANDOM_WEIGHTED;

    public static OfferPoolMode parse(String raw, OfferPoolMode fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
