package org.kennji.wanderingtrader.service;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.WaypointNode;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class TraderBrainController {
    private final TraderLifecycleService lifecycle;
    private final PluginSettings settings;
    private final TaskScheduler scheduler;
    private final ConcurrentHashMap<UUID, PatrolCursor> patrolCursors = new ConcurrentHashMap<>();

    private BukkitTask brainTask;

    public TraderBrainController(
            TraderLifecycleService lifecycle,
            PluginSettings settings,
            TaskScheduler scheduler
    ) {
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    public void start() {
        stop();
        long interval = settings.get().brainTickIntervalTicks();
        this.brainTask = scheduler.runTimer(this::tickBrains, interval, interval);
    }

    public void stop() {
        if (brainTask != null) {
            brainTask.cancel();
            brainTask = null;
        }
        patrolCursors.clear();
    }

    public void clearState(UUID entityId) {
        patrolCursors.remove(entityId);
    }

    public String pathfinderLabel() {
        return "Paper Pathfinder";
    }

    private void tickBrains() {
        if (!lifecycle.isReady()) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        long now = System.currentTimeMillis();

        for (TraderInstance instance : lifecycle.instances()) {
            Entity entity = Bukkit.getEntity(instance.entityId());
            if (!(entity instanceof Mob mob) || !mob.isValid()) {
                continue;
            }
            TraderTemplate template = lifecycle.template(instance.templateId()).orElse(null);
            if (template == null) {
                continue;
            }
            syncPositionIfMoved(instance, mob.getLocation());
            if (!template.aiEnabled()) {
                continue;
            }
            applyBehavior(instance, template, mob, cfg, now);
        }
    }

    private void applyBehavior(
            TraderInstance instance,
            TraderTemplate template,
            Mob mob,
            PluginSettings.Snapshot cfg,
            long nowMillis
    ) {
        BehaviorProfile profile = template.behaviorProfile();
        if (profile == BehaviorProfile.VANILLA_FREE) {
            return;
        }
        Player nearest = findNearestPlayer(mob.getLocation(), cfg.lookAtPlayerRadius());
        if (profile == BehaviorProfile.STATIONARY_LOOK) {
            mob.getPathfinder().stopPathfinding();
            Location current = mob.getLocation();
            double dx = current.getX() - instance.anchorX();
            double dz = current.getZ() - instance.anchorZ();
            if (dx * dx + dz * dz > 2.25) {
                mob.teleport(new Location(
                        mob.getWorld(),
                        instance.anchorX(),
                        instance.anchorY(),
                        instance.anchorZ(),
                        current.getYaw(),
                        current.getPitch()
                ));
            }
            if (nearest != null) {
                Location eye = nearest.getEyeLocation();
                mob.lookAt(eye.getX(), eye.getY(), eye.getZ());
            }
            return;
        }
        if (profile == BehaviorProfile.WAYPOINT_PATROL && !template.waypoints().isEmpty()) {
            stepWaypointPatrol(instance, template.waypoints(), mob, nearest, nowMillis);
            return;
        }
        stepAnchoredWander(instance, template, mob, nearest);
    }

    private void stepAnchoredWander(
            TraderInstance instance,
            TraderTemplate template,
            Mob mob,
            Player nearest
    ) {
        Location loc = mob.getLocation();
        double dx = loc.getX() - instance.anchorX();
        double dz = loc.getZ() - instance.anchorZ();
        int maxRadius = Math.max(2, template.wanderRadius());
        if (dx * dx + dz * dz > (double) maxRadius * maxRadius) {
            mob.getPathfinder().moveTo(
                    new Location(mob.getWorld(), instance.anchorX(), instance.anchorY(), instance.anchorZ()),
                    0.6
            );
            return;
        }
        if (nearest != null) {
            Location eye = nearest.getEyeLocation();
            mob.lookAt(eye.getX(), eye.getY(), eye.getZ());
            return;
        }
        if (ThreadLocalRandom.current().nextInt(6) == 0) {
            double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
            double dist = ThreadLocalRandom.current().nextDouble(2.0, maxRadius);
            double tx = instance.anchorX() + Math.cos(angle) * dist;
            double tz = instance.anchorZ() + Math.sin(angle) * dist;
            mob.getPathfinder().moveTo(
                    new Location(mob.getWorld(), tx, instance.anchorY(), tz),
                    0.5
            );
        }
    }

    private void stepWaypointPatrol(
            TraderInstance instance,
            List<WaypointNode> nodes,
            Mob mob,
            Player nearest,
            long nowMillis
    ) {
        PatrolCursor cursor = patrolCursors.computeIfAbsent(instance.entityId(), k -> new PatrolCursor(0, 0L));
        int idx = Math.floorMod(cursor.index(), nodes.size());
        if (cursor.pauseUntil() > nowMillis) {
            if (nearest != null) {
                Location eye = nearest.getEyeLocation();
                mob.lookAt(eye.getX(), eye.getY(), eye.getZ());
            }
            return;
        }
        WaypointNode target = nodes.get(idx);
        if (!target.worldName().equalsIgnoreCase(mob.getWorld().getName())) {
            patrolCursors.put(instance.entityId(), new PatrolCursor((idx + 1) % nodes.size(), 0L));
            return;
        }
        Location current = mob.getLocation();
        double dx = target.x() - current.getX();
        double dy = target.y() - current.getY();
        double dz = target.z() - current.getZ();
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq <= 5.0) {
            long pauseMillis = target.pauseSeconds() * 1000L;
            patrolCursors.put(instance.entityId(), new PatrolCursor((idx + 1) % nodes.size(), nowMillis + pauseMillis));
            return;
        }
        if (distSq > 6400.0) {
            double dist = Math.sqrt(distSq);
            double step = 3.0 / dist;
            Location next = current.clone().add(dx * step, dy * step, dz * step);
            if (mob.getWorld().isChunkLoaded(next.getBlockX() >> 4, next.getBlockZ() >> 4)) {
                mob.teleport(next);
            }
        } else {
            mob.getPathfinder().moveTo(
                    new Location(mob.getWorld(), target.x(), target.y(), target.z()),
                    0.62
            );
        }
    }

    private void syncPositionIfMoved(TraderInstance instance, Location loc) {
        if (loc.getWorld() == null) {
            return;
        }
        double dx = loc.getX() - instance.x();
        double dy = loc.getY() - instance.y();
        double dz = loc.getZ() - instance.z();
        if (dx * dx + dy * dy + dz * dz >= 4.0) {
            lifecycle.updateRuntimeInstance(instance.withPosition(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ()));
        }
    }

    private static Player findNearestPlayer(Location loc, int radius) {
        double bestSq = (double) radius * radius;
        Player best = null;
        for (Player p : loc.getWorld().getPlayers()) {
            double d = p.getLocation().distanceSquared(loc);
            if (d <= bestSq) {
                bestSq = d;
                best = p;
            }
        }
        return best;
    }

    private record PatrolCursor(int index, long pauseUntil) {}
}
