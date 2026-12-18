package org.kennji.wanderingtrader.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.kennji.wanderingtrader.service.TraderRadarService;

import java.util.Objects;

public final class PlayerSessionListener implements Listener {
    private final TraderRadarService radar;

    public PlayerSessionListener(TraderRadarService radar) {
        this.radar = Objects.requireNonNull(radar, "radar");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        radar.clearPlayer(event.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        radar.targetInstance(event.getPlayer().getUniqueId()).ifPresent(target -> {
            if (!event.getPlayer().getWorld().getName().equals(target.worldName())) {
                radar.clearPlayer(event.getPlayer(), false);
            }
        });
    }
}
