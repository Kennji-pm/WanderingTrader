package org.kennji.wanderingtrader.api;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;

public final class TraderPreTradeEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final TraderTemplate template;
    private final TraderInstance instance;
    private final TradeOffer offer;
    private final int quantity;
    private final double moneyCost;
    private final int pointsCost;
    private boolean cancelled;

    public TraderPreTradeEvent(Player player, TraderTemplate template, TraderInstance instance,
                               TradeOffer offer, int quantity, double moneyCost, int pointsCost) {
        super(!Bukkit.isPrimaryThread());
        this.player = player;
        this.template = template;
        this.instance = instance;
        this.offer = offer;
        this.quantity = quantity;
        this.moneyCost = moneyCost;
        this.pointsCost = pointsCost;
    }

    public Player player() { return player; }
    public TraderTemplate template() { return template; }
    public TraderInstance instance() { return instance; }
    public TradeOffer offer() { return offer; }
    public int quantity() { return quantity; }
    public double moneyCost() { return moneyCost; }
    public int pointsCost() { return pointsCost; }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
