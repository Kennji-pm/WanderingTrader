package org.kennji.wanderingtrader.api;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.kennji.wanderingtrader.model.TraderInstance;

public final class TraderDespawnEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    public enum Reason { EXPIRED, MANUAL, TEMPLATE_DELETED, ENTITY_REMOVED, SHUTDOWN }

    private final TraderInstance instance;
    private final Reason reason;

    public TraderDespawnEvent(TraderInstance instance, Reason reason) {
        super(!Bukkit.isPrimaryThread());
        this.instance = instance;
        this.reason = reason;
    }

    public TraderInstance instance() { return instance; }
    public Reason reason() { return reason; }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
