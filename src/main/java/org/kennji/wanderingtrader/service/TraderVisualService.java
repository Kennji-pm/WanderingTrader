package org.kennji.wanderingtrader.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.VisualProfile;
import org.kennji.wanderingtrader.util.TaskScheduler;
import org.kennji.wanderingtrader.util.TimeFormat;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.logging.Logger;

public final class TraderVisualService {
    private static final NamespacedKey HOLOGRAM_OWNER_KEY = new NamespacedKey("wanderingtrader", "hologram_owner");

    private final PluginSettings settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final Logger logger;

    private final ConcurrentHashMap<UUID, UUID> hologramEntityIds = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, EffectDefinition> effects = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, BukkitTask> activeSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, String> auraSessions = new ConcurrentHashMap<>();

    public TraderVisualService(
            PluginSettings settings,
            MessageService messages,
            TaskScheduler scheduler,
            Logger logger
    ) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public void reloadEffects(File effectsDirectory) {
        cancelAllSessions();
        auraSessions.clear();
        effects.clear();
        if (effectsDirectory == null || !effectsDirectory.isDirectory()) {
            return;
        }
        File[] files = effectsDirectory.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null) {
            return;
        }
        int loaded = 0;
        for (File file : files) {
            EffectDefinition def = parseEffect(YamlConfiguration.loadConfiguration(file));
            if (def != null) {
                effects.put(def.id().toLowerCase(Locale.ROOT), def);
                loaded++;
            }
        }
        logger.info("Loaded " + loaded + " particle effect definitions from effects/");
    }

    public void attachVisuals(
            TraderInstance instance,
            TraderTemplate template,
            WanderingTrader trader,
            boolean newlySpawned
    ) {
        if (trader == null || !trader.isValid()) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        VisualProfile visual = template.visualProfile();

        trader.setGlowing(visual.glowing());
        if (cfg.hologramEnabled() && !visual.hologramLines().isEmpty()) {
            syncHologram(instance, template, trader, System.currentTimeMillis());
        } else {
            removeHologram(instance.entityId());
        }

        if (cfg.nspeEnabled()) {
            if (newlySpawned && hasEffect(visual.arrivalEffect())) {
                playEffect(visual.arrivalEffect(), trader::getLocation, trader);
            }
            ensureAuraRunning(instance.entityId(), template, trader);
        }

        if (newlySpawned) {
            if (cfg.soundsEnabled()) {
                playSoundAt(trader.getLocation(), visual.spawnSound(), 1.1f, 1.0f);
            }
            if (template.rarity().ordinal() >= RarityTier.EPIC.ordinal()) {
                trader.setVelocity(new Vector(0.0, 0.18, 0.0));
            }
            if (template.rarity().ordinal() >= RarityTier.RARE.ordinal()) {
                notifyRareSpawnTitle(template, trader.getLocation());
            }
        }
    }

    public void syncTick(TraderInstance instance, TraderTemplate template, Entity entity, long nowMillis) {
        if (entity == null || !entity.isValid()) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        VisualProfile visual = template.visualProfile();

        if (cfg.hologramEnabled() && !visual.hologramLines().isEmpty()) {
            syncHologram(instance, template, entity, nowMillis);
        } else {
            removeHologram(instance.entityId());
        }

        if (cfg.nspeEnabled()) {
            ensureAuraRunning(instance.entityId(), template, entity);
        } else {
            stopAura(instance.entityId());
        }
    }

    public void playTradeFeedback(Player player, TraderTemplate template, Entity traderEntity) {
        PluginSettings.Snapshot cfg = settings.get();
        VisualProfile visual = template.visualProfile();
        if (cfg.nspeEnabled() && traderEntity != null && traderEntity.isValid() && hasEffect(visual.tradeEffect())) {
            playEffect(visual.tradeEffect(), traderEntity::getLocation, traderEntity);
        }
        if (cfg.soundsEnabled() && player != null && player.isOnline()) {
            playSoundForPlayer(player, visual.tradeSound(), 0.9f, 1.15f);
        }
    }

    public void playRestockFeedback(TraderTemplate template, Entity traderEntity) {
        PluginSettings.Snapshot cfg = settings.get();
        VisualProfile visual = template.visualProfile();
        if (cfg.nspeEnabled() && traderEntity != null && traderEntity.isValid() && hasEffect(visual.arrivalEffect())) {
            playEffect(visual.arrivalEffect(), traderEntity::getLocation, traderEntity);
        }
        if (cfg.soundsEnabled() && traderEntity != null) {
            playSoundAt(traderEntity.getLocation(), visual.spawnSound(), 0.9f, 1.25f);
        }
    }

    public void detachVisuals(UUID entityId) {
        removeHologram(entityId);
        stopAura(entityId);
    }

    public void playDespawnVisuals(UUID entityId, TraderTemplate template, Location location) {
        removeHologram(entityId);
        stopAura(entityId);
        if (location == null || location.getWorld() == null || template == null) {
            return;
        }
        PluginSettings.Snapshot cfg = settings.get();
        VisualProfile visual = template.visualProfile();
        if (cfg.nspeEnabled() && hasEffect(visual.departureEffect())) {
            playEffect(visual.departureEffect(), () -> location, null);
        }
        if (cfg.soundsEnabled()) {
            playSoundAt(location, visual.despawnSound(), 1.0f, 0.9f);
        }
    }

    public void cleanupAllEntities() {
        for (UUID holoId : hologramEntityIds.values()) {
            Entity existing = Bukkit.getEntity(holoId);
            if (existing != null) {
                existing.remove();
            }
        }
        hologramEntityIds.clear();
        for (World world : Bukkit.getWorlds()) {
            for (TextDisplay display : world.getEntitiesByClass(TextDisplay.class)) {
                if (display.getPersistentDataContainer().has(HOLOGRAM_OWNER_KEY, PersistentDataType.STRING)) {
                    display.remove();
                }
            }
        }
        auraSessions.clear();
        cancelAllSessions();
    }

    public boolean hasEffect(String effectId) {
        return effectId != null && !effectId.isBlank() && effects.containsKey(effectId.toLowerCase(Locale.ROOT));
    }

    public int activeEffectSessionCount() {
        return activeSessions.size();
    }

    public String playEffect(String effectId, Supplier<Location> originSupplier, Entity anchorEntity) {
        if (!hasEffect(effectId)) {
            return null;
        }
        EffectDefinition def = effects.get(effectId.toLowerCase(Locale.ROOT));
        String sessionId = UUID.randomUUID().toString();
        final int[] tick = {0};
        final int maxEnd = def.maxEndTick();
        BukkitTask task = scheduler.runTimer(() -> {
            if (anchorEntity != null && !anchorEntity.isValid()) {
                cancelSession(sessionId);
                return;
            }
            Location base = originSupplier.get();
            if (base == null || base.getWorld() == null) {
                cancelSession(sessionId);
                return;
            }
            int currentTick = tick[0];
            for (Emitter emitter : def.emitters()) {
                if (currentTick < emitter.startTick() || currentTick > emitter.endTick()) {
                    continue;
                }
                if ((currentTick - emitter.startTick()) % Math.max(1, emitter.interval()) == 0) {
                    emitParticles(emitter, def.constants(), base, anchorEntity, currentTick);
                }
                for (EffectSound s : emitter.sounds()) {
                    if (s.tick() == currentTick) {
                        playSoundAt(base, s.sound(), s.volume(), s.pitch());
                    }
                }
            }
            tick[0]++;
            if (tick[0] > maxEnd) {
                cancelSession(sessionId);
            }
        }, 1L, 1L);
        activeSessions.put(sessionId, task);
        return sessionId;
    }

    private void cancelSession(String sessionId) {
        BukkitTask task = activeSessions.remove(sessionId);
        if (task != null) {
            task.cancel();
        }
    }

    private void cancelAllSessions() {
        for (BukkitTask task : activeSessions.values()) {
            task.cancel();
        }
        activeSessions.clear();
    }

    private void emitParticles(
            Emitter emitter,
            Map<String, Double> constants,
            Location base,
            Entity anchorEntity,
            int t
    ) {
        World world = base.getWorld();
        if (world == null) {
            return;
        }
        Location origin = "SELF_EYE".equalsIgnoreCase(emitter.origin()) && anchorEntity != null
                ? base.clone().add(0.0, anchorEntity.getHeight() * 0.85, 0.0)
                : base.clone();

        int start = "INDEX".equalsIgnoreCase(emitter.loopType()) ? emitter.loopStart() : 0;
        int end = "INDEX".equalsIgnoreCase(emitter.loopType()) ? emitter.loopEnd() : 1;
        for (int i = start; i < end; i++) {
            Map<String, Double> vars = new HashMap<>(constants);
            vars.put("t", (double) t);
            vars.put("i", (double) i);
            vars.put("PI", Math.PI);
            vars.put("random", ThreadLocalRandom.current().nextDouble());
            for (Map.Entry<String, String> eq : emitter.equations().entrySet()) {
                vars.put(eq.getKey(), MathExpr.eval(eq.getValue(), vars));
            }
            double x = vars.getOrDefault("x", 0.0);
            double y = vars.getOrDefault("y", 0.0);
            double z = vars.getOrDefault("z", 0.0);
            Location pt = origin.clone().add(x, y, z);
            if (emitter.particle() == Particle.DUST && emitter.dustOptions() != null) {
                world.spawnParticle(Particle.DUST, pt, 1, 0.0, 0.0, 0.0, 0.0, emitter.dustOptions());
            } else {
                world.spawnParticle(emitter.particle(), pt, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    private void notifyRareSpawnTitle(TraderTemplate template, Location location) {
        if (location.getWorld() == null) {
            return;
        }
        Map<String, Component> comps = Map.of(
                "name", messages.parse(template.displayName()),
                "rarity", rarityComponent(template.rarity())
        );
        Map<String, String> texts = Map.of(
                "world", location.getWorld().getName(),
                "x", Integer.toString(location.getBlockX()),
                "y", Integer.toString(location.getBlockY()),
                "z", Integer.toString(location.getBlockZ())
        );
        Component titleText = messages.getMessage("spawn.title-rare", texts, comps);
        Component subtitleText = messages.getMessage("spawn.subtitle-rare", texts, comps);
        Title title = Title.title(
                titleText,
                subtitleText,
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))
        );
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showTitle(title);
        }
    }

    private void syncHologram(TraderInstance instance, TraderTemplate template, Entity owner, long nowMillis) {
        VisualProfile visual = template.visualProfile();
        Location targetLoc = owner.getLocation().add(0.0, visual.hologramHeightOffset(), 0.0);
        TextDisplay display = resolveHologramEntity(instance.entityId(), targetLoc);
        if (display == null) {
            return;
        }
        display.teleport(targetLoc);
        Component text = buildHologramText(instance, template, visual.hologramLines(), nowMillis);
        display.text(text);
    }

    private TextDisplay resolveHologramEntity(UUID ownerId, Location targetLoc) {
        UUID existingId = hologramEntityIds.get(ownerId);
        if (existingId != null) {
            Entity existing = Bukkit.getEntity(existingId);
            if (existing instanceof TextDisplay td && td.isValid()) {
                return td;
            }
            hologramEntityIds.remove(ownerId);
        }
        World world = targetLoc.getWorld();
        if (world == null) {
            return null;
        }
        TextDisplay spawned = world.spawn(targetLoc, TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setSeeThrough(false);
            td.setBackgroundColor(Color.fromARGB(135, 14, 16, 28));
            td.setViewRange(Math.max(8, settings.get().hologramViewDistance()) / 64.0f);
            td.getPersistentDataContainer().set(HOLOGRAM_OWNER_KEY, PersistentDataType.STRING, ownerId.toString());
        });
        hologramEntityIds.put(ownerId, spawned.getUniqueId());
        return spawned;
    }

    private void removeHologram(UUID ownerId) {
        UUID existingId = hologramEntityIds.remove(ownerId);
        if (existingId != null) {
            Entity existing = Bukkit.getEntity(existingId);
            if (existing != null) {
                existing.remove();
            }
        }
    }

    private void ensureAuraRunning(UUID entityId, TraderTemplate template, Entity entity) {
        String auraId = template.visualProfile().auraEffect();
        if (!hasEffect(auraId)) {
            return;
        }
        String sessionId = auraSessions.get(entityId);
        if (sessionId != null && activeSessions.containsKey(sessionId)) {
            return;
        }
        String newSession = playEffect(
                auraId,
                () -> entity.isValid() ? entity.getLocation().add(0.0, 1.0, 0.0) : null,
                entity
        );
        if (newSession != null && !newSession.isBlank()) {
            auraSessions.put(entityId, newSession);
        }
    }

    private void stopAura(UUID entityId) {
        String sessionId = auraSessions.remove(entityId);
        if (sessionId != null) {
            cancelSession(sessionId);
        }
    }

    private Component buildHologramText(
            TraderInstance instance,
            TraderTemplate template,
            List<String> lines,
            long nowMillis
    ) {
        int offerCount = instance.activeOfferIds().isEmpty()
                ? template.offers().size()
                : instance.activeOfferIds().size();
        Map<String, String> texts = Map.of(
                "countdown", TimeFormat.countdown(instance.despawnAt(), nowMillis),
                "offers", Integer.toString(offerCount),
                "slug", template.slug()
        );
        Map<String, Component> comps = Map.of(
                "name", messages.parse(template.displayName()),
                "rarity", rarityComponent(template.rarity())
        );
        List<Component> rendered = new ArrayList<>(lines.size());
        for (String line : lines) {
            rendered.add(messages.parse(line, texts, comps));
        }
        return Component.join(JoinConfiguration.newlines(), rendered);
    }

    private Component rarityComponent(RarityTier tier) {
        String key = "rarity." + tier.name().toLowerCase(Locale.ROOT);
        String raw = messages.getRaw(key);
        if (raw == null || raw.isBlank()) {
            return messages.parse(tier.defaultBadge());
        }
        return messages.getMessage(key);
    }

    private void playSoundAt(Location location, String rawSound, float volume, float pitch) {
        if (location == null || location.getWorld() == null || rawSound == null || rawSound.isBlank()) {
            return;
        }
        Sound matched = resolveSound(rawSound);
        if (matched != null) {
            location.getWorld().playSound(location, matched, volume, pitch);
        } else {
            location.getWorld().playSound(location, rawSound.trim().toLowerCase(Locale.ROOT), volume, pitch);
        }
    }

    private void playSoundForPlayer(Player player, String rawSound, float volume, float pitch) {
        if (player == null || !player.isOnline() || rawSound == null || rawSound.isBlank()) {
            return;
        }
        Sound matched = resolveSound(rawSound);
        if (matched != null) {
            player.playSound(player.getLocation(), matched, volume, pitch);
        } else {
            player.playSound(player.getLocation(), rawSound.trim().toLowerCase(Locale.ROOT), volume, pitch);
        }
    }

    private static Sound resolveSound(String raw) {
        String clean = raw.trim();
        if (clean.contains(":") || clean.contains(".")) {
            NamespacedKey key = NamespacedKey.fromString(clean.toLowerCase(Locale.ROOT));
            if (key != null) {
                Sound direct = Registry.SOUNDS.get(key);
                if (direct != null) {
                    return direct;
                }
            }
        }
        String normalizedTarget = clean.toLowerCase(Locale.ROOT).replace('.', '_');
        for (Sound sound : Registry.SOUNDS) {
            NamespacedKey key = Registry.SOUNDS.getKey(sound);
            if (key != null) {
                String val = key.value().toLowerCase(Locale.ROOT).replace('.', '_');
                if (val.equals(normalizedTarget)) {
                    return sound;
                }
            }
        }
        return null;
    }

    private static EffectDefinition parseEffect(YamlConfiguration yaml) {
        String id = yaml.getString("effect-id", "");
        if (id.isBlank()) {
            return null;
        }
        Map<String, Double> constants = new HashMap<>();
        ConfigurationSection constSec = yaml.getConfigurationSection("constants");
        if (constSec != null) {
            for (String key : constSec.getKeys(false)) {
                constants.put(key, constSec.getDouble(key));
            }
        }
        List<Emitter> emitters = new ArrayList<>();
        int maxEnd = 0;
        ConfigurationSection emittersSec = yaml.getConfigurationSection("emitters");
        if (emittersSec != null) {
            for (String key : emittersSec.getKeys(false)) {
                ConfigurationSection sec = emittersSec.getConfigurationSection(key);
                if (sec == null) {
                    continue;
                }
                Particle particle = parseParticle(sec.getString("particle_type", "END_ROD"));
                Particle.DustOptions dust = parseDust(sec.getConfigurationSection("particle_data"));
                String origin = sec.getString("origin", "SELF_FOOT");
                String loopType = sec.getString("loop_type", "TIMELINE");
                int loopStart = sec.getInt("loop_start", 0);
                int loopEnd = sec.getInt("loop_end", 1);
                ConfigurationSection tl = sec.getConfigurationSection("timeline");
                int startTick = tl != null ? tl.getInt("start_tick", 0) : 0;
                int endTick = tl != null ? tl.getInt("end_tick", 20) : 20;
                int interval = tl != null ? tl.getInt("interval", 1) : 1;
                maxEnd = Math.max(maxEnd, endTick);

                Map<String, String> equations = new LinkedHashMap<>();
                ConfigurationSection eqSec = sec.getConfigurationSection("equations");
                if (eqSec != null) {
                    for (String eqKey : eqSec.getKeys(false)) {
                        equations.put(eqKey, eqSec.getString(eqKey, "0"));
                    }
                }
                List<EffectSound> soundList = new ArrayList<>();
                for (Map<?, ?> map : sec.getMapList("sounds")) {
                    Object sObj = map.get("sound");
                    if (sObj == null) {
                        continue;
                    }
                    float vol = map.get("volume") instanceof Number n ? n.floatValue() : 1.0f;
                    float pit = map.get("pitch") instanceof Number n ? n.floatValue() : 1.0f;
                    int sTick = 0;
                    Object tObj = map.get("tick");
                    if (tObj instanceof Number n) {
                        sTick = n.intValue();
                    } else if (tObj != null && "END".equalsIgnoreCase(tObj.toString())) {
                        sTick = endTick;
                    }
                    soundList.add(new EffectSound(sObj.toString(), vol, pit, sTick));
                }
                emitters.add(new Emitter(particle, dust, origin, loopType, loopStart, loopEnd, startTick, endTick, interval, equations, soundList));
            }
        }
        return new EffectDefinition(id, constants, emitters, maxEnd);
    }

    private static Particle parseParticle(String raw) {
        try {
            return Particle.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return Particle.END_ROD;
        }
    }

    private static Particle.DustOptions parseDust(ConfigurationSection sec) {
        if (sec == null) {
            return null;
        }
        String hex = sec.getString("color", "#FFFFFF").replace("#", "").trim();
        int rgb = 0xFFFFFF;
        try {
            rgb = Integer.parseInt(hex, 16);
        } catch (NumberFormatException ignored) {
        }
        float size = 1.0f;
        try {
            size = Float.parseFloat(sec.getString("size", "1.0"));
        } catch (NumberFormatException ignored) {
        }
        return new Particle.DustOptions(Color.fromRGB(rgb), size);
    }

    private record EffectDefinition(String id, Map<String, Double> constants, List<Emitter> emitters, int maxEndTick) {}

    private record Emitter(
            Particle particle,
            Particle.DustOptions dustOptions,
            String origin,
            String loopType,
            int loopStart,
            int loopEnd,
            int startTick,
            int endTick,
            int interval,
            Map<String, String> equations,
            List<EffectSound> sounds
    ) {}

    private record EffectSound(String sound, float volume, float pitch, int tick) {}

    private static final class MathExpr {
        private final String src;
        private final Map<String, Double> vars;
        private int pos;

        private MathExpr(String src, Map<String, Double> vars) {
            this.src = src;
            this.vars = vars;
        }

        static double eval(String expr, Map<String, Double> vars) {
            if (expr == null || expr.isBlank()) {
                return 0.0;
            }
            try {
                return new MathExpr(expr, vars).parseExpr();
            } catch (RuntimeException ignored) {
                return 0.0;
            }
        }

        private void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private boolean eat(char ch) {
            skipWs();
            if (pos < src.length() && src.charAt(pos) == ch) {
                pos++;
                return true;
            }
            return false;
        }

        private double parseExpr() {
            double x = parseTerm();
            while (true) {
                if (eat('+')) {
                    x += parseTerm();
                } else if (eat('-')) {
                    x -= parseTerm();
                } else {
                    return x;
                }
            }
        }

        private double parseTerm() {
            double x = parseFactor();
            while (true) {
                if (eat('*')) {
                    x *= parseFactor();
                } else if (eat('/')) {
                    double d = parseFactor();
                    x = d == 0.0 ? 0.0 : x / d;
                } else {
                    return x;
                }
            }
        }

        private double parseFactor() {
            if (eat('+')) {
                return parseFactor();
            }
            if (eat('-')) {
                return -parseFactor();
            }
            skipWs();
            int start = pos;
            if (eat('(')) {
                double x = parseExpr();
                eat(')');
                return x;
            }
            if (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
                while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
                    pos++;
                }
                return Double.parseDouble(src.substring(start, pos));
            }
            if (pos < src.length() && Character.isLetter(src.charAt(pos))) {
                while (pos < src.length() && (Character.isLetterOrDigit(src.charAt(pos)) || src.charAt(pos) == '_')) {
                    pos++;
                }
                String name = src.substring(start, pos);
                if (eat('(')) {
                    double arg = parseExpr();
                    eat(')');
                    return switch (name.toLowerCase(Locale.ROOT)) {
                        case "sin" -> Math.sin(arg);
                        case "cos" -> Math.cos(arg);
                        case "tan" -> Math.tan(arg);
                        case "sqrt" -> Math.sqrt(Math.max(0.0, arg));
                        case "abs" -> Math.abs(arg);
                        default -> 0.0;
                    };
                }
                return vars.getOrDefault(name, 0.0);
            }
            return 0.0;
        }
    }
}
