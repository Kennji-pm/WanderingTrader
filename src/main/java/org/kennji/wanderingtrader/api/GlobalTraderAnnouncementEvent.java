package org.kennji.wanderingtrader.api;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class GlobalTraderAnnouncementEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final String originServer;
    private final String templateSlug;
    private final String displayName;
    private final String rarity;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;

    public GlobalTraderAnnouncementEvent(String originServer, String templateSlug, String displayName,
                                         String rarity, String worldName, int x, int y, int z) {
        super(!Bukkit.isPrimaryThread());
        this.originServer = originServer;
        this.templateSlug = templateSlug;
        this.displayName = displayName;
        this.rarity = rarity;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public String originServer() { return originServer; }
    public String templateSlug() { return templateSlug; }
    public String displayName() { return displayName; }
    public String rarity() { return rarity; }
    public String worldName() { return worldName; }
    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
