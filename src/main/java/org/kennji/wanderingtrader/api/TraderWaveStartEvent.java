package org.kennji.wanderingtrader.api;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class TraderWaveStartEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final String scheduleId;
    private final String templateSlug;
    private final int spawnedCount;

    public TraderWaveStartEvent(String scheduleId, String templateSlug, int spawnedCount) {
        super(!Bukkit.isPrimaryThread());
        this.scheduleId = scheduleId;
        this.templateSlug = templateSlug;
        this.spawnedCount = spawnedCount;
    }

    public String scheduleId() { return scheduleId; }
    public String templateSlug() { return templateSlug; }
    public int spawnedCount() { return spawnedCount; }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
