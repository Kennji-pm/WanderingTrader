package org.kennji.wanderingtrader.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public record SpawnRules(
        List<String> worldWhitelist,
        Map<String, Double> biomeWeights,
        TimeWindow timeWindow,
        WeatherCondition weatherCondition,
        int minY,
        int maxY,
        int minOnlinePlayers,
        int maxPerTemplate
) {
    public enum TimeWindow {
        ANY, DAY, NIGHT, DAWN, DUSK;

        public boolean matchesWorldTime(long ticks) {
            long time = ((ticks % 24_000L) + 24_000L) % 24_000L;
            return switch (this) {
                case ANY -> true;
                case DAY -> time < 12_000L;
                case NIGHT -> time >= 13_000L && time < 23_000L;
                case DAWN -> time >= 22_500L || time < 1_500L;
                case DUSK -> time >= 11_500L && time < 13_500L;
            };
        }

        public static TimeWindow parse(String raw, TimeWindow fallback) {
            if (raw == null || raw.isBlank()) return fallback;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
    }

    public enum WeatherCondition {
        ANY, CLEAR, RAIN, THUNDER;

        public boolean matches(boolean storm, boolean thundering) {
            return switch (this) {
                case ANY -> true;
                case CLEAR -> !storm && !thundering;
                case RAIN -> storm && !thundering;
                case THUNDER -> thundering;
            };
        }

        public static WeatherCondition parse(String raw, WeatherCondition fallback) {
            if (raw == null || raw.isBlank()) return fallback;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
    }

    public SpawnRules {
        worldWhitelist = worldWhitelist == null ? List.of() : List.copyOf(worldWhitelist);
        Map<String, Double> cleanBiomes = new LinkedHashMap<>();
        if (biomeWeights != null) {
            for (Map.Entry<String, Double> e : biomeWeights.entrySet()) {
                if (e.getKey() == null || e.getValue() == null || !Double.isFinite(e.getValue()) || e.getValue() < 0.0) {
                    continue;
                }
                cleanBiomes.put(e.getKey().trim().toUpperCase(Locale.ROOT), e.getValue());
            }
        }
        biomeWeights = Map.copyOf(cleanBiomes);
        timeWindow = Objects.requireNonNullElse(timeWindow, TimeWindow.ANY);
        weatherCondition = Objects.requireNonNullElse(weatherCondition, WeatherCondition.ANY);
        minY = Math.max(-64, Math.min(319, minY));
        maxY = Math.max(minY, Math.min(320, maxY));
        minOnlinePlayers = Math.max(0, minOnlinePlayers);
        maxPerTemplate = Math.max(0, maxPerTemplate);
    }

    public static SpawnRules defaults() {
        return new SpawnRules(List.of(), Map.of(), TimeWindow.ANY, WeatherCondition.ANY, -64, 320, 0, 0);
    }
}
