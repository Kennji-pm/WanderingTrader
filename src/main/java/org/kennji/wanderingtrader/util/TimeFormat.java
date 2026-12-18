package org.kennji.wanderingtrader.util;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class TimeFormat {
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private TimeFormat() {}

    public static String countdown(long targetEpochMillis, long nowMillis) {
        return countdown(targetEpochMillis, nowMillis, "Permanent");
    }

    public static String countdown(long targetEpochMillis, long nowMillis, String permanentLabel) {
        if (targetEpochMillis <= 0L) {
            return permanentLabel;
        }
        long remainingSec = Math.max(0L, (targetEpochMillis - nowMillis) / 1000L);
        return durationSeconds(remainingSec);
    }

    public static String durationSeconds(long totalSeconds) {
        long safe = Math.max(0L, totalSeconds);
        long days = safe / 86_400L;
        long hours = (safe % 86_400L) / 3600L;
        long minutes = (safe % 3600L) / 60L;
        long seconds = safe % 60L;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + seconds + "s";
        return seconds + "s";
    }

    public static Duration parseDuration(String raw, Duration fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String v = raw.trim().toLowerCase(Locale.ROOT);
        try {
            if (v.matches("\\d+")) return Duration.ofSeconds(Long.parseLong(v));
            if (v.matches("\\d+s")) return Duration.ofSeconds(Long.parseLong(v.substring(0, v.length() - 1)));
            if (v.matches("\\d+m")) return Duration.ofMinutes(Long.parseLong(v.substring(0, v.length() - 1)));
            if (v.matches("\\d+h")) return Duration.ofHours(Long.parseLong(v.substring(0, v.length() - 1)));
            if (v.matches("\\d+d")) return Duration.ofDays(Long.parseLong(v.substring(0, v.length() - 1)));
            return Duration.parse(raw);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    public static LocalTime parseDailyTime(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalTime.parse(raw.trim(), HH_MM);
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
