package org.kennji.wanderingtrader.api;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;

public final class TraderPostTradeEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final TraderTemplate template;
    private final TraderInstance instance;
    private final TradeOffer offer;
    private final int quantity;
    private final double moneyPaid;
    private final int pointsPaid;

    public TraderPostTradeEvent(Player player, TraderTemplate template, TraderInstance instance,
                                TradeOffer offer, int quantity, double moneyPaid, int pointsPaid) {
        super(!Bukkit.isPrimaryThread());
        this.player = player;
        this.template = template;
        this.instance = instance;
        this.offer = offer;
        this.quantity = quantity;
        this.moneyPaid = moneyPaid;
        this.pointsPaid = pointsPaid;
    }

    public Player player() { return player; }
    public TraderTemplate template() { return template; }
    public TraderInstance instance() { return instance; }
    public TradeOffer offer() { return offer; }
    public int quantity() { return quantity; }
    public double moneyPaid() { return moneyPaid; }
    public int pointsPaid() { return pointsPaid; }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
