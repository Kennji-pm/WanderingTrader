package org.kennji.wanderingtrader.database;

import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.TradeLedgerEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public final class StockUsageRepository {
    public static final String GLOBAL_KEY = "__global__";
    public static final String ALL_OFFERS_KEY = "__all__";

    private final DatabaseManager db;
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public StockUsageRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    public CompletableFuture<Map<StockKey, InstanceOfferStock>> loadAllStocks() {
        return db.supplyAsync(() -> {
            String sql = "SELECT instance_id, offer_id, global_used, current_demand, last_traded_at FROM "
                    + TraderSchema.INSTANCE_STOCK;
            Map<StockKey, InstanceOfferStock> map = new HashMap<>();
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID iid = DbRows.uuid(rs, "instance_id");
                    UUID oid = DbRows.uuid(rs, "offer_id");
                    map.put(new StockKey(iid, oid), new InstanceOfferStock(
                            iid, oid,
                            DbRows.intVal(rs, "global_used"),
                            DbRows.doubleVal(rs, "current_demand"),
                            DbRows.longVal(rs, "last_traded_at")
                    ));
                }
                return Map.copyOf(map);
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Map<UsageKey, UsageRecord>> loadAllUsage() {
        return db.supplyAsync(() -> {
            String sql = "SELECT scope_id, offer_id, player_uuid, uses, last_trade_at FROM "
                    + TraderSchema.PLAYER_USAGE;
            Map<UsageKey, UsageRecord> map = new HashMap<>();
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UsageKey key = new UsageKey(
                            DbRows.str(rs, "scope_id"),
                            DbRows.str(rs, "offer_id"),
                            DbRows.str(rs, "player_uuid")
                    );
                    map.put(key, new UsageRecord(
                            DbRows.intVal(rs, "uses"),
                            DbRows.longVal(rs, "last_trade_at")
                    ));
                }
                return Map.copyOf(map);
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> commitTrade(
            UUID instanceId,
            UUID templateId,
            UUID offerId,
            UUID playerUuid,
            String playerName,
            int quantity,
            double moneySpent,
            int pointsSpent,
            double demandIncrement,
            long nowMillis
    ) {
        return db.inTransactionAsync(conn -> {
            String iid = instanceId.toString();
            String tid = templateId.toString();
            String oid = offerId.toString();
            String pid = playerUuid.toString();

            incrementStock(conn, iid, oid, quantity, demandIncrement, nowMillis);
            incrementUsage(conn, tid, ALL_OFFERS_KEY, GLOBAL_KEY, quantity, nowMillis);
            incrementUsage(conn, tid, ALL_OFFERS_KEY, pid, quantity, nowMillis);
            incrementUsage(conn, tid, oid, pid, quantity, nowMillis);

            String ledgerSql = "INSERT INTO " + TraderSchema.TRADE_LEDGER
                    + " (tx_id, instance_id, template_id, offer_id, player_uuid, player_name, "
                    + "quantity, money_spent, points_spent, traded_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(ledgerSql)) {
                ps.setString(1, UUID.randomUUID().toString());
                ps.setString(2, iid);
                ps.setString(3, tid);
                ps.setString(4, oid);
                ps.setString(5, pid);
                ps.setString(6, playerName.length() > 32 ? playerName.substring(0, 32) : playerName);
                ps.setInt(7, quantity);
                ps.setDouble(8, moneySpent);
                ps.setInt(9, pointsSpent);
                ps.setLong(10, nowMillis);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void executeUnderLock(String lockKey, Runnable action) {
        ReentrantLock lock = locks.computeIfAbsent(lockKey, k -> new ReentrantLock());
        lock.lock();
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }

    public CompletableFuture<Void> resetInstanceStock(UUID instanceId) {
        return db.runAsync(() -> {
            String sql = "DELETE FROM " + TraderSchema.INSTANCE_STOCK + " WHERE instance_id = ?";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, instanceId.toString());
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> clearTemplateUsage(UUID templateId) {
        return db.runAsync(() -> {
            String sql = "DELETE FROM " + TraderSchema.PLAYER_USAGE + " WHERE scope_id = ?";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, templateId.toString());
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> clearGlobalUsage(UUID templateId) {
        return db.runAsync(() -> {
            String sql = "DELETE FROM " + TraderSchema.PLAYER_USAGE + " WHERE scope_id = ? AND player_uuid = ?";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, templateId.toString());
                ps.setString(2, GLOBAL_KEY);
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> clearPlayerUsage(UUID templateId, UUID playerId) {
        return db.runAsync(() -> {
            String sql = "DELETE FROM " + TraderSchema.PLAYER_USAGE + " WHERE scope_id = ? AND player_uuid = ?";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, templateId.toString());
                ps.setString(2, playerId.toString());
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<List<TradeLedgerEntry>> fetchPlayerHistory(UUID playerUuid, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int limit = Math.max(1, Math.min(50, pageSize));
        int offset = (safePage - 1) * limit;
        return db.supplyAsync(() -> {
            String sql = "SELECT tx_id, instance_id, template_id, offer_id, player_uuid, player_name, "
                    + "quantity, money_spent, points_spent, traded_at FROM " + TraderSchema.TRADE_LEDGER
                    + " WHERE player_uuid = ? ORDER BY traded_at DESC LIMIT ? OFFSET ?";
            List<TradeLedgerEntry> list = new ArrayList<>();
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setInt(2, limit);
                ps.setInt(3, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapLedger(rs));
                    }
                }
                return List.copyOf(list);
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    private static TradeLedgerEntry mapLedger(ResultSet rs) throws SQLException {
        return new TradeLedgerEntry(
                DbRows.uuid(rs, "tx_id"),
                DbRows.uuid(rs, "instance_id"),
                DbRows.uuid(rs, "template_id"),
                DbRows.uuid(rs, "offer_id"),
                DbRows.uuid(rs, "player_uuid"),
                DbRows.str(rs, "player_name"),
                DbRows.intVal(rs, "quantity"),
                DbRows.doubleVal(rs, "money_spent"),
                DbRows.intVal(rs, "points_spent"),
                DbRows.longVal(rs, "traded_at")
        );
    }

    private static void incrementStock(Connection conn, String iid, String oid,
                                       int qty, double demandInc, long now) throws SQLException {
        int used = 0;
        double demand = 0.0;
        String selectSql = "SELECT global_used, current_demand FROM " + TraderSchema.INSTANCE_STOCK
                + " WHERE instance_id = ? AND offer_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, iid);
            ps.setString(2, oid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    used = DbRows.intVal(rs, "global_used");
                    demand = DbRows.doubleVal(rs, "current_demand");
                }
            }
        }
        int nextUsed = Math.min(Integer.MAX_VALUE - qty, used) + qty;
        double nextDemand = demand + demandInc * qty;
        String upsertSql = "INSERT INTO " + TraderSchema.INSTANCE_STOCK
                + " (instance_id, offer_id, global_used, current_demand, last_traded_at) "
                + "VALUES (?, ?, ?, ?, ?) "
                + "ON CONFLICT(instance_id, offer_id) DO UPDATE SET "
                + "global_used = excluded.global_used, "
                + "current_demand = excluded.current_demand, "
                + "last_traded_at = excluded.last_traded_at";
        try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
            ps.setString(1, iid);
            ps.setString(2, oid);
            ps.setInt(3, nextUsed);
            ps.setDouble(4, nextDemand);
            ps.setLong(5, now);
            ps.executeUpdate();
        }
    }

    private static void incrementUsage(Connection conn, String scopeId, String offerId,
                                       String playerUuid, int qty, long now) throws SQLException {
        int used = 0;
        String selectSql = "SELECT uses FROM " + TraderSchema.PLAYER_USAGE
                + " WHERE scope_id = ? AND offer_id = ? AND player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, scopeId);
            ps.setString(2, offerId);
            ps.setString(3, playerUuid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    used = DbRows.intVal(rs, "uses");
                }
            }
        }
        int next = used > Integer.MAX_VALUE - qty ? Integer.MAX_VALUE : used + qty;
        String upsertSql = "INSERT INTO " + TraderSchema.PLAYER_USAGE
                + " (scope_id, offer_id, player_uuid, uses, last_trade_at) "
                + "VALUES (?, ?, ?, ?, ?) "
                + "ON CONFLICT(scope_id, offer_id, player_uuid) DO UPDATE SET "
                + "uses = excluded.uses, "
                + "last_trade_at = excluded.last_trade_at";
        try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
            ps.setString(1, scopeId);
            ps.setString(2, offerId);
            ps.setString(3, playerUuid);
            ps.setInt(4, next);
            ps.setLong(5, now);
            ps.executeUpdate();
        }
    }

    public record StockKey(UUID instanceId, UUID offerId) {}
    public record UsageKey(String scopeId, String offerId, String playerUuid) {}
    public record UsageRecord(int uses, long lastTradeAt) {}
}
