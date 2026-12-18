package org.kennji.wanderingtrader.database;

import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.util.ItemCodec;
import org.kennji.wanderingtrader.util.JsonCodec;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class TraderRepository {
    private final DatabaseManager db;

    public TraderRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    public CompletableFuture<List<TraderTemplate>> loadTemplates() {
        return db.supplyAsync(() -> {
            String offerSql = "SELECT offer_id, template_id, offer_index, ingredient_one, ingredient_two, "
                    + "result, core_item_result, cost_money, currency_id, cost_points, weight, max_uses, "
                    + "player_max_uses, cooldown_seconds, experience_reward, price_multiplier, "
                    + "min_price_factor, max_price_factor, required_permission, commands_json "
                    + "FROM " + TraderSchema.OFFERS + " ORDER BY template_id ASC, offer_index ASC";
            String tplSql = "SELECT id, slug, display_name, rarity, trade_mode, behavior_profile, "
                    + "offer_pool_mode, offer_pool_size, ai_enabled, wander_radius, escort_llamas, "
                    + "broadcast_on_spawn, random_spawn_enabled, random_interval_seconds, random_chance, "
                    + "lifetime_minutes, restock_interval_minutes, global_max_trades, player_max_trades, "
                    + "experience_per_trade, dynamic_pricing_enabled, spawn_rules_json, "
                    + "visual_profile_json, waypoints_json, revision, created_at, updated_at "
                    + "FROM " + TraderSchema.TEMPLATES + " ORDER BY created_at ASC";
            try (Connection conn = db.getDataSource().getConnection()) {
                Map<UUID, List<TradeOffer>> offerMap = new LinkedHashMap<>();
                try (PreparedStatement ps = conn.prepareStatement(offerSql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        UUID tid = DbRows.uuid(rs, "template_id");
                        ItemStack one = ItemCodec.deserialize(DbRows.nullableBytes(rs, "ingredient_one"));
                        ItemStack two = ItemCodec.deserialize(DbRows.nullableBytes(rs, "ingredient_two"));
                        ItemStack res = ItemCodec.deserialize(DbRows.bytes(rs, "result"));
                        TradeOffer offer = new TradeOffer(
                                DbRows.uuid(rs, "offer_id"),
                                one,
                                two,
                                res,
                                DbRows.nullableStr(rs, "core_item_result"),
                                DbRows.doubleVal(rs, "cost_money"),
                                DbRows.nullableStr(rs, "currency_id"),
                                DbRows.intVal(rs, "cost_points"),
                                DbRows.doubleVal(rs, "weight"),
                                DbRows.intVal(rs, "max_uses"),
                                DbRows.intVal(rs, "player_max_uses"),
                                DbRows.intVal(rs, "cooldown_seconds"),
                                DbRows.boolVal(rs, "experience_reward"),
                                (float) DbRows.doubleVal(rs, "price_multiplier"),
                                DbRows.doubleVal(rs, "min_price_factor"),
                                DbRows.doubleVal(rs, "max_price_factor"),
                                DbRows.nullableStr(rs, "required_permission"),
                                JsonCodec.decodeStringList(DbRows.nullableStr(rs, "commands_json"))
                        );
                        offerMap.computeIfAbsent(tid, k -> new ArrayList<>()).add(offer);
                    }
                }
                List<TraderTemplate> list = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement(tplSql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        UUID id = DbRows.uuid(rs, "id");
                        RarityTier rarity = RarityTier.parse(DbRows.str(rs, "rarity"), RarityTier.COMMON);
                        list.add(new TraderTemplate(
                                id,
                                DbRows.str(rs, "slug"),
                                DbRows.str(rs, "display_name"),
                                rarity,
                                TradeMode.parse(DbRows.str(rs, "trade_mode"), TradeMode.CUSTOM_GUI),
                                BehaviorProfile.parse(DbRows.str(rs, "behavior_profile"), BehaviorProfile.WANDER_ANCHORED),
                                OfferPoolMode.parse(DbRows.str(rs, "offer_pool_mode"), OfferPoolMode.FIXED),
                                DbRows.intVal(rs, "offer_pool_size"),
                                DbRows.boolVal(rs, "ai_enabled"),
                                DbRows.intVal(rs, "wander_radius"),
                                DbRows.boolVal(rs, "escort_llamas"),
                                DbRows.boolVal(rs, "broadcast_on_spawn"),
                                DbRows.boolVal(rs, "random_spawn_enabled"),
                                DbRows.intVal(rs, "random_interval_seconds"),
                                DbRows.doubleVal(rs, "random_chance"),
                                DbRows.intVal(rs, "lifetime_minutes"),
                                DbRows.intVal(rs, "restock_interval_minutes"),
                                DbRows.intVal(rs, "global_max_trades"),
                                DbRows.intVal(rs, "player_max_trades"),
                                DbRows.intVal(rs, "experience_per_trade"),
                                DbRows.boolVal(rs, "dynamic_pricing_enabled"),
                                JsonCodec.decodeSpawnRules(DbRows.str(rs, "spawn_rules_json")),
                                JsonCodec.decodeVisualProfile(DbRows.str(rs, "visual_profile_json"), rarity),
                                JsonCodec.decodeWaypoints(DbRows.str(rs, "waypoints_json")),
                                offerMap.getOrDefault(id, List.of()),
                                DbRows.longVal(rs, "revision"),
                                DbRows.longVal(rs, "created_at"),
                                DbRows.longVal(rs, "updated_at")
                        ));
                    }
                }
                return List.copyOf(list);
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Boolean> insertTemplate(TraderTemplate template) {
        return db.inTransactionAsync(conn -> {
            String checkSql = "SELECT id FROM " + TraderSchema.TEMPLATES + " WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                ps.setString(1, template.id().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return false;
                }
            }
            upsertTemplateRow(conn, template);
            replaceOffers(conn, template);
            return true;
        });
    }

    public CompletableFuture<Boolean> updateTemplate(TraderTemplate template, long expectedRevision) {
        return db.inTransactionAsync(conn -> {
            String checkSql = "SELECT revision FROM " + TraderSchema.TEMPLATES + " WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                ps.setString(1, template.id().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;
                    long liveRevision = DbRows.longVal(rs, "revision");
                    if (liveRevision != expectedRevision) return false;
                }
            }
            upsertTemplateRow(conn, template);
            replaceOffers(conn, template);
            return true;
        });
    }

    public CompletableFuture<Boolean> upsertTemplateUnchecked(TraderTemplate template) {
        return db.inTransactionAsync(conn -> {
            upsertTemplateRow(conn, template);
            replaceOffers(conn, template);
            return true;
        });
    }

    public CompletableFuture<Boolean> deleteTemplate(UUID templateId, long expectedRevision) {
        String tid = templateId.toString();
        return db.inTransactionAsync(conn -> {
            String checkSql = "SELECT revision FROM " + TraderSchema.TEMPLATES + " WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                ps.setString(1, tid);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;
                    long liveRevision = DbRows.longVal(rs, "revision");
                    if (liveRevision != expectedRevision) return false;
                }
            }
            deleteByCol(conn, TraderSchema.OFFERS, "template_id", tid);
            deleteByCol(conn, TraderSchema.INSTANCES, "template_id", tid);
            deleteByCol(conn, TraderSchema.PLAYER_USAGE, "scope_id", tid);
            return deleteByCol(conn, TraderSchema.TEMPLATES, "id", tid) == 1;
        });
    }

    public CompletableFuture<List<TraderInstance>> loadInstances() {
        return db.supplyAsync(() -> {
            String sql = "SELECT entity_id, template_id, world_name, x, y, z, anchor_x, anchor_y, anchor_z, "
                    + "spawn_source, active_offer_ids_json, spawned_at, despawn_at, next_restock_at, "
                    + "warning_sent, state FROM " + TraderSchema.INSTANCES;
            List<TraderInstance> out = new ArrayList<>();
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(mapInstance(rs));
                }
                return List.copyOf(out);
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> saveInstance(TraderInstance i) {
        return db.runAsync(() -> {
            String sql = "INSERT INTO " + TraderSchema.INSTANCES
                    + " (entity_id, template_id, world_name, x, y, z, anchor_x, anchor_y, anchor_z, "
                    + "spawn_source, active_offer_ids_json, spawned_at, despawn_at, next_restock_at, "
                    + "warning_sent, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(entity_id) DO UPDATE SET "
                    + "template_id = excluded.template_id, "
                    + "world_name = excluded.world_name, "
                    + "x = excluded.x, y = excluded.y, z = excluded.z, "
                    + "anchor_x = excluded.anchor_x, anchor_y = excluded.anchor_y, anchor_z = excluded.anchor_z, "
                    + "spawn_source = excluded.spawn_source, "
                    + "active_offer_ids_json = excluded.active_offer_ids_json, "
                    + "spawned_at = excluded.spawned_at, "
                    + "despawn_at = excluded.despawn_at, "
                    + "next_restock_at = excluded.next_restock_at, "
                    + "warning_sent = excluded.warning_sent, "
                    + "state = excluded.state";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, i.entityId().toString());
                ps.setString(2, i.templateId().toString());
                ps.setString(3, i.worldName());
                ps.setDouble(4, i.x());
                ps.setDouble(5, i.y());
                ps.setDouble(6, i.z());
                ps.setDouble(7, i.anchorX());
                ps.setDouble(8, i.anchorY());
                ps.setDouble(9, i.anchorZ());
                ps.setString(10, i.spawnSource().name());
                ps.setString(11, JsonCodec.encodeUuidList(i.activeOfferIds()));
                ps.setLong(12, i.spawnedAt());
                ps.setLong(13, i.despawnAt());
                ps.setLong(14, i.nextRestockAt());
                ps.setBoolean(15, i.warningSent());
                ps.setString(16, i.state().name());
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> deleteInstance(UUID entityId) {
        String eid = entityId.toString();
        return db.inTransactionAsync(conn -> {
            deleteByCol(conn, TraderSchema.INSTANCE_STOCK, "instance_id", eid);
            deleteByCol(conn, TraderSchema.INSTANCES, "entity_id", eid);
            return null;
        });
    }

    private static int deleteByCol(Connection conn, String table, String col, String val) throws SQLException {
        String sql = "DELETE FROM " + table + " WHERE " + col + " = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, val);
            return ps.executeUpdate();
        }
    }

    private static void upsertTemplateRow(Connection conn, TraderTemplate t) throws SQLException {
        String sql = "INSERT INTO " + TraderSchema.TEMPLATES
                + " (id, slug, display_name, rarity, trade_mode, behavior_profile, offer_pool_mode, "
                + "offer_pool_size, ai_enabled, wander_radius, escort_llamas, broadcast_on_spawn, "
                + "random_spawn_enabled, random_interval_seconds, random_chance, lifetime_minutes, "
                + "restock_interval_minutes, global_max_trades, player_max_trades, experience_per_trade, "
                + "dynamic_pricing_enabled, spawn_rules_json, visual_profile_json, waypoints_json, "
                + "revision, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(id) DO UPDATE SET "
                + "slug = excluded.slug, display_name = excluded.display_name, rarity = excluded.rarity, "
                + "trade_mode = excluded.trade_mode, behavior_profile = excluded.behavior_profile, "
                + "offer_pool_mode = excluded.offer_pool_mode, offer_pool_size = excluded.offer_pool_size, "
                + "ai_enabled = excluded.ai_enabled, wander_radius = excluded.wander_radius, "
                + "escort_llamas = excluded.escort_llamas, broadcast_on_spawn = excluded.broadcast_on_spawn, "
                + "random_spawn_enabled = excluded.random_spawn_enabled, "
                + "random_interval_seconds = excluded.random_interval_seconds, "
                + "random_chance = excluded.random_chance, lifetime_minutes = excluded.lifetime_minutes, "
                + "restock_interval_minutes = excluded.restock_interval_minutes, "
                + "global_max_trades = excluded.global_max_trades, player_max_trades = excluded.player_max_trades, "
                + "experience_per_trade = excluded.experience_per_trade, "
                + "dynamic_pricing_enabled = excluded.dynamic_pricing_enabled, "
                + "spawn_rules_json = excluded.spawn_rules_json, "
                + "visual_profile_json = excluded.visual_profile_json, "
                + "waypoints_json = excluded.waypoints_json, "
                + "revision = excluded.revision, created_at = excluded.created_at, updated_at = excluded.updated_at";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, t.id().toString());
            ps.setString(2, t.slug());
            ps.setString(3, t.displayName());
            ps.setString(4, t.rarity().name());
            ps.setString(5, t.tradeMode().name());
            ps.setString(6, t.behaviorProfile().name());
            ps.setString(7, t.offerPoolMode().name());
            ps.setInt(8, t.offerPoolSize());
            ps.setBoolean(9, t.aiEnabled());
            ps.setInt(10, t.wanderRadius());
            ps.setBoolean(11, t.escortLlamas());
            ps.setBoolean(12, t.broadcastOnSpawn());
            ps.setBoolean(13, t.randomSpawnEnabled());
            ps.setInt(14, t.randomIntervalSeconds());
            ps.setDouble(15, t.randomChance());
            ps.setInt(16, t.lifetimeMinutes());
            ps.setInt(17, t.restockIntervalMinutes());
            ps.setInt(18, t.globalMaxTrades());
            ps.setInt(19, t.playerMaxTrades());
            ps.setInt(20, t.experiencePerTrade());
            ps.setBoolean(21, t.dynamicPricingEnabled());
            ps.setString(22, JsonCodec.encodeSpawnRules(t.spawnRules()));
            ps.setString(23, JsonCodec.encodeVisualProfile(t.visualProfile()));
            ps.setString(24, JsonCodec.encodeWaypoints(t.waypoints()));
            ps.setLong(25, t.revision());
            ps.setLong(26, t.createdAt());
            ps.setLong(27, t.updatedAt());
            ps.executeUpdate();
        }
    }

    private static void replaceOffers(Connection conn, TraderTemplate template) throws SQLException {
        String tid = template.id().toString();
        deleteByCol(conn, TraderSchema.OFFERS, "template_id", tid);
        List<TradeOffer> offers = template.offers();
        if (offers.isEmpty()) return;
        String sql = "INSERT INTO " + TraderSchema.OFFERS
                + " (offer_id, template_id, offer_index, ingredient_one, ingredient_two, result, "
                + "core_item_result, cost_money, currency_id, cost_points, weight, max_uses, "
                + "player_max_uses, cooldown_seconds, experience_reward, price_multiplier, "
                + "min_price_factor, max_price_factor, required_permission, commands_json) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < offers.size(); i++) {
                TradeOffer o = offers.get(i);
                ps.setString(1, o.offerId().toString());
                ps.setString(2, tid);
                ps.setInt(3, i);
                setNullableBytes(ps, 4, ItemCodec.serialize(o.ingredientOne()));
                setNullableBytes(ps, 5, ItemCodec.serialize(o.ingredientTwo()));
                ps.setBytes(6, ItemCodec.serialize(o.result()));
                setNullableStr(ps, 7, o.coreItemResult());
                ps.setDouble(8, o.costMoney());
                setNullableStr(ps, 9, o.currencyId());
                ps.setInt(10, o.costPoints());
                ps.setDouble(11, o.weight());
                ps.setInt(12, o.maxUses());
                ps.setInt(13, o.playerMaxUses());
                ps.setInt(14, o.cooldownSeconds());
                ps.setBoolean(15, o.experienceReward());
                ps.setDouble(16, o.priceMultiplier());
                ps.setDouble(17, o.minPriceFactor());
                ps.setDouble(18, o.maxPriceFactor());
                setNullableStr(ps, 19, o.requiredPermission());
                ps.setString(20, JsonCodec.encodeStringList(o.commands()));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static void setNullableBytes(PreparedStatement ps, int idx, byte[] val) throws SQLException {
        if (val == null) {
            ps.setNull(idx, Types.BLOB);
        } else {
            ps.setBytes(idx, val);
        }
    }

    private static void setNullableStr(PreparedStatement ps, int idx, String val) throws SQLException {
        if (val == null) {
            ps.setNull(idx, Types.VARCHAR);
        } else {
            ps.setString(idx, val);
        }
    }

    private static TraderInstance mapInstance(ResultSet rs) throws SQLException {
        return new TraderInstance(
                DbRows.uuid(rs, "entity_id"),
                DbRows.uuid(rs, "template_id"),
                DbRows.str(rs, "world_name"),
                DbRows.doubleVal(rs, "x"),
                DbRows.doubleVal(rs, "y"),
                DbRows.doubleVal(rs, "z"),
                DbRows.doubleVal(rs, "anchor_x"),
                DbRows.doubleVal(rs, "anchor_y"),
                DbRows.doubleVal(rs, "anchor_z"),
                TraderInstance.SpawnSource.valueOf(DbRows.str(rs, "spawn_source")),
                JsonCodec.decodeUuidList(DbRows.str(rs, "active_offer_ids_json")),
                DbRows.longVal(rs, "spawned_at"),
                DbRows.longVal(rs, "despawn_at"),
                DbRows.longVal(rs, "next_restock_at"),
                DbRows.boolVal(rs, "warning_sent"),
                TraderInstance.InstanceState.valueOf(DbRows.str(rs, "state"))
        );
    }
}
