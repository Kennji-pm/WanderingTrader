package org.kennji.wanderingtrader.listener;

import io.papermc.paper.event.player.PlayerTradeEvent;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.kennji.wanderingtrader.service.TradeTransactionService;
import org.kennji.wanderingtrader.service.TraderLifecycleService;

import java.util.Objects;

public final class VanillaMerchantListener implements Listener {
    private final TraderLifecycleService lifecycle;
    private final TradeTransactionService tradeService;

    public VanillaMerchantListener(
            TraderLifecycleService lifecycle,
            TradeTransactionService tradeService
    ) {
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.tradeService = Objects.requireNonNull(tradeService, "tradeService");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerTrade(PlayerTradeEvent event) {
        AbstractVillager villager = event.getVillager();
        if (!(villager instanceof WanderingTrader trader) || !lifecycle.isManagedTraderEntity(trader)) {
            return;
        }
        boolean allowed = tradeService.validateAndRecordVanillaTrade(event.getPlayer(), trader, event.getTrade());
        if (!allowed) {
            event.setCancelled(true);
        }
    }
}
