package org.kennji.wanderingtrader.model;

import java.util.Objects;

public record WaypointNode(
        String worldName,
        double x,
        double y,
        double z,
        int pauseSeconds
) {
    public WaypointNode {
        worldName = Objects.requireNonNull(worldName, "worldName").trim();
        if (worldName.isEmpty() || worldName.length() > 256) {
            throw new IllegalArgumentException("Invalid waypoint worldName");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Waypoint coordinates must be finite");
        }
        pauseSeconds = Math.max(0, Math.min(3600, pauseSeconds));
    }
}
