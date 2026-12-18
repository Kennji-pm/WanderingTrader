package org.kennji.wanderingtrader.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.SpawnRules;
import org.kennji.wanderingtrader.model.VisualProfile;
import org.kennji.wanderingtrader.model.WaypointNode;

import java.lang.reflect.Type;
import java.util.List;
import java.util.UUID;

public final class JsonCodec {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Type STRING_LIST = new TypeToken<List<String>>() {}.getType();
    private static final Type WAYPOINT_LIST = new TypeToken<List<WaypointNode>>() {}.getType();

    private JsonCodec() {}

    public static String encodeSpawnRules(SpawnRules rules) {
        return GSON.toJson(rules == null ? SpawnRules.defaults() : rules);
    }

    public static SpawnRules decodeSpawnRules(String json) {
        if (json == null || json.isBlank()) return SpawnRules.defaults();
        SpawnRules parsed = GSON.fromJson(json, SpawnRules.class);
        return parsed == null ? SpawnRules.defaults() : parsed;
    }

    public static String encodeVisualProfile(VisualProfile visual) {
        return GSON.toJson(visual == null ? VisualProfile.defaultsFor(RarityTier.COMMON) : visual);
    }

    public static VisualProfile decodeVisualProfile(String json, RarityTier rarity) {
        if (json == null || json.isBlank()) return VisualProfile.defaultsFor(rarity);
        VisualProfile parsed = GSON.fromJson(json, VisualProfile.class);
        return parsed == null ? VisualProfile.defaultsFor(rarity) : parsed;
    }

    public static String encodeWaypoints(List<WaypointNode> nodes) {
        return GSON.toJson(nodes == null ? List.of() : nodes);
    }

    public static List<WaypointNode> decodeWaypoints(String json) {
        if (json == null || json.isBlank()) return List.of();
        List<WaypointNode> parsed = GSON.fromJson(json, WAYPOINT_LIST);
        return parsed == null ? List.of() : List.copyOf(parsed);
    }

    public static String encodeStringList(List<String> values) {
        return GSON.toJson(values == null ? List.of() : values);
    }

    public static List<String> decodeStringList(String json) {
        if (json == null || json.isBlank()) return List.of();
        List<String> parsed = GSON.fromJson(json, STRING_LIST);
        return parsed == null ? List.of() : List.copyOf(parsed);
    }

    public static String encodeUuidList(List<UUID> ids) {
        List<String> raw = ids == null ? List.of() : ids.stream().map(UUID::toString).toList();
        return GSON.toJson(raw);
    }

    public static List<UUID> decodeUuidList(String json) {
        if (json == null || json.isBlank()) return List.of();
        List<String> raw = decodeStringList(json);
        return raw.stream().map(UUID::fromString).toList();
    }
}
