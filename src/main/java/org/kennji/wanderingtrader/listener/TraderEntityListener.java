package org.kennji.wanderingtrader.listener;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.gui.TraderShopGui;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.OfferPoolSelector;
import org.kennji.wanderingtrader.service.TraderEntitySpawner;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.Permissions;

import java.util.Objects;

public final class TraderEntityListener implements Listener {
    private final MessageService messages;
    private final TraderLifecycleService lifecycle;
    private final TraderEntitySpawner spawner;
    private final OfferPoolSelector poolSelector;
    private final TraderShopGui shopGui;

    public TraderEntityListener(
            MessageService messages,
            TraderLifecycleService lifecycle,
            TraderEntitySpawner spawner,
            OfferPoolSelector poolSelector,
            TraderShopGui shopGui
    ) {
        this.messages = Objects.requireNonNull(messages, "messages");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.poolSelector = Objects.requireNonNull(poolSelector, "poolSelector");
        this.shopGui = Objects.requireNonNull(shopGui, "shopGui");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        if (!lifecycle.isManagedTraderEntity(clicked)) {
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            event.setCancelled(true);
            return;
        }
        Player player = event.getPlayer();
        if (!lifecycle.isReady()) {
            event.setCancelled(true);
            messages.send(player, "common.not-ready");
            return;
        }
        TraderInstance instance = lifecycle.instance(clicked.getUniqueId()).orElse(null);
        TraderTemplate template = instance == null ? null : lifecycle.template(instance.templateId()).orElse(null);
        if (instance == null || template == null) {
            event.setCancelled(true);
            return;
        }
        if (!player.hasPermission(Permissions.TRADE)) {
            event.setCancelled(true);
            messages.send(player, "trade.no-permission");
            return;
        }
        TradeMode mode = template.tradeMode();
        if (mode == TradeMode.VANILLA_MERCHANT || (mode == TradeMode.HYBRID && player.isSneaking())) {
            if (clicked instanceof WanderingTrader trader) {
                spawner.applyVanillaRecipes(trader, template, poolSelector.resolveActiveOffers(template, instance));
            }
            return;
        }
        event.setCancelled(true);
        shopGui.open(player, instance.entityId(), 1, TraderShopGui.FilterMode.ALL);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTarget(EntityTargetEvent event) {
        Entity target = event.getTarget();
        if (target != null && (lifecycle.isManagedTraderEntity(target) || spawner.isManagedLlama(target))) {
            event.setCancelled(true);
        }
    }
}
