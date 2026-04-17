package com.packmaster.common.dump;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.util.HashUtil;
import com.packmaster.common.util.StableJson;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.forgespi.language.IModInfo;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates a stable pack_id from modlist + MC version + Forge version.
 */
public final class PackIdGenerator {

    private PackIdGenerator() {}

    public static String generate() {
        JsonObject canonical = new JsonObject();
        canonical.addProperty("mc_version", getMinecraftVersion());
        canonical.addProperty("forge_version", getForgeVersion());

        JsonArray mods = new JsonArray();
        getModList().stream()
                .sorted(Comparator.comparing(e -> e.modId))
                .forEach(entry -> {
                    JsonObject mod = new JsonObject();
                    mod.addProperty("modid", entry.modId);
                    mod.addProperty("version", entry.version);
                    mods.add(mod);
                });
        canonical.add("mods", mods);

        String json = StableJson.toStableJson(canonical, false);
        String fullHash = HashUtil.sha256(json);
        // Use first 12 chars for a readable but unique pack_id
        return fullHash.substring(0, 12);
    }

    public static String getMinecraftVersion() {
        return FMLLoader.versionInfo().mcVersion();
    }

    public static String getForgeVersion() {
        return FMLLoader.versionInfo().forgeVersion();
    }

    private static volatile String cachedPackMasterVersion;

    /**
     * Returns Pack Master's own version, sourced from its mod container.
     * Falls back to "unknown" before ModList is populated.
     */
    public static String getPackMasterVersion() {
        String v = cachedPackMasterVersion;
        if (v != null) return v;
        try {
            v = ModList.get().getModContainerById("packmaster")
                    .map(c -> c.getModInfo().getVersion().toString())
                    .orElse("unknown");
        } catch (Exception e) {
            v = "unknown";
        }
        cachedPackMasterVersion = v;
        return v;
    }

    public static List<ModEntry> getModList() {
        return ModList.get().getMods().stream()
                .map(info -> new ModEntry(info.getModId(), info.getVersion().toString()))
                .collect(Collectors.toList());
    }

    public static JsonArray getModListJson() {
        JsonArray arr = new JsonArray();
        getModList().stream()
                .sorted(Comparator.comparing(e -> e.modId))
                .forEach(entry -> {
                    JsonObject mod = new JsonObject();
                    mod.addProperty("modid", entry.modId);
                    mod.addProperty("version", entry.version);
                    arr.add(mod);
                });
        return arr;
    }

    public static class ModEntry {
        public final String modId;
        public final String version;

        public ModEntry(String modId, String version) {
            this.modId = modId;
            this.version = version;
        }
    }
}
