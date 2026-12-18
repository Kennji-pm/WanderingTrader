package org.kennji.wanderingtrader.listener;

import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.kennji.wanderingtrader.api.TraderDespawnEvent;
import org.kennji.wanderingtrader.service.TraderBrainController;
import org.kennji.wanderingtrader.service.TraderEntitySpawner;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderRadarService;
import org.kennji.wanderingtrader.service.TraderVisualService;

import java.util.Objects;
import java.util.UUID;

public final class WorldReconcileListener implements Listener {
    private final TraderLifecycleService lifecycle;
    private final TraderEntitySpawner spawner;
    private final TraderVisualService visualService;
    private final TraderBrainController brainController;
    private final TraderRadarService radarService;

    public WorldReconcileListener(
            TraderLifecycleService lifecycle,
            TraderEntitySpawner spawner,
            TraderVisualService visualService,
            TraderBrainController brainController,
            TraderRadarService radarService
    ) {
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.brainController = Objects.requireNonNull(brainController, "brainController");
        this.radarService = Objects.requireNonNull(radarService, "radarService");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!lifecycle.isReady()) {
            return;
        }
        for (Entity entity : event.getEntities()) {
            lifecycle.reconcileLoadedEntity(entity);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesUnload(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (spawner.isManagedTrader(entity)) {
                UUID id = entity.getUniqueId();
                visualService.detachVisuals(id);
                spawner.removeEscortLlamas(id);
                brainController.clearState(id);
            } else if (spawner.isManagedLlama(entity)) {
                entity.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        Entity entity = event.getEntity();
        if (lifecycle.isManagedTraderEntity(entity)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            UUID id = entity.getUniqueId();
            brainController.clearState(id);
            radarService.onTraderDespawn(id);
            lifecycle.despawnTraderWithReason(id, TraderDespawnEvent.Reason.ENTITY_REMOVED);
        }
    }
}
