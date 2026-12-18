package org.kennji.wanderingtrader.database;

import org.kennji.wanderingtrader.model.TraderSchedule;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class ScheduleRepository {
    private final DatabaseManager db;

    public ScheduleRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    public CompletableFuture<List<TraderSchedule>> loadSchedules() {
        return db.supplyAsync(() -> {
            String sql = "SELECT schedule_id, template_id, template_slug, schedule_type, expression, "
                    + "world_name, min_online_players, max_active, enabled, last_run_at FROM "
                    + TraderSchema.SCHEDULES;
            List<TraderSchedule> out = new ArrayList<>();
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new TraderSchedule(
                            DbRows.str(rs, "schedule_id"),
                            DbRows.nullableUuid(rs, "template_id"),
                            DbRows.str(rs, "template_slug"),
                            TraderSchedule.ScheduleType.parse(DbRows.str(rs, "schedule_type"), TraderSchedule.ScheduleType.INTERVAL),
                            DbRows.str(rs, "expression"),
                            DbRows.nullableStr(rs, "world_name"),
                            DbRows.intVal(rs, "min_online_players"),
                            DbRows.intVal(rs, "max_active"),
                            DbRows.boolVal(rs, "enabled"),
                            DbRows.longVal(rs, "last_run_at")
                    ));
                }
                return List.copyOf(out);
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> upsert(TraderSchedule s) {
        return db.runAsync(() -> {
            String sql = "INSERT INTO " + TraderSchema.SCHEDULES
                    + " (schedule_id, template_id, template_slug, schedule_type, expression, world_name, "
                    + "min_online_players, max_active, enabled, last_run_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(schedule_id) DO UPDATE SET "
                    + "template_id = excluded.template_id, "
                    + "template_slug = excluded.template_slug, "
                    + "schedule_type = excluded.schedule_type, "
                    + "expression = excluded.expression, "
                    + "world_name = excluded.world_name, "
                    + "min_online_players = excluded.min_online_players, "
                    + "max_active = excluded.max_active, "
                    + "enabled = excluded.enabled, "
                    + "last_run_at = excluded.last_run_at";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, s.scheduleId());
                if (s.templateId() == null) {
                    ps.setNull(2, Types.VARCHAR);
                } else {
                    ps.setString(2, s.templateId().toString());
                }
                ps.setString(3, s.templateSlug());
                ps.setString(4, s.scheduleType().name());
                ps.setString(5, s.expression());
                if (s.worldName() == null) {
                    ps.setNull(6, Types.VARCHAR);
                } else {
                    ps.setString(6, s.worldName());
                }
                ps.setInt(7, s.minOnlinePlayers());
                ps.setInt(8, s.maxActiveFromSchedule());
                ps.setBoolean(9, s.enabled());
                ps.setLong(10, s.lastRunAt());
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    public CompletableFuture<Void> delete(String scheduleId) {
        return db.runAsync(() -> {
            String sql = "DELETE FROM " + TraderSchema.SCHEDULES + " WHERE schedule_id = ?";
            try (Connection conn = db.getDataSource().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, scheduleId);
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        });
    }
}
