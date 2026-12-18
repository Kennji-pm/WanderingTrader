package org.kennji.wanderingtrader.model;

import java.util.List;
import java.util.Objects;

public record VisualProfile(
        List<String> hologramLines,
        double hologramHeightOffset,
        String arrivalEffect,
        String auraEffect,
        String tradeEffect,
        String departureEffect,
        String spawnSound,
        String tradeSound,
        String despawnSound,
        boolean glowing
) {
    public VisualProfile {
        hologramLines = hologramLines == null ? List.of() : List.copyOf(hologramLines);
        hologramHeightOffset = Double.isFinite(hologramHeightOffset)
                ? Math.max(1.5, Math.min(5.0, hologramHeightOffset))
                : 2.35;
        arrivalEffect = Objects.requireNonNullElse(arrivalEffect, "trader_arrival").trim();
        auraEffect = Objects.requireNonNullElse(auraEffect, "trader_aura").trim();
        tradeEffect = Objects.requireNonNullElse(tradeEffect, "trader_trade_burst").trim();
        departureEffect = Objects.requireNonNullElse(departureEffect, "trader_departure").trim();
        spawnSound = Objects.requireNonNullElse(spawnSound, "ENTITY_WANDERING_TRADER_APPEARED").trim();
        tradeSound = Objects.requireNonNullElse(tradeSound, "ENTITY_EXPERIENCE_ORB_PICKUP").trim();
        despawnSound = Objects.requireNonNullElse(despawnSound, "ENTITY_ENDERMAN_TELEPORT").trim();
    }

    public static VisualProfile defaultsFor(RarityTier rarity) {
        RarityTier tier = Objects.requireNonNullElse(rarity, RarityTier.COMMON);
        return new VisualProfile(
                List.of(
                        "{rarity}",
                        "{name}",
                        "<gray>Departs in:</gray> <aqua>{countdown}</aqua> <dark_gray>•</dark_gray> <gray>Offers:</gray> <white>{offers}</white>"
                ),
                2.35,
                tier.defaultArrivalEffect(),
                tier.defaultAuraEffect(),
                "trader_trade_burst",
                tier.defaultDepartureEffect(),
                "ENTITY_WANDERING_TRADER_APPEARED",
                "ENTITY_EXPERIENCE_ORB_PICKUP",
                "ENTITY_ENDERMAN_TELEPORT",
                tier.defaultGlow()
        );
    }
}
