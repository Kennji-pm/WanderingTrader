package org.kennji.wanderingtrader.service;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.SpawnRules;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class SpawnLocationFinder {
    private SpawnLocationFinder() {}

    public static boolean matchesWorldAndEnvironment(
            World world,
            SpawnRules rules,
            int onlineCount
    ) {
        if (world == null || world.getEnvironment() == World.Environment.THE_END && rules.worldWhitelist().isEmpty()) {
            return world != null && (rules.worldWhitelist().contains(world.getName()) || world.getEnvironment() == World.Environment.NORMAL);
        }
        List<String> allowed = rules.worldWhitelist();
        if (!allowed.isEmpty() && allowed.stream().noneMatch(w -> w.equalsIgnoreCase(world.getName()))) {
            return false;
        }
        if (onlineCount < rules.minOnlinePlayers()) {
            return false;
        }
        if (!rules.timeWindow().matchesWorldTime(world.getTime())) {
            return false;
        }
        return rules.weatherCondition().matches(world.hasStorm(), world.isThundering());
    }

    public static double biomeMultiplier(
            Biome biome,
            SpawnRules rules,
            PluginSettings.Snapshot cfg
    ) {
        String key = biome.getKey().getKey().toUpperCase(Locale.ROOT);
        Map<String, Double> overrides = rules.biomeWeights();
        if (overrides.containsKey(key)) {
            return overrides.get(key);
        }
        return cfg.biomeWeights().getOrDefault(key, 1.0);
    }

    public static Location findSafeManualLocation(
            Location origin,
            int searchRadius,
            PluginSettings.Snapshot cfg
    ) {
        if (origin == null || origin.getWorld() == null) {
            return null;
        }
        if (!cfg.requireSafeLocation()) {
            return origin.clone();
        }
        if (isSafeStandingLocation(origin, cfg.allowedBlocks(), cfg.forbiddenBlocks())) {
            return origin.clone();
        }
        World world = origin.getWorld();
        int ox = origin.getBlockX();
        int oy = origin.getBlockY();
        int oz = origin.getBlockZ();
        for (int r = 1; r <= searchRadius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    Location vertical = searchVerticalColumn(world, ox + dx, oy, oz + dz, -4, 6, cfg);
                    if (vertical != null) {
                        return vertical;
                    }
                }
            }
        }
        return null;
    }

    public static Location findRandomSpawnLocation(
            TraderTemplate template,
            String preferredWorld,
            Collection<TraderInstance> liveInstances,
            PluginSettings.Snapshot cfg
    ) {
        List<Player> candidates = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            World world = player.getWorld();
            if (preferredWorld != null && !preferredWorld.isBlank() && !world.getName().equalsIgnoreCase(preferredWorld)) {
                continue;
            }
            if (matchesWorldAndEnvironment(world, template.spawnRules(), Bukkit.getOnlinePlayers().size())) {
                candidates.add(player);
            }
        }
        if (candidates.isEmpty()) {
            return fallbackWorldCenter(template, preferredWorld, liveInstances, cfg);
        }
        Player anchor = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        World world = anchor.getWorld();
        Location base = anchor.getLocation();
        return sampleAroundOrigin(world, base.getBlockX(), base.getBlockZ(), template, liveInstances, cfg);
    }

    private static Location fallbackWorldCenter(
            TraderTemplate template,
            String preferredWorld,
            Collection<TraderInstance> liveInstances,
            PluginSettings.Snapshot cfg
    ) {
        if (cfg.requireOnlinePlayer()) {
            return null;
        }
        List<World> worlds = Bukkit.getWorlds();
        for (World world : worlds) {
            if (preferredWorld != null && !preferredWorld.isBlank() && !world.getName().equalsIgnoreCase(preferredWorld)) {
                continue;
            }
            if (!matchesWorldAndEnvironment(world, template.spawnRules(), Bukkit.getOnlinePlayers().size())) {
                continue;
            }
            Location spawn = world.getSpawnLocation();
            Location found = sampleAroundOrigin(world, spawn.getBlockX(), spawn.getBlockZ(), template, liveInstances, cfg);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Location sampleAroundOrigin(
            World world,
            int originX,
            int originZ,
            TraderTemplate template,
            Collection<TraderInstance> liveInstances,
            PluginSettings.Snapshot cfg
    ) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        SpawnRules rules = template.spawnRules();
        for (int attempt = 0; attempt < cfg.randomSearchAttempts(); attempt++) {
            double angle = rng.nextDouble(0.0, Math.PI * 2.0);
            int dist = rng.nextInt(cfg.randomMinRadius(), cfg.randomRadius() + 1);
            int x = originX + (int) Math.round(Math.cos(angle) * dist);
            int z = originZ + (int) Math.round(Math.sin(angle) * dist);
            int chunkX = x >> 4;
            int chunkZ = z >> 4;
            if (cfg.useLoadedChunksOnly() && !world.isChunkLoaded(chunkX, chunkZ)) {
                continue;
            }
            int topY = world.getHighestBlockYAt(x, z);
            if (topY < rules.minY() || topY + 1 > rules.maxY()) {
                continue;
            }
            Location candidate = new Location(world, x + 0.5, topY + 1.0, z + 0.5);
            if (!passesSafetyAndSpacing(candidate, liveInstances, cfg)) {
                continue;
            }
            double biomeWeight = biomeMultiplier(world.getBiome(x, topY + 1, z), rules, cfg);
            if (biomeWeight <= 0.0) {
                continue;
            }
            if (biomeWeight < 1.0 && rng.nextDouble() > biomeWeight) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    private static Location searchVerticalColumn(
            World world,
            int x,
            int centerY,
            int z,
            int minDy,
            int maxDy,
            PluginSettings.Snapshot cfg
    ) {
        for (int dy = minDy; dy <= maxDy; dy++) {
            int y = centerY + dy;
            if (y <= world.getMinHeight() || y >= world.getMaxHeight() - 2) {
                continue;
            }
            Location candidate = new Location(world, x + 0.5, y, z + 0.5);
            if (isSafeStandingLocation(candidate, cfg.allowedBlocks(), cfg.forbiddenBlocks())) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean passesSafetyAndSpacing(
            Location candidate,
            Collection<TraderInstance> liveInstances,
            PluginSettings.Snapshot cfg
    ) {
        if (cfg.requireSafeLocation() && !isSafeStandingLocation(candidate, cfg.allowedBlocks(), cfg.forbiddenBlocks())) {
            return false;
        }
        World world = candidate.getWorld();
        double playerAvoidSq = (double) cfg.avoidPlayerRadius() * cfg.avoidPlayerRadius();
        if (playerAvoidSq > 0.0) {
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(candidate) < playerAvoidSq) {
                    return false;
                }
            }
        }
        double traderAvoidSq = (double) cfg.avoidOtherTraderRadius() * cfg.avoidOtherTraderRadius();
        if (traderAvoidSq > 0.0) {
            String worldName = world.getName();
            for (TraderInstance inst : liveInstances) {
                if (!worldName.equals(inst.worldName())) {
                    continue;
                }
                double dx = inst.x() - candidate.getX();
                double dy = inst.y() - candidate.getY();
                double dz = inst.z() - candidate.getZ();
                if (dx * dx + dy * dy + dz * dz < traderAvoidSq) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean isSafeStandingLocation(
            Location loc,
            Set<Material> allowedBlocks,
            Set<Material> forbiddenBlocks
    ) {
        World world = loc.getWorld();
        if (world == null) {
            return false;
        }
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();
        if (y <= world.getMinHeight() || y >= world.getMaxHeight() - 2) {
            return false;
        }
        Block ground = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        return isValidGroundMaterial(ground.getType(), ground.isSolid(), allowedBlocks, forbiddenBlocks)
                && !feet.getType().isSolid() && !feet.isLiquid()
                && !head.getType().isSolid() && !head.isLiquid();
    }

    public static boolean isValidGroundMaterial(
            Material groundType,
            boolean solid,
            Set<Material> allowedBlocks,
            Set<Material> forbiddenBlocks
    ) {
        if (!solid || groundType.isAir()) {
            return false;
        }
        if (forbiddenBlocks != null && forbiddenBlocks.contains(groundType)) {
            return false;
        }
        if (allowedBlocks != null && !allowedBlocks.isEmpty()) {
            return allowedBlocks.contains(groundType);
        }
        return true;
    }
}
