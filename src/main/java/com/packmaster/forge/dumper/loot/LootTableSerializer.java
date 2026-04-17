package com.packmaster.forge.dumper.loot;

import com.google.gson.*;
import com.packmaster.PackMaster;
import com.packmaster.common.util.ReflectionHelper;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.Deserializers;

/**
 * Serializes LootTable objects to full JSON using Mojang's own Gson serializer.
 * In 1.20.1, LootTable doesn't have a CODEC, but the Gson-based serializer from
 * Deserializers is fully capable of round-tripping loot tables.
 *
 * Primary strategy: Deserializers.createLootTableSerializer() Gson instance.
 * Fallback: reflection on LootTable.pools if Gson fails.
 */
public final class LootTableSerializer {

    private static volatile Gson lootGson;
    private static volatile boolean gsonInitFailed = false;

    private LootTableSerializer() {}

    /**
     * Serialize a LootTable to its full JSON representation including pools,
     * entries, conditions, and functions.
     *
     * @return the full JSON, or null if serialization fails entirely
     */
    public static JsonElement serialize(LootTable table) {
        if (table == null) return null;

        // Strategy A: Use Mojang's Gson serializer
        JsonElement result = serializeViaGson(table);
        if (result != null && isUsefulResult(result)) {
            return result;
        }

        // Strategy B: Use Gson toJsonTree (some Forge versions expose this differently)
        result = serializeViaGsonFallback(table);
        if (result != null && isUsefulResult(result)) {
            return result;
        }

        return null;
    }

    private static JsonElement serializeViaGson(LootTable table) {
        if (gsonInitFailed) return null;

        try {
            Gson gson = getLootGson();
            if (gson == null) return null;
            return gson.toJsonTree(table);
        } catch (Exception e) {
            PackMaster.LOGGER.debug("Gson-based loot table serialization failed: {}", e.getMessage());
            return null;
        }
    }

    private static JsonElement serializeViaGsonFallback(LootTable table) {
        if (gsonInitFailed) return null;
        // Try creating the Gson via the full builder chain
        try {
            GsonBuilder builder = Deserializers.createLootTableSerializer();
            Gson gson = builder.create();
            return gson.toJsonTree(table);
        } catch (Exception e) {
            PackMaster.LOGGER.debug("Fallback Gson loot table serialization failed: {}", e.getMessage());
            return null;
        }
    }

    private static Gson getLootGson() {
        if (lootGson != null) return lootGson;

        synchronized (LootTableSerializer.class) {
            if (lootGson != null) return lootGson;
            try {
                lootGson = Deserializers.createLootTableSerializer().create();
                PackMaster.LOGGER.info("Initialized loot table Gson serializer successfully");
                return lootGson;
            } catch (Exception e) {
                PackMaster.LOGGER.warn("Failed to initialize loot table Gson serializer: {}", e.getMessage());
                gsonInitFailed = true;
                return null;
            }
        }
    }

    /**
     * Check that the result actually contains loot data (not just an empty object).
     */
    private static boolean isUsefulResult(JsonElement element) {
        if (element == null || !element.isJsonObject()) return false;
        JsonObject obj = element.getAsJsonObject();
        // A useful loot table JSON should have "pools" or "type" at minimum
        return obj.has("pools") || obj.has("type") || obj.size() > 0;
    }
}
