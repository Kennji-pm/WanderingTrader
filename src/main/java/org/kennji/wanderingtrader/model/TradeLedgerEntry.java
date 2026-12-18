package org.kennji.wanderingtrader.model;

import java.util.Objects;
import java.util.UUID;

public record TradeLedgerEntry(
        UUID txId,
        UUID instanceId,
        UUID templateId,
        UUID offerId,
        UUID playerUuid,
        String playerName,
        int quantity,
        double moneySpent,
        int pointsSpent,
        long tradedAt
) {
    public TradeLedgerEntry {
        Objects.requireNonNull(txId, "txId");
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(templateId, "templateId");
        Objects.requireNonNull(offerId, "offerId");
        Objects.requireNonNull(playerUuid, "playerUuid");
        playerName = Objects.requireNonNullElse(playerName, "unknown").trim();
        if (playerName.length() > 32) playerName = playerName.substring(0, 32);
        quantity = Math.max(1, quantity);
        moneySpent = Double.isFinite(moneySpent) ? Math.max(0.0, moneySpent) : 0.0;
        pointsSpent = Math.max(0, pointsSpent);
        tradedAt = Math.max(1L, tradedAt);
    }
}
