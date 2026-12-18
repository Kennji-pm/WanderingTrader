package org.kennji.wanderingtrader.model;

import java.util.Objects;
import java.util.UUID;

public record InstanceOfferStock(
        UUID instanceId,
        UUID offerId,
        int globalUsed,
        double currentDemand,
        long lastTradedAt
) {
    public InstanceOfferStock {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(offerId, "offerId");
        globalUsed = Math.max(0, globalUsed);
        currentDemand = Double.isFinite(currentDemand) ? Math.max(0.0, currentDemand) : 0.0;
        lastTradedAt = Math.max(0L, lastTradedAt);
    }
}
