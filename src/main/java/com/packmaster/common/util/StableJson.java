package com.packmaster.common.util;

import com.google.gson.*;

import java.util.*;

/**
 * Utility for producing stable, deterministic JSON output.
 * Sorts object keys and ensures consistent ordering.
 */
public final class StableJson {

    private static final Gson PRETTY = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Gson COMPACT = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private StableJson() {}

    public static Gson prettyGson() {
        return PRETTY;
    }

    public static Gson compactGson() {
        return COMPACT;
    }

    /**
     * Recursively sort all object keys in a JsonElement for deterministic output.
     */
    public static JsonElement sortKeys(JsonElement element) {
        if (element == null || element.isJsonNull() || element.isJsonPrimitive()) {
            return element;
        }
        if (element.isJsonArray()) {
            JsonArray sorted = new JsonArray();
            for (JsonElement e : element.getAsJsonArray()) {
                sorted.add(sortKeys(e));
            }
            return sorted;
        }
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            JsonObject sorted = new JsonObject();
            List<String> keys = new ArrayList<>(obj.keySet());
            Collections.sort(keys);
            for (String key : keys) {
                sorted.add(key, sortKeys(obj.get(key)));
            }
            return sorted;
        }
        return element;
    }

    /**
     * Serialize to stable JSON string.
     */
    public static String toStableJson(JsonElement element, boolean pretty) {
        JsonElement sorted = sortKeys(element);
        return pretty ? PRETTY.toJson(sorted) : COMPACT.toJson(sorted);
    }
}
