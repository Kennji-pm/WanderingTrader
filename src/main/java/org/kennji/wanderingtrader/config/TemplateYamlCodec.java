package org.kennji.wanderingtrader.config;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.SpawnRules;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.VisualProfile;
import org.kennji.wanderingtrader.model.WaypointNode;
import org.kennji.wanderingtrader.util.ItemCodec;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class TemplateYamlCodec {
    private final MessageService messages;

    public TemplateYamlCodec(MessageService messages) {
        this.messages = messages;
    }

    public ParsedPreset decode(String relativePath, ConfigurationSection c) {
        String slug = TraderTemplate.normalizeSlug(c.getString("slug", slugFromPath(relativePath)));
        UUID id = parseUuidOrDeterministic(c.getString("id", ""), "template:" + slug);
        RarityTier rarity = RarityTier.parse(c.getString("rarity", "COMMON"), RarityTier.COMMON);
        String displayName = c.getString("display-name", "<gold>" + slug + "</gold>");
        TradeMode tradeMode = TradeMode.parse(c.getString("trade-mode", "CUSTOM_GUI"), TradeMode.CUSTOM_GUI);
        BehaviorProfile behavior = BehaviorProfile.parse(c.getString("behavior", "WANDER_ANCHORED"), BehaviorProfile.WANDER_ANCHORED);
        OfferPoolMode poolMode = OfferPoolMode.parse(c.getString("offer-pool-mode", "FIXED"), OfferPoolMode.FIXED);
        int poolSize = c.getInt("offer-pool-size", 0);
        boolean aiEnabled = c.getBoolean("ai-enabled", true);
        int wanderRadius = c.getInt("wander-radius", 16);
        boolean escortLlamas = c.getBoolean("escort-llamas", false);
        boolean broadcast = c.getBoolean("broadcast-on-spawn", true);
        boolean randomSpawn = c.getBoolean("random-spawn.enabled", true);
        int randomInterval = c.getInt("random-spawn.interval-seconds", 0);
        double randomChance = c.getDouble("random-spawn.chance", -1.0);
        int lifetime = c.getInt("lifetime-minutes", 0);
        int restock = c.getInt("restock-interval-minutes", 0);
        int globalMax = c.getInt("global-max-trades", 0);
        int playerMax = c.getInt("player-max-trades", 0);
        int xpPerTrade = c.getInt("experience-per-trade", 5);
        boolean dynamicPricing = c.getBoolean("dynamic-pricing", true);
        boolean autoSync = c.getBoolean("auto-sync", true);

        SpawnRules spawnRules = readSpawnRules(c.getConfigurationSection("spawn-rules"));
        VisualProfile visual = readVisualProfile(c.getConfigurationSection("visuals"), rarity);
        List<WaypointNode> waypoints = readWaypoints(c);
        List<TradeOffer> offers = readOffers(c.getConfigurationSection("offers"), slug);

        long now = System.currentTimeMillis();
        TraderTemplate template = new TraderTemplate(
                id, slug, displayName, rarity, tradeMode, behavior, poolMode, poolSize,
                aiEnabled, wanderRadius, escortLlamas, broadcast, randomSpawn,
                randomInterval, randomChance, lifetime, restock, globalMax, playerMax,
                xpPerTrade, dynamicPricing, spawnRules, visual, waypoints, offers,
                1L, now, now
        );
        return new ParsedPreset(template, autoSync);
    }

    public void encode(TraderTemplate template, ConfigurationSection out) {
        out.set("id", template.id().toString());
        out.set("slug", template.slug());
        out.set("display-name", template.displayName());
        out.set("rarity", template.rarity().name());
        out.set("trade-mode", template.tradeMode().name());
        out.set("behavior", template.behaviorProfile().name());
        out.set("offer-pool-mode", template.offerPoolMode().name());
        out.set("offer-pool-size", template.offerPoolSize());
        out.set("ai-enabled", template.aiEnabled());
        out.set("wander-radius", template.wanderRadius());
        out.set("escort-llamas", template.escortLlamas());
        out.set("broadcast-on-spawn", template.broadcastOnSpawn());
        out.set("random-spawn.enabled", template.randomSpawnEnabled());
        out.set("random-spawn.interval-seconds", template.randomIntervalSeconds());
        out.set("random-spawn.chance", template.randomChance());
        out.set("lifetime-minutes", template.lifetimeMinutes());
        out.set("restock-interval-minutes", template.restockIntervalMinutes());
        out.set("global-max-trades", template.globalMaxTrades());
        out.set("player-max-trades", template.playerMaxTrades());
        out.set("experience-per-trade", template.experiencePerTrade());
        out.set("dynamic-pricing", template.dynamicPricingEnabled());
        out.set("auto-sync", false);

        SpawnRules sr = template.spawnRules();
        out.set("spawn-rules.worlds", sr.worldWhitelist());
        out.set("spawn-rules.time", sr.timeWindow().name());
        out.set("spawn-rules.weather", sr.weatherCondition().name());
        out.set("spawn-rules.min-y", sr.minY());
        out.set("spawn-rules.max-y", sr.maxY());
        out.set("spawn-rules.min-online-players", sr.minOnlinePlayers());
        out.set("spawn-rules.max-per-template", sr.maxPerTemplate());
        for (Map.Entry<String, Double> e : sr.biomeWeights().entrySet()) {
            out.set("spawn-rules.biome-weights." + e.getKey(), e.getValue());
        }

        VisualProfile vp = template.visualProfile();
        out.set("visuals.hologram-lines", vp.hologramLines());
        out.set("visuals.hologram-height", vp.hologramHeightOffset());
        out.set("visuals.arrival-effect", vp.arrivalEffect());
        out.set("visuals.aura-effect", vp.auraEffect());
        out.set("visuals.trade-effect", vp.tradeEffect());
        out.set("visuals.departure-effect", vp.departureEffect());
        out.set("visuals.spawn-sound", vp.spawnSound());
        out.set("visuals.trade-sound", vp.tradeSound());
        out.set("visuals.despawn-sound", vp.despawnSound());
        out.set("visuals.glowing", vp.glowing());

        List<Map<String, Object>> wpList = new ArrayList<>();
        for (WaypointNode node : template.waypoints()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", node.worldName());
            m.put("x", node.x());
            m.put("y", node.y());
            m.put("z", node.z());
            m.put("pause-seconds", node.pauseSeconds());
            wpList.add(m);
        }
        out.set("waypoints", wpList);

        out.set("offers", null);
        List<TradeOffer> offers = template.offers();
        for (int i = 0; i < offers.size(); i++) {
            TradeOffer o = offers.get(i);
            String base = "offers.offer_" + (i + 1);
            out.set(base + ".id", o.offerId().toString());
            if (o.ingredientOne() != null) encodeItem(out.createSection(base + ".ingredient-one"), o.ingredientOne());
            if (o.ingredientTwo() != null) encodeItem(out.createSection(base + ".ingredient-two"), o.ingredientTwo());
            encodeItem(out.createSection(base + ".result"), o.result());
            if (o.coreItemResult() != null) out.set(base + ".core-item-result", o.coreItemResult());
            out.set(base + ".cost-money", o.costMoney());
            if (o.currencyId() != null) out.set(base + ".currency-id", o.currencyId());
            out.set(base + ".cost-points", o.costPoints());
            out.set(base + ".weight", o.weight());
            out.set(base + ".max-uses", o.maxUses());
            out.set(base + ".player-max-uses", o.playerMaxUses());
            out.set(base + ".cooldown-seconds", o.cooldownSeconds());
            out.set(base + ".experience-reward", o.experienceReward());
            out.set(base + ".price-multiplier", o.priceMultiplier());
            out.set(base + ".min-price-factor", o.minPriceFactor());
            out.set(base + ".max-price-factor", o.maxPriceFactor());
            if (o.requiredPermission() != null) out.set(base + ".required-permission", o.requiredPermission());
            if (!o.commands().isEmpty()) out.set(base + ".commands", o.commands());
        }
    }

    private SpawnRules readSpawnRules(ConfigurationSection s) {
        if (s == null) return SpawnRules.defaults();
        Map<String, Double> biomeWeights = new LinkedHashMap<>();
        ConfigurationSection b = s.getConfigurationSection("biome-weights");
        if (b != null) {
            for (String key : b.getKeys(false)) {
                biomeWeights.put(key.toUpperCase(Locale.ROOT), b.getDouble(key, 1.0));
            }
        }
        return new SpawnRules(
                s.getStringList("worlds"),
                biomeWeights,
                SpawnRules.TimeWindow.parse(s.getString("time", "ANY"), SpawnRules.TimeWindow.ANY),
                SpawnRules.WeatherCondition.parse(s.getString("weather", "ANY"), SpawnRules.WeatherCondition.ANY),
                s.getInt("min-y", -64),
                s.getInt("max-y", 320),
                s.getInt("min-online-players", 0),
                s.getInt("max-per-template", 0)
        );
    }

    private VisualProfile readVisualProfile(ConfigurationSection v, RarityTier rarity) {
        VisualProfile def = VisualProfile.defaultsFor(rarity);
        if (v == null) return def;
        List<String> lines = v.getStringList("hologram-lines");
        return new VisualProfile(
                lines.isEmpty() ? def.hologramLines() : lines,
                v.getDouble("hologram-height", def.hologramHeightOffset()),
                v.getString("arrival-effect", def.arrivalEffect()),
                v.getString("aura-effect", def.auraEffect()),
                v.getString("trade-effect", def.tradeEffect()),
                v.getString("departure-effect", def.departureEffect()),
                v.getString("spawn-sound", def.spawnSound()),
                v.getString("trade-sound", def.tradeSound()),
                v.getString("despawn-sound", def.despawnSound()),
                v.getBoolean("glowing", def.glowing())
        );
    }

    private List<WaypointNode> readWaypoints(ConfigurationSection c) {
        List<Map<?, ?>> list = c.getMapList("waypoints");
        if (list.isEmpty()) return List.of();
        List<WaypointNode> nodes = new ArrayList<>(list.size());
        for (Map<?, ?> map : list) {
            Object w = map.get("world");
            if (w == null) continue;
            double x = map.get("x") instanceof Number n ? n.doubleValue() : 0.0;
            double y = map.get("y") instanceof Number n ? n.doubleValue() : 64.0;
            double z = map.get("z") instanceof Number n ? n.doubleValue() : 0.0;
            int pause = map.get("pause-seconds") instanceof Number n ? n.intValue() : 0;
            nodes.add(new WaypointNode(String.valueOf(w), x, y, z, pause));
        }
        return List.copyOf(nodes);
    }

    private List<TradeOffer> readOffers(ConfigurationSection offersSection, String slug) {
        if (offersSection == null) return List.of();
        List<TradeOffer> list = new ArrayList<>();
        for (String key : offersSection.getKeys(false)) {
            ConfigurationSection o = offersSection.getConfigurationSection(key);
            if (o == null) continue;
            UUID offerId = parseUuidOrDeterministic(o.getString("id", ""), "offer:" + slug + ":" + key);
            ItemStack one = o.contains("ingredient-one") ? decodeItem(o.getConfigurationSection("ingredient-one")) : null;
            ItemStack two = o.contains("ingredient-two") ? decodeItem(o.getConfigurationSection("ingredient-two")) : null;
            String coreResult = o.getString("core-item-result", null);
            ItemStack res = decodeItem(o.getConfigurationSection("result"));
            if (res == null) {
                throw new IllegalArgumentException("Invalid/missing offer result in " + slug + " -> " + key);
            }
            list.add(new TradeOffer(
                    offerId,
                    one,
                    two,
                    res,
                    coreResult,
                    o.getDouble("cost-money", 0.0),
                    o.getString("currency-id", null),
                    o.getInt("cost-points", 0),
                    o.getDouble("weight", 10.0),
                    o.getInt("max-uses", 16),
                    o.getInt("player-max-uses", 0),
                    o.getInt("cooldown-seconds", 0),
                    o.getBoolean("experience-reward", true),
                    (float) o.getDouble("price-multiplier", 0.0),
                    o.getDouble("min-price-factor", 0.5),
                    o.getDouble("max-price-factor", 3.0),
                    o.getString("required-permission", null),
                    o.getStringList("commands")
            ));
        }
        return list;
    }

    private ItemStack decodeItem(ConfigurationSection section) {
        if (section == null) return null;
        String encoded = section.getString("serialized-base64", "");
        if (!encoded.isBlank()) {
            return ItemCodec.fromBase64(encoded);
        }
        int amount = Math.max(1, section.getInt("amount", 1));
        String matName = section.getString("material", "");
        if (matName.isBlank()) return null;
        Material mat = Material.matchMaterial(matName);
        if (mat == null || mat.isAir()) return null;
        ItemStack stack = new ItemStack(mat, amount);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String name = section.getString("name", "");
            if (!name.isBlank() && messages != null) {
                meta.displayName(messages.parse(name));
            }
            List<String> loreRaw = section.getStringList("lore");
            if (!loreRaw.isEmpty() && messages != null) {
                meta.lore(loreRaw.stream().map(messages::parse).toList());
            }
            int cmd = section.getInt("custom-model-data", 0);
            if (cmd > 0) {
                meta.setCustomModelData(cmd);
            }
            ConfigurationSection enchSection = section.getConfigurationSection("enchants");
            if (enchSection != null) {
                Registry<Enchantment> enchRegistry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
                for (String enchKey : enchSection.getKeys(false)) {
                    NamespacedKey nk = NamespacedKey.minecraft(enchKey.toLowerCase(Locale.ROOT));
                    Enchantment ench = enchRegistry.get(nk);
                    if (ench != null) {
                        meta.addEnchant(ench, Math.max(1, enchSection.getInt(enchKey, 1)), true);
                    }
                }
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void encodeItem(ConfigurationSection section, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return;
        section.set("material", stack.getType().name());
        section.set("amount", stack.getAmount());
        section.set("serialized-base64", ItemCodec.toBase64(stack));
    }

    private static String slugFromPath(String relativePath) {
        String name = relativePath.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        if (name.endsWith(".yml")) name = name.substring(0, name.length() - 4);
        if (name.endsWith(".yaml")) name = name.substring(0, name.length() - 5);
        return TraderTemplate.normalizeSlug(name);
    }

    private static UUID parseUuidOrDeterministic(String raw, String seed) {
        if (raw != null && !raw.isBlank()) {
            try {
                return UUID.fromString(raw.trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return UUID.nameUUIDFromBytes(("wt:" + seed).getBytes(StandardCharsets.UTF_8));
    }

    public record ParsedPreset(TraderTemplate template, boolean autoSync) {}
}
