package org.kennji.wanderingtrader.model;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public record TraderSchedule(
        String scheduleId,
        UUID templateId,
        String templateSlug,
        ScheduleType scheduleType,
        String expression,
        String worldName,
        int minOnlinePlayers,
        int maxActiveFromSchedule,
        boolean enabled,
        long lastRunAt
) {
    public enum ScheduleType {
        INTERVAL,
        DAILY_TIME,
        WAVE;

        public static ScheduleType parse(String raw, ScheduleType fallback) {
            if (raw == null || raw.isBlank()) return fallback;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
    }

    public TraderSchedule {
        scheduleId = Objects.requireNonNull(scheduleId, "scheduleId").trim();
        if (scheduleId.isEmpty() || scheduleId.length() > 64) {
            throw new IllegalArgumentException("Invalid scheduleId");
        }
        scheduleType = Objects.requireNonNullElse(scheduleType, ScheduleType.INTERVAL);
        expression = Objects.requireNonNullElse(expression, "1800s").trim();
        worldName = worldName == null || worldName.isBlank() ? null : worldName.trim();
        minOnlinePlayers = Math.max(0, minOnlinePlayers);
        maxActiveFromSchedule = Math.max(1, maxActiveFromSchedule);
        lastRunAt = Math.max(0L, lastRunAt);
    }

    public TraderSchedule withTemplateId(UUID resolvedId) {
        return new TraderSchedule(scheduleId, resolvedId, templateSlug, scheduleType, expression,
                worldName, minOnlinePlayers, maxActiveFromSchedule, enabled, lastRunAt);
    }

    public TraderSchedule withEnabled(boolean nextEnabled) {
        return new TraderSchedule(scheduleId, templateId, templateSlug, scheduleType, expression,
                worldName, minOnlinePlayers, maxActiveFromSchedule, nextEnabled, lastRunAt);
    }

    public TraderSchedule withLastRunAt(long timestamp) {
        return new TraderSchedule(scheduleId, templateId, templateSlug, scheduleType, expression,
                worldName, minOnlinePlayers, maxActiveFromSchedule, enabled, timestamp);
    }
}
