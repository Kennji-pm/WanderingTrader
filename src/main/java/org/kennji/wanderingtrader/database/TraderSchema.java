package org.kennji.wanderingtrader.database;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class TraderSchema {
    public static final String TEMPLATES = "wt_templates";
    public static final String OFFERS = "wt_offers";
    public static final String INSTANCES = "wt_instances";
    public static final String INSTANCE_STOCK = "wt_instance_stock";
    public static final String PLAYER_USAGE = "wt_player_usage";
    public static final String SCHEDULES = "wt_schedules";
    public static final String TRADE_LEDGER = "wt_trade_ledger";

    private TraderSchema() {}

    public static void init(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_templates (
                        id VARCHAR(36) NOT NULL PRIMARY KEY,
                        slug VARCHAR(64) NOT NULL UNIQUE,
                        display_name VARCHAR(256) NOT NULL,
                        rarity VARCHAR(16) NOT NULL,
                        trade_mode VARCHAR(24) NOT NULL,
                        behavior_profile VARCHAR(24) NOT NULL,
                        offer_pool_mode VARCHAR(24) NOT NULL,
                        offer_pool_size INT NOT NULL,
                        ai_enabled BOOLEAN NOT NULL,
                        wander_radius INT NOT NULL,
                        escort_llamas BOOLEAN NOT NULL,
                        broadcast_on_spawn BOOLEAN NOT NULL,
                        random_spawn_enabled BOOLEAN NOT NULL,
                        random_interval_seconds INT NOT NULL,
                        random_chance DOUBLE NOT NULL,
                        lifetime_minutes INT NOT NULL,
                        restock_interval_minutes INT NOT NULL,
                        global_max_trades INT NOT NULL,
                        player_max_trades INT NOT NULL,
                        experience_per_trade INT NOT NULL,
                        dynamic_pricing_enabled BOOLEAN NOT NULL,
                        spawn_rules_json TEXT NOT NULL,
                        visual_profile_json TEXT NOT NULL,
                        waypoints_json TEXT NOT NULL,
                        revision BIGINT NOT NULL,
                        created_at BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_templates_updated ON wt_templates(updated_at)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_offers (
                        offer_id VARCHAR(36) NOT NULL PRIMARY KEY,
                        template_id VARCHAR(36) NOT NULL,
                        offer_index INT NOT NULL,
                        ingredient_one BLOB,
                        ingredient_two BLOB,
                        result BLOB NOT NULL,
                        core_item_result VARCHAR(128),
                        cost_money DOUBLE NOT NULL,
                        currency_id VARCHAR(64),
                        cost_points INT NOT NULL,
                        weight DOUBLE NOT NULL,
                        max_uses INT NOT NULL,
                        player_max_uses INT NOT NULL,
                        cooldown_seconds INT NOT NULL,
                        experience_reward BOOLEAN NOT NULL,
                        price_multiplier DOUBLE NOT NULL,
                        min_price_factor DOUBLE NOT NULL,
                        max_price_factor DOUBLE NOT NULL,
                        required_permission VARCHAR(128),
                        commands_json TEXT
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_offers_template ON wt_offers(template_id, offer_index)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_instances (
                        entity_id VARCHAR(36) NOT NULL PRIMARY KEY,
                        template_id VARCHAR(36) NOT NULL,
                        world_name VARCHAR(256) NOT NULL,
                        x DOUBLE NOT NULL,
                        y DOUBLE NOT NULL,
                        z DOUBLE NOT NULL,
                        anchor_x DOUBLE NOT NULL,
                        anchor_y DOUBLE NOT NULL,
                        anchor_z DOUBLE NOT NULL,
                        spawn_source VARCHAR(16) NOT NULL,
                        active_offer_ids_json TEXT NOT NULL,
                        spawned_at BIGINT NOT NULL,
                        despawn_at BIGINT NOT NULL,
                        next_restock_at BIGINT NOT NULL,
                        warning_sent BOOLEAN NOT NULL,
                        state VARCHAR(16) NOT NULL
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_instances_template ON wt_instances(template_id)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_instances_world ON wt_instances(world_name)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_instance_stock (
                        instance_id VARCHAR(36) NOT NULL,
                        offer_id VARCHAR(36) NOT NULL,
                        global_used INT NOT NULL,
                        current_demand DOUBLE NOT NULL,
                        last_traded_at BIGINT NOT NULL,
                        PRIMARY KEY (instance_id, offer_id)
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_stock_instance ON wt_instance_stock(instance_id)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_player_usage (
                        scope_id VARCHAR(36) NOT NULL,
                        offer_id VARCHAR(36) NOT NULL,
                        player_uuid VARCHAR(36) NOT NULL,
                        uses INT NOT NULL,
                        last_trade_at BIGINT NOT NULL,
                        PRIMARY KEY (scope_id, offer_id, player_uuid)
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_usage_scope ON wt_player_usage(scope_id)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_usage_player ON wt_player_usage(player_uuid)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_schedules (
                        schedule_id VARCHAR(64) NOT NULL PRIMARY KEY,
                        template_id VARCHAR(36),
                        template_slug VARCHAR(64) NOT NULL,
                        schedule_type VARCHAR(16) NOT NULL,
                        expression VARCHAR(64) NOT NULL,
                        world_name VARCHAR(128),
                        min_online_players INT NOT NULL,
                        max_active INT NOT NULL,
                        enabled BOOLEAN NOT NULL,
                        last_run_at BIGINT NOT NULL
                    )""");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS wt_trade_ledger (
                        tx_id VARCHAR(36) NOT NULL PRIMARY KEY,
                        instance_id VARCHAR(36) NOT NULL,
                        template_id VARCHAR(36) NOT NULL,
                        offer_id VARCHAR(36) NOT NULL,
                        player_uuid VARCHAR(36) NOT NULL,
                        player_name VARCHAR(32) NOT NULL,
                        quantity INT NOT NULL,
                        money_spent DOUBLE NOT NULL,
                        points_spent INT NOT NULL,
                        traded_at BIGINT NOT NULL
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_ledger_player ON wt_trade_ledger(player_uuid, traded_at)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_wt_ledger_template ON wt_trade_ledger(template_id, traded_at)");
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to initialize database schema", ex);
        }
    }
}
