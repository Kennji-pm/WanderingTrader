package org.kennji.wanderingtrader.service;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.kennji.wanderingtrader.api.TraderDespawnEvent;
import org.kennji.wanderingtrader.api.TraderWaveStartEvent;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.config.ScheduleConfigLoader;
import org.kennji.wanderingtrader.database.ScheduleRepository;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderSchedule;
import org.kennji.wanderingtrader.model.TraderSchedule.ScheduleType;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.util.TaskScheduler;
import org.kennji.wanderingtrader.util.TimeFormat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public final class SpawnWaveEngine {
    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final ScheduleRepository scheduleRepository;
    private final TraderVisualService visualService;
    private final Logger logger;

    private final ConcurrentHashMap<String, TraderSchedule> schedulesById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> lastRandomAttemptByTemplate = new ConcurrentHashMap<>();

    private BukkitTask spawnTask;
    private BukkitTask sweepTask;
    private BukkitTask visualTickTask;

    public SpawnWaveEngine(
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            ScheduleRepository scheduleRepository,
            TraderVisualService visualService,
            Logger logger
    ) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.scheduleRepository = Objects.requireNonNull(scheduleRepository, "scheduleRepository");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public CompletableFuture<Void> loadSchedules(ConfigurationSection schedulesConfig) {
        List<TraderSchedule> yamlDefs = ScheduleConfigLoader.load(schedulesConfig);
        return scheduleRepository.loadSchedules().thenCompose(dbDefs -> {
            ConcurrentHashMap<String, TraderSchedule> merged = new ConcurrentHashMap<>();
            for (TraderSchedule db : dbDefs) {
                TraderSchedule resolved = resolveTemplateLink(db);
                merged.put(resolved.scheduleId(), resolved);
            }
            List<CompletableFuture<Void>> inserts = new ArrayList<>();
            for (TraderSchedule yaml : yamlDefs) {
                if (!merged.containsKey(yaml.scheduleId())) {
                    TraderSchedule resolved = resolveTemplateLink(yaml);
                    merged.put(resolved.scheduleId(), resolved);
                    inserts.add(scheduleRepository.upsert(resolved));
                }
            }
            schedulesById.clear();
            schedulesById.putAll(merged);
            return CompletableFuture.allOf(inserts.toArray(CompletableFuture[]::new));
        });
    }

    public void startTasks() {
        stopTasks();
        PluginSettings.Snapshot cfg = settings.get();
        long spawnPeriodTicks = cfg.randomSchedulerPeriodSeconds() * 20L;
        long sweepPeriodTicks = cfg.lifetimeSweepPeriodSeconds() * 20L;
        this.spawnTask = scheduler.runTimer(this::tickSpawnAndWaves, spawnPeriodTicks, spawnPeriodTicks);
        this.sweepTask = scheduler.runTimer(this::tickLifecycleAndRestock, sweepPeriodTicks, sweepPeriodTicks);
        this.visualTickTask = scheduler.runTimer(this::tickHologramsAndAuras, 20L, 20L);
    }

    public void stopTasks() {
        cancelTask(spawnTask);
        cancelTask(sweepTask);
        cancelTask(visualTickTask);
        spawnTask = null;
        sweepTask = null;
        visualTickTask = null;
    }

    public List<TraderSchedule> schedules() {
        return schedulesById.values().stream()
                .sorted(Comparator.comparing(TraderSchedule::scheduleId))
                .toList();
    }

    public Optional<TraderSchedule> schedule(String scheduleId) {
        return scheduleId == null ? Optional.empty() : Optional.ofNullable(schedulesById.get(scheduleId));
    }

    public CompletableFuture<Optional<TraderSchedule>> toggleSchedule(String scheduleId) {
        TraderSchedule existing = schedulesById.get(scheduleId);
        if (existing == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        TraderSchedule updated = existing.withEnabled(!existing.enabled());
        schedulesById.put(scheduleId, updated);
        return scheduleRepository.upsert(updated).thenApply(v -> Optional.of(updated));
    }

    public int triggerWaveNow(String scheduleOrTemplate) {
        if (!lifecycle.isReady() || scheduleOrTemplate == null || scheduleOrTemplate.isBlank()) {
            return 0;
        }
        TraderSchedule sched = schedulesById.get(scheduleOrTemplate.trim());
        if (sched != null) {
            return runScheduleWave(sched);
        }
        TraderTemplate template = lifecycle.resolveTemplate(scheduleOrTemplate);
        if (template == null) {
            return 0;
        }
        Location loc = SpawnLocationFinder.findRandomSpawnLocation(template, null, lifecycle.instances(), settings.get());
        if (loc == null) {
            return 0;
        }
        lifecycle.spawnInternal(template, loc, TraderInstance.SpawnSource.WAVE, true);
        Bukkit.getPluginManager().callEvent(new TraderWaveStartEvent("manual", template.slug(), 1));
        return 1;
    }

    public String nextScheduledCountdown() {
        long now = System.currentTimeMillis();
        long bestRemainingMillis = Long.MAX_VALUE;
        for (TraderSchedule sched : schedulesById.values()) {
            if (!sched.enabled()) {
                continue;
            }
            long nextMillis = computeNextRunMillis(sched, now);
            if (nextMillis > 0L) {
                bestRemainingMillis = Math.min(bestRemainingMillis, Math.max(0L, nextMillis - now));
            }
        }
        if (bestRemainingMillis == Long.MAX_VALUE) {
            return messages.getRaw("placeholder.none", "None");
        }
        return TimeFormat.durationSeconds(bestRemainingMillis / 1000L);
    }

    public boolean isScheduleDue(TraderSchedule sched, long nowMillis) {
        if (!sched.enabled()) {
            return false;
        }
        if (sched.scheduleType() == ScheduleType.DAILY_TIME) {
            LocalTime target = TimeFormat.parseDailyTime(sched.expression());
            if (target == null) {
                return false;
            }
            ZoneId zone = ZoneId.systemDefault();
            LocalTime nowTime = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalTime();
            LocalDate today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate();
            LocalDate lastRunDate = sched.lastRunAt() <= 0L
                    ? null
                    : Instant.ofEpochMilli(sched.lastRunAt()).atZone(zone).toLocalDate();
            if (today.equals(lastRunDate)) {
                return false;
            }
            return nowTime.getHour() == target.getHour() && nowTime.getMinute() == target.getMinute();
        }
        Duration interval = TimeFormat.parseDuration(sched.expression(), Duration.ofMinutes(30));
        return sched.lastRunAt() <= 0L || (nowMillis - sched.lastRunAt()) >= interval.toMillis();
    }

    private void tickSpawnAndWaves() {
        if (!lifecycle.isReady()) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        long now = System.currentTimeMillis();
        if (cfg.randomSpawnEnabled()) {
            evaluateRandomTemplateSpawns(cfg, now);
        }
        for (TraderSchedule sched : schedulesById.values()) {
            if (!isScheduleDue(sched, now)) {
                continue;
            }
            runScheduleWave(sched);
        }
    }

    private void evaluateRandomTemplateSpawns(PluginSettings.Snapshot cfg, long now) {
        if (cfg.requireOnlinePlayer() && Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }
        for (TraderTemplate template : lifecycle.templates()) {
            if (!template.randomSpawnEnabled()) {
                continue;
            }
            int intervalSec = template.randomIntervalSeconds() > 0
                    ? template.randomIntervalSeconds()
                    : cfg.defaultRandomIntervalSeconds();
            long lastAttempt = lastRandomAttemptByTemplate.getOrDefault(template.id(), 0L);
            if (now - lastAttempt < intervalSec * 1000L) {
                continue;
            }
            lastRandomAttemptByTemplate.put(template.id(), now);
            double chance = template.randomChance() >= 0.0 ? template.randomChance() : cfg.defaultRandomChance();
            if (ThreadLocalRandom.current().nextDouble() > chance) {
                continue;
            }
            Location loc = SpawnLocationFinder.findRandomSpawnLocation(template, null, lifecycle.instances(), cfg);
            if (loc != null) {
                lifecycle.spawnInternal(template, loc, TraderInstance.SpawnSource.RANDOM, true);
            }
        }
    }

    private int runScheduleWave(TraderSchedule sched) {
        TraderSchedule resolved = resolveTemplateLink(sched);
        TraderTemplate template = resolved.templateId() != null
                ? lifecycle.template(resolved.templateId()).orElse(null)
                : lifecycle.templateBySlug(resolved.templateSlug()).orElse(null);
        if (template == null) {
            return 0;
        }
        int onlineCount = Bukkit.getOnlinePlayers().size();
        if (onlineCount < resolved.minOnlinePlayers()) {
            return 0;
        }
        int active = lifecycle.instanceCountForTemplate(template.id());
        if (active >= resolved.maxActiveFromSchedule()) {
            return 0;
        }
        Location loc = SpawnLocationFinder.findRandomSpawnLocation(
                template, resolved.worldName(), lifecycle.instances(), settings.get()
        );
        if (loc == null) {
            return 0;
        }
        lifecycle.spawnInternal(template, loc, TraderInstance.SpawnSource.SCHEDULE, true);
        TraderSchedule stamped = resolved.withLastRunAt(System.currentTimeMillis());
        schedulesById.put(stamped.scheduleId(), stamped);
        scheduleRepository.upsert(stamped).exceptionally(err -> {
            logger.warning("Failed saving schedule timestamp for " + stamped.scheduleId() + ": " + err.getMessage());
            return null;
        });
        Bukkit.getPluginManager().callEvent(new TraderWaveStartEvent(stamped.scheduleId(), template.slug(), 1));
        return 1;
    }

    private void tickLifecycleAndRestock() {
        if (!lifecycle.isReady()) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        long now = System.currentTimeMillis();
        for (TraderInstance instance : lifecycle.instances()) {
            TraderTemplate template = lifecycle.template(instance.templateId()).orElse(null);
            if (template == null) {
                continue;
            }
            if (instance.despawnAt() > 0L && now >= instance.despawnAt()) {
                notifyNearbyMessage(instance, template, "spawn.despawn", cfg.lifetimeWarningRadius(), Map.of());
                lifecycle.despawnTraderWithReason(instance.entityId(), TraderDespawnEvent.Reason.EXPIRED);
                continue;
            }
            if (instance.despawnAt() > 0L && !instance.warningSent() && cfg.lifetimeWarningMinutes() > 0) {
                long remainingMillis = instance.despawnAt() - now;
                if (remainingMillis <= cfg.lifetimeWarningMinutes() * 60_000L) {
                    int mins = Math.max(1, (int) Math.ceil(remainingMillis / 60_000.0));
                    notifyNearbyMessage(instance, template, "spawn.warning", cfg.lifetimeWarningRadius(),
                            Map.of("minutes", Integer.toString(mins)));
                    TraderInstance updated = instance.withWarningSent(true);
                    lifecycle.persistInstanceState(updated);
                }
            }
            if (instance.nextRestockAt() > 0L && now >= instance.nextRestockAt()) {
                lifecycle.restockInstance(instance.entityId()).thenAccept(ok -> {
                    if (Boolean.TRUE.equals(ok)) {
                        scheduler.runSync(() -> notifyNearbyMessage(
                                instance, template, "spawn.restocked", cfg.lifetimeWarningRadius(), Map.of()
                        ));
                    }
                });
            }
        }
    }

    private void tickHologramsAndAuras() {
        if (!lifecycle.isReady()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (TraderInstance instance : lifecycle.instances()) {
            Entity entity = Bukkit.getEntity(instance.entityId());
            if (entity == null || !entity.isValid()) {
                continue;
            }
            TraderTemplate template = lifecycle.template(instance.templateId()).orElse(null);
            if (template != null) {
                visualService.syncTick(instance, template, entity, now);
            }
        }
    }

    private void notifyNearbyMessage(
            TraderInstance instance,
            TraderTemplate template,
            String key,
            int radius,
            Map<String, String> texts
    ) {
        World world = Bukkit.getWorld(instance.worldName());
        if (world == null) {
            return;
        }
        Location center = new Location(world, instance.x(), instance.y(), instance.z());
        double maxDistSq = (double) radius * radius;
        Component msg = messages.getMessage(key, texts, Map.of("name", messages.parse(template.displayName())));
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(center) <= maxDistSq) {
                player.sendMessage(msg);
            }
        }
    }

    private TraderSchedule resolveTemplateLink(TraderSchedule sched) {
        TraderTemplate t = sched.templateId() != null
                ? lifecycle.template(sched.templateId()).orElse(null)
                : lifecycle.templateBySlug(sched.templateSlug()).orElse(null);
        return t == null ? sched : sched.withTemplateId(t.id());
    }

    private static long computeNextRunMillis(TraderSchedule sched, long nowMillis) {
        if (sched.scheduleType() == ScheduleType.DAILY_TIME) {
            LocalTime target = TimeFormat.parseDailyTime(sched.expression());
            if (target == null) {
                return -1L;
            }
            ZoneId zone = ZoneId.systemDefault();
            Instant candidate = LocalDate.now(zone).atTime(target).atZone(zone).toInstant();
            if (candidate.toEpochMilli() <= nowMillis) {
                candidate = LocalDate.now(zone).plusDays(1).atTime(target).atZone(zone).toInstant();
            }
            return candidate.toEpochMilli();
        }
        Duration interval = TimeFormat.parseDuration(sched.expression(), Duration.ofMinutes(30));
        long base = sched.lastRunAt() > 0L ? sched.lastRunAt() : nowMillis;
        return base + interval.toMillis();
    }

    private static void cancelTask(BukkitTask task) {
        if (task != null) {
            task.cancel();
        }
    }
}
