package org.kennji.wanderingtrader.integration;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.SpawnWaveEngine;
import org.kennji.wanderingtrader.service.StockUsageService;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderRadarService;

import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class PlaceholderRegistrar extends PlaceholderExpansion {
    private final JavaPlugin plugin;
    private final MessageService messages;
    private final TraderLifecycleService lifecycle;
    private final StockUsageService usage;
    private final SpawnWaveEngine spawns;
    private final TraderRadarService radar;

    public PlaceholderRegistrar(
            JavaPlugin plugin,
            MessageService messages,
            TraderLifecycleService lifecycle,
            StockUsageService usage,
            SpawnWaveEngine spawns,
            TraderRadarService radar
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.usage = Objects.requireNonNull(usage, "usage");
        this.spawns = Objects.requireNonNull(spawns, "spawns");
        this.radar = Objects.requireNonNull(radar, "radar");
    }

    @Override
    public @NotNull String getIdentifier() {
        return "wanderingtrader";
    }

    @Override
    public @NotNull String getAuthor() {
        return "_kennji";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer offlinePlayer, @NotNull String params) {
        Player online = offlinePlayer != null ? offlinePlayer.getPlayer() : null;
        if ("active_count".equalsIgnoreCase(params)) {
            return Integer.toString(lifecycle.instances().size());
        }
        if ("active_world".equalsIgnoreCase(params)) {
            if (online == null) {
                return "0";
            }
            return Integer.toString(lifecycle.instanceCountInWorld(online.getWorld().getName()));
        }
        if (params.regionMatches(true, 0, "active_world_", 0, "active_world_".length())) {
            String world = params.substring("active_world_".length());
            return Integer.toString(lifecycle.instanceCountInWorld(world));
        }
        if ("nearest_name".equalsIgnoreCase(params)) {
            return nearestTo(online)
                    .map(i -> templateName(i.templateId()))
                    .orElse(messages.getRaw("placeholder.none", "None"));
        }
        if ("nearest_distance".equalsIgnoreCase(params)) {
            if (online == null) {
                return "-1";
            }
            return nearestTo(online)
                    .map(i -> Integer.toString((int) Math.round(distanceTo(online.getLocation(), i))))
                    .orElse("-1");
        }
        if ("nearest_coords".equalsIgnoreCase(params)) {
            if (online == null) {
                return "";
            }
            return nearestTo(online)
                    .map(i -> (int) Math.floor(i.x()) + ", " + (int) Math.floor(i.y()) + ", " + (int) Math.floor(i.z()))
                    .orElse("");
        }
        if ("next_wave".equalsIgnoreCase(params)) {
            return spawns.nextScheduledCountdown();
        }
        if ("radar_target".equalsIgnoreCase(params)) {
            if (online == null) {
                return messages.getRaw("placeholder.none", "None");
            }
            return radar.targetInstance(online.getUniqueId())
                    .map(i -> templateName(i.templateId()))
                    .orElse(messages.getRaw("placeholder.none", "None"));
        }
        if (params.regionMatches(true, 0, "template_stock_", 0, "template_stock_".length())) {
            String slug = params.substring("template_stock_".length());
            TraderTemplate t = lifecycle.resolveTemplate(slug);
            if (t == null) {
                return "0";
            }
            if (t.globalMaxTrades() <= 0) {
                return messages.getRaw("placeholder.infinite", "∞");
            }
            return Integer.toString(Math.max(0, t.globalMaxTrades() - usage.globalUses(t.id())));
        }
        if ("player_trades".equalsIgnoreCase(params) || "player_total_trades".equalsIgnoreCase(params)) {
            if (offlinePlayer == null) {
                return "0";
            }
            return Integer.toString(usage.totalPlayerTrades(offlinePlayer.getUniqueId()));
        }
        if (params.regionMatches(true, 0, "player_trades_", 0, "player_trades_".length())) {
            if (offlinePlayer == null) {
                return "0";
            }
            String slug = params.substring("player_trades_".length());
            TraderTemplate t = lifecycle.resolveTemplate(slug);
            if (t == null) {
                return "0";
            }
            return Integer.toString(usage.playerUses(t.id(), offlinePlayer.getUniqueId()));
        }
        return null;
    }

    private Optional<TraderInstance> nearestTo(Player player) {
        if (player == null) {
            return Optional.empty();
        }
        Location loc = player.getLocation();
        String world = loc.getWorld() != null ? loc.getWorld().getName() : "";
        return lifecycle.instances().stream()
                .filter(i -> i.worldName().equals(world))
                .min(Comparator.comparingDouble(i -> distanceTo(loc, i)));
    }

    private static double distanceTo(Location loc, TraderInstance i) {
        double dx = loc.getX() - i.x();
        double dy = loc.getY() - i.y();
        double dz = loc.getZ() - i.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private String templateName(UUID templateId) {
        TraderTemplate t = lifecycle.template(templateId).orElse(null);
        return t == null
                ? messages.getRaw("placeholder.unknown", "Unknown")
                : t.displayName().replaceAll("<[^>]*>", "").trim();
    }
}
