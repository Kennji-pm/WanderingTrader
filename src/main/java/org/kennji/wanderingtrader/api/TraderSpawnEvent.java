package org.kennji.wanderingtrader.api;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;

public final class TraderSpawnEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final TraderTemplate template;
    private final TraderInstance instance;

    public TraderSpawnEvent(TraderTemplate template, TraderInstance instance) {
        super(!Bukkit.isPrimaryThread());
        this.template = template;
        this.instance = instance;
    }

    public TraderTemplate template() { return template; }
    public TraderInstance instance() { return instance; }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
