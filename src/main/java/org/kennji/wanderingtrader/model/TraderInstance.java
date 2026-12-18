package org.kennji.wanderingtrader.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record TraderInstance(
        UUID entityId,
        UUID templateId,
        String worldName,
        double x,
        double y,
        double z,
        double anchorX,
        double anchorY,
        double anchorZ,
        SpawnSource spawnSource,
        List<UUID> activeOfferIds,
        long spawnedAt,
        long despawnAt,
        long nextRestockAt,
        boolean warningSent,
        InstanceState state
) {
    public enum SpawnSource {
        MANUAL, RANDOM, WAVE, SCHEDULE
    }

    public enum InstanceState {
        ACTIVE, DESPAWNING
    }

    public TraderInstance {
        Objects.requireNonNull(entityId, "entityId");
        Objects.requireNonNull(templateId, "templateId");
        worldName = Objects.requireNonNull(worldName, "worldName").trim();
        if (worldName.isEmpty() || worldName.length() > 256) {
            throw new IllegalArgumentException("Invalid worldName");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(anchorX) || !Double.isFinite(anchorY) || !Double.isFinite(anchorZ)) {
            throw new IllegalArgumentException("Instance coordinates must be finite");
        }
        spawnSource = Objects.requireNonNullElse(spawnSource, SpawnSource.MANUAL);
        activeOfferIds = activeOfferIds == null ? List.of() : List.copyOf(activeOfferIds);
        if (spawnedAt <= 0L) throw new IllegalArgumentException("spawnedAt must be positive");
        if (despawnAt < 0L || (despawnAt > 0L && despawnAt < spawnedAt)) {
            throw new IllegalArgumentException("despawnAt must be zero or >= spawnedAt");
        }
        nextRestockAt = Math.max(0L, nextRestockAt);
        state = Objects.requireNonNullElse(state, InstanceState.ACTIVE);
    }

    public TraderInstance withPosition(String world, double newX, double newY, double newZ) {
        return new TraderInstance(entityId, templateId, world, newX, newY, newZ,
                anchorX, anchorY, anchorZ, spawnSource, activeOfferIds, spawnedAt, despawnAt,
                nextRestockAt, warningSent, state);
    }

    public TraderInstance withWarningSent(boolean sent) {
        return new TraderInstance(entityId, templateId, worldName, x, y, z,
                anchorX, anchorY, anchorZ, spawnSource, activeOfferIds, spawnedAt, despawnAt,
                nextRestockAt, sent, state);
    }

    public TraderInstance withRestocked(List<UUID> nextOffers, long nextRestock) {
        return new TraderInstance(entityId, templateId, worldName, x, y, z,
                anchorX, anchorY, anchorZ, spawnSource, nextOffers, spawnedAt, despawnAt,
                nextRestock, warningSent, state);
    }

    public TraderInstance withState(InstanceState nextState) {
        return new TraderInstance(entityId, templateId, worldName, x, y, z,
                anchorX, anchorY, anchorZ, spawnSource, activeOfferIds, spawnedAt, despawnAt,
                nextRestockAt, warningSent, nextState);
    }
}
