package org.kennji.wanderingtrader.config;

import org.bukkit.configuration.ConfigurationSection;
import org.kennji.wanderingtrader.model.TraderSchedule;

import java.util.ArrayList;
import java.util.List;

public final class ScheduleConfigLoader {
    private ScheduleConfigLoader() {}

    public static List<TraderSchedule> load(ConfigurationSection handle) {
        if (handle == null) return List.of();
        List<TraderSchedule> out = new ArrayList<>();
        ConfigurationSection root = handle.getConfigurationSection("schedules");
        if (root == null) return List.of();
        for (String id : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(id);
            if (sec == null) continue;
            String slug = sec.getString("template", "").trim();
            if (slug.isEmpty()) continue;
            out.add(new TraderSchedule(
                    id,
                    null,
                    slug,
                    TraderSchedule.ScheduleType.parse(sec.getString("type", "INTERVAL"), TraderSchedule.ScheduleType.INTERVAL),
                    sec.getString("expression", "1800s"),
                    sec.getString("world", null),
                    sec.getInt("min-online-players", 0),
                    sec.getInt("max-active", 1),
                    sec.getBoolean("enabled", true),
                    0L
            ));
        }
        return List.copyOf(out);
    }
}
