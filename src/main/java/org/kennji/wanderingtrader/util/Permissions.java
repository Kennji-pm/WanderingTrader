package org.kennji.wanderingtrader.util;

import org.bukkit.Bukkit;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Permissions {
    public static final String ROOT = "wanderingtrader.*";
    public static final String ADMIN = "wanderingtrader.admin";
    public static final String USE = "wanderingtrader.use";
    public static final String TRADE = "wanderingtrader.trade";
    public static final String BROWSE = "wanderingtrader.browse";
    public static final String RADAR = "wanderingtrader.radar";
    public static final String HISTORY = "wanderingtrader.history";

    public static final String CREATE = "wanderingtrader.create";
    public static final String SPAWN = "wanderingtrader.spawn";
    public static final String EDIT = "wanderingtrader.edit";
    public static final String REMOVE = "wanderingtrader.remove";
    public static final String TELEPORT = "wanderingtrader.teleport";
    public static final String USAGE = "wanderingtrader.usage";
    public static final String RESET_USAGE = USAGE;
    public static final String SCHEDULE = "wanderingtrader.schedule";
    public static final String RESTOCK = "wanderingtrader.restock";
    public static final String IMPORT_EXPORT = "wanderingtrader.importexport";
    public static final String RELOAD = "wanderingtrader.reload";

    private Permissions() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static void register() {
        PluginManager pm = Bukkit.getPluginManager();
        registerPermission(pm, USE, "Access player commands for WanderingTrader", PermissionDefault.TRUE, Map.of());
        registerPermission(pm, TRADE, "Trade with custom wandering traders", PermissionDefault.TRUE, Map.of());
        registerPermission(pm, BROWSE, "Open the active wandering traders list", PermissionDefault.TRUE, Map.of());
        registerPermission(pm, RADAR, "Use the radar tracker to locate wandering traders", PermissionDefault.TRUE, Map.of());
        registerPermission(pm, HISTORY, "View personal wandering trader trade history", PermissionDefault.TRUE, Map.of());

        registerPermission(pm, CREATE, "Create wandering trader templates", PermissionDefault.OP, Map.of());
        registerPermission(pm, SPAWN, "Spawn wandering traders", PermissionDefault.OP, Map.of());
        registerPermission(pm, EDIT, "Edit wandering trader templates and offers", PermissionDefault.OP, Map.of());
        registerPermission(pm, REMOVE, "Delete wandering trader templates or instances", PermissionDefault.OP, Map.of());
        registerPermission(pm, TELEPORT, "Teleport to wandering traders", PermissionDefault.OP, Map.of());
        registerPermission(pm, USAGE, "View and reset trade usage counters", PermissionDefault.OP, Map.of());
        registerPermission(pm, SCHEDULE, "Manage spawn schedules and waves", PermissionDefault.OP, Map.of());
        registerPermission(pm, RESTOCK, "Restock wandering trader inventories", PermissionDefault.OP, Map.of());
        registerPermission(pm, IMPORT_EXPORT, "Import and export wandering trader YAML configs", PermissionDefault.OP, Map.of());
        registerPermission(pm, RELOAD, "Reload WanderingTrader configuration", PermissionDefault.OP, Map.of());

        Map<String, Boolean> adminChildren = children(
                USE, TRADE, BROWSE, RADAR, HISTORY,
                CREATE, SPAWN, EDIT, REMOVE, TELEPORT, USAGE, SCHEDULE, RESTOCK, IMPORT_EXPORT, RELOAD
        );
        registerPermission(pm, ADMIN, "Full administrative permissions for WanderingTrader", PermissionDefault.OP, adminChildren);

        Map<String, Boolean> rootChildren = new LinkedHashMap<>(adminChildren);
        rootChildren.put(ADMIN, true);
        registerPermission(pm, ROOT, "Wildcard permission for WanderingTrader", PermissionDefault.OP, rootChildren);
    }

    private static void registerPermission(PluginManager pm, String node, String description,
                                           PermissionDefault def, Map<String, Boolean> children) {
        if (pm.getPermission(node) != null) {
            return;
        }
        pm.addPermission(new Permission(node, description, def, children));
    }

    private static Map<String, Boolean> children(String... nodes) {
        Map<String, Boolean> result = new LinkedHashMap<>();
        for (String node : nodes) {
            result.put(node, true);
        }
        return Map.copyOf(result);
    }
}
