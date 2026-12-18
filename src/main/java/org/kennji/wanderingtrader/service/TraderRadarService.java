package org.kennji.wanderingtrader.service;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.util.TaskScheduler;
import org.kennji.wanderingtrader.util.TimeFormat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TraderRadarService {
    private static final String[] COMPASS_ARROWS = {"⬆", "⬈", "➡", "⬊", "⬇", "⬋", "⬅", "⬉"};
    private static final double ARRIVAL_DISTANCE_BLOCKS = 6.0;
    private static final double PARTICLE_TRAIL_MAX_DISTANCE = 50.0;

    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;

    private final ConcurrentHashMap<UUID, UUID> trackingTargets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, RadarBoard> boardRegs = new ConcurrentHashMap<>();

    private BukkitTask radarTask;
    private long tickCounter;

    public TraderRadarService(
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle
    ) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
    }

    public void start() {
        stop();
        this.radarTask = scheduler.runTimer(this::tickRadars, 10L, 10L);
    }

    public void stop() {
        if (radarTask != null) {
            radarTask.cancel();
            radarTask = null;
        }
        for (UUID playerUuid : new ArrayList<>(trackingTargets.keySet())) {
            Player player = Bukkit.getPlayer(playerUuid);
            if (player != null) {
                clearPlayer(player, false);
            } else {
                unregisterBoard(playerUuid);
            }
        }
        trackingTargets.clear();
    }

    public void toggleRadar(Player player, TraderInstance explicitTarget) {
        PluginSettings.Snapshot cfg = settings.get();
        if (!cfg.radarEnabled()) {
            messages.send(player, "radar.disabled-global");
            return;
        }
        if (explicitTarget != null) {
            enableTarget(player, explicitTarget);
            return;
        }
        if (trackingTargets.containsKey(player.getUniqueId())) {
            clearPlayer(player, true);
            return;
        }
        Optional<TraderInstance> nearest = findNearestInWorld(player);
        if (nearest.isEmpty()) {
            messages.send(player, "radar.no-active-traders");
            return;
        }
        enableTarget(player, nearest.get());
    }

    public void enableTarget(Player player, TraderInstance target) {
        PluginSettings.Snapshot cfg = settings.get();
        if (!cfg.radarEnabled()) {
            messages.send(player, "radar.disabled-global");
            return;
        }
        clearGlow(trackingTargets.get(player.getUniqueId()));
        trackingTargets.put(player.getUniqueId(), target.entityId());
        setGlow(target.entityId(), true);
        if (cfg.enableScoreboardHud()) {
            registerBoard(player);
        }
        Component name = resolveTraderName(target.templateId());
        messages.send(player, "radar.locked-on", Map.of(
                "x", Integer.toString((int) Math.floor(target.x())),
                "y", Integer.toString((int) Math.floor(target.y())),
                "z", Integer.toString((int) Math.floor(target.z()))
        ), Map.of("name", name));
    }

    public void clearPlayer(Player player, boolean notify) {
        UUID previous = trackingTargets.remove(player.getUniqueId());
        if (previous != null) {
            clearGlow(previous);
            unregisterBoard(player.getUniqueId());
            if (notify) {
                messages.send(player, "radar.cleared");
            }
        }
    }

    public void onTraderDespawn(UUID entityId) {
        for (Map.Entry<UUID, UUID> entry : new ArrayList<>(trackingTargets.entrySet())) {
            if (!entityId.equals(entry.getValue())) {
                continue;
            }
            trackingTargets.remove(entry.getKey());
            unregisterBoard(entry.getKey());
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) {
                messages.send(player, "radar.target-gone");
            }
        }
    }

    public Optional<TraderInstance> targetInstance(UUID playerUuid) {
        UUID entityId = trackingTargets.get(playerUuid);
        return entityId == null ? Optional.empty() : lifecycle.instance(entityId);
    }

    public int activeRadarCount() {
        return trackingTargets.size();
    }

    private void tickRadars() {
        if (!settings.get().radarEnabled()) {
            return;
        }
        tickCounter += 10L;
        long now = System.currentTimeMillis();
        int trailInterval = Math.max(10, settings.get().radarParticleTrailIntervalTicks());
        boolean spawnTrail = (tickCounter % trailInterval) == 0L;

        for (Map.Entry<UUID, UUID> entry : new ArrayList<>(trackingTargets.entrySet())) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                trackingTargets.remove(entry.getKey());
                unregisterBoard(entry.getKey());
                continue;
            }
            TraderInstance target = lifecycle.instance(entry.getValue()).orElse(null);
            if (target == null) {
                trackingTargets.remove(entry.getKey());
                unregisterBoard(entry.getKey());
                messages.send(player, "radar.target-gone");
                continue;
            }
            renderRadarForPlayer(player, target, spawnTrail, now);
        }
    }

    private void renderRadarForPlayer(Player player, TraderInstance target, boolean spawnTrail, long now) {
        if (!target.worldName().equals(player.getWorld().getName())) {
            return;
        }
        Location playerLoc = player.getLocation();
        double dx = target.x() - playerLoc.getX();
        double dy = target.y() - playerLoc.getY();
        double dz = target.z() - playerLoc.getZ();
        double exactDistance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (exactDistance <= ARRIVAL_DISTANCE_BLOCKS) {
            clearPlayer(player, false);
            player.sendActionBar(Component.empty());
            messages.send(player, "radar.arrived", Map.of(), Map.of("name", resolveTraderName(target.templateId())));
            return;
        }
        int distance = (int) Math.round(exactDistance);
        String arrow = directionalArrow(playerLoc.getYaw(), dx, dz);
        String countdown = TimeFormat.countdown(target.despawnAt(), now);
        Component name = resolveTraderName(target.templateId());

        Component bar = messages.getMessage("radar.actionbar",
                Map.of("arrow", arrow, "distance", Integer.toString(distance), "countdown", countdown),
                Map.of("name", name));
        player.sendActionBar(bar);

        if (spawnTrail && exactDistance <= PARTICLE_TRAIL_MAX_DISTANCE) {
            renderPrivateBreadcrumbs(player, playerLoc.clone().add(0.0, 1.25, 0.0), target);
        }
        RadarBoard board = boardRegs.get(player.getUniqueId());
        if (board != null) {
            updateBoard(board, target, name, distance, countdown);
        }
    }

    private void renderPrivateBreadcrumbs(Player player, Location start, TraderInstance target) {
        Location end = new Location(player.getWorld(), target.x(), target.y() + 1.0, target.z());
        double len = start.distance(end);
        if (len < 1.0) {
            return;
        }
        double dirX = (end.getX() - start.getX()) / len;
        double dirY = (end.getY() - start.getY()) / len;
        double dirZ = (end.getZ() - start.getZ()) / len;
        double maxShow = Math.min(12.0, len);
        for (double step = 2.0; step <= maxShow; step += 1.5) {
            Location pt = start.clone().add(dirX * step, dirY * step, dirZ * step);
            player.spawnParticle(Particle.END_ROD, pt, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private void registerBoard(Player player) {
        unregisterBoard(player.getUniqueId());
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective objective = scoreboard.registerNewObjective(
                "wt_radar",
                Criteria.DUMMY,
                messages.getMessage("radar.board-title")
        );
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        player.setScoreboard(scoreboard);
        boardRegs.put(player.getUniqueId(), new RadarBoard(scoreboard, objective));
    }

    private void updateBoard(
            RadarBoard board,
            TraderInstance target,
            Component name,
            int dist,
            String countdown
    ) {
        List<Component> lines = List.of(
                Component.empty(),
                name,
                messages.getMessage("radar.board-location", Map.of(
                        "x", Integer.toString((int) Math.floor(target.x())),
                        "y", Integer.toString((int) Math.floor(target.y())),
                        "z", Integer.toString((int) Math.floor(target.z()))
                )),
                messages.getMessage("radar.board-distance", Map.of("distance", Integer.toString(dist))),
                messages.getMessage("radar.board-time", Map.of("countdown", countdown))
        );
        Objective obj = board.objective();
        obj.displayName(messages.getMessage("radar.board-title"));
        int scoreVal = lines.size();
        for (int i = 0; i < lines.size(); i++) {
            Score score = obj.getScore("wt_l" + i);
            score.setScore(scoreVal - i);
            score.customName(lines.get(i));
        }
    }

    private void unregisterBoard(UUID playerUuid) {
        RadarBoard removed = boardRegs.remove(playerUuid);
        if (removed != null) {
            Player player = Bukkit.getPlayer(playerUuid);
            if (player != null && player.isOnline()) {
                player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }
    }

    private void setGlow(UUID entityId, boolean glowing) {
        if (entityId == null) {
            return;
        }
        Entity entity = Bukkit.getEntity(entityId);
        if (entity != null && entity.isValid()) {
            entity.setGlowing(glowing);
        }
    }

    private void clearGlow(UUID entityId) {
        if (entityId == null) {
            return;
        }
        TraderInstance inst = lifecycle.instance(entityId).orElse(null);
        if (inst != null) {
            TraderTemplate template = lifecycle.template(inst.templateId()).orElse(null);
            if (template != null && template.visualProfile().glowing()) {
                return;
            }
        }
        setGlow(entityId, false);
    }

    private Optional<TraderInstance> findNearestInWorld(Player player) {
        String world = player.getWorld().getName();
        Location loc = player.getLocation();
        return lifecycle.instances().stream()
                .filter(i -> world.equals(i.worldName()))
                .min(Comparator.comparingDouble(i -> {
                    double dx = i.x() - loc.getX();
                    double dy = i.y() - loc.getY();
                    double dz = i.z() - loc.getZ();
                    return dx * dx + dy * dy + dz * dz;
                }));
    }

    private Component resolveTraderName(UUID templateId) {
        TraderTemplate t = lifecycle.template(templateId).orElse(null);
        return t == null ? messages.getMessage("common.unknown-trader") : messages.parse(t.displayName());
    }

    public static String directionalArrow(float yawDegrees, double dx, double dz) {
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = ((targetYaw - yawDegrees) % 360.0 + 360.0) % 360.0;
        int sector = (int) Math.round(rel / 45.0) & 7;
        return COMPASS_ARROWS[sector];
    }

    private record RadarBoard(Scoreboard scoreboard, Objective objective) {}
}
