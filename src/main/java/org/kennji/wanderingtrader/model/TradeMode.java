package org.kennji.wanderingtrader.model;

import java.util.Locale;

public enum TradeMode {
    CUSTOM_GUI,
    VANILLA_MERCHANT,
    HYBRID;

    public boolean supportsCustomGui() {
        return this == CUSTOM_GUI || this == HYBRID;
    }

    public boolean supportsVanillaMerchant() {
        return this == VANILLA_MERCHANT || this == HYBRID;
    }

    public static TradeMode parse(String raw, TradeMode fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
