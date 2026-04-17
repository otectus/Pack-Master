package com.packmaster.forge.dumper.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

/**
 * Dumps worldgen data: configured features, placed features, and structures.
 */
public class WorldgenDumper implements DatasetDumper {

    private final WorldgenType type;

    public enum WorldgenType {
        CONFIGURED_FEATURES("worldgen/configured_features", "Configured worldgen features",
                Registries.CONFIGURED_FEATURE),
        PLACED_FEATURES("worldgen/placed_features", "Placed worldgen features",
                Registries.PLACED_FEATURE),
        STRUCTURES("worldgen/structures", "Registered structures with placement settings",
                Registries.STRUCTURE);

        final String datasetId;
        final String description;
        final ResourceKey<? extends Registry<?>> registryKey;

        WorldgenType(String id, String desc, ResourceKey<? extends Registry<?>> key) {
            this.datasetId = id;
            this.description = desc;
            this.registryKey = key;
        }
    }

    public WorldgenDumper(WorldgenType type) {
        this.type = type;
    }

    @Override
    public String getDatasetId() { return type.datasetId; }

    @Override
    public String getDescription() { return type.description; }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains");
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
    public boolean isMainThreadOnly() { return true; }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        if (server == null) {
            return new DumpResult(getDatasetId(), 0, 0, 0, 0, outputDir, errors);
        }

        JsonArray indexEntries = new JsonArray();

        try {
            Registry<?> registry = server.registryAccess().registryOrThrow(
                    (ResourceKey) type.registryKey);

            List<Map.Entry<ResourceLocation, ?>> sorted = new ArrayList<>();
            registry.entrySet().forEach(entry ->
                    sorted.add(Map.entry(entry.getKey().location(), entry.getValue())));
            sorted.sort(Comparator.comparing(e -> e.getKey().toString()));

            for (var entry : sorted) {
                ResourceLocation id = entry.getKey();
                Object value = entry.getValue();

                if (!filter.matchesResourceLocation(id)) continue;

                totalEntries++;

                if (dryRun) {
                    JsonObject ie = new JsonObject();
                    ie.addProperty("id", id.toString());
                    indexEntries.add(ie);
                    continue;
                }

                try {
                    JsonObject json = new JsonObject();
                    json.addProperty("id", id.toString());
                    json.addProperty("namespace", id.getNamespace());
                    json.addProperty("path", id.getPath());
                    json.addProperty("object_class", value.getClass().getName());

                    // Try codec serialization
                    Codec codec = getCodec();
                    if (codec != null) {
                        try {
                            var encodeResult = codec.encodeStart(JsonOps.INSTANCE, value);
                            JsonElement raw = (JsonElement) encodeResult.result().orElse(null);
                            if (raw != null) {
                                json.add("raw_data", raw);
                            }
                        } catch (Exception e) {
                            json.addProperty("raw_data_error", e.getMessage());
                        }
                    }

                    JsonObject meta = new JsonObject();
                    meta.addProperty("dump_timestamp", runTimestamp);
                    json.add("packmaster_meta", meta);

                    String content = StableJson.toStableJson(json, pretty);
                    Path filePath = outputDir.resolve(PathSanitizer.sanitize(id.getNamespace()))
                            .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                    AtomicFileWriter.write(filePath, content);
                    writtenFiles++;

                    JsonObject ie = new JsonObject();
                    ie.addProperty("id", id.toString());
                    ie.addProperty("namespace", id.getNamespace());
                    indexEntries.add(ie);

                } catch (Exception e) {
                    PackMaster.LOGGER.error("Failed to dump {}: {}", type.datasetId, id, e);
                    errors.add(new DumpResult.DumpError(id.toString(), e.getMessage(), e.getClass().getSimpleName()));
                }
            }
        } catch (Exception e) {
            PackMaster.LOGGER.error("Failed to access registry for {}", type.datasetId, e);
        }

        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);
                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write worldgen index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write worldgen errors", e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }

    private void writeErrors(Path outputDir, List<DumpResult.DumpError> errors, boolean pretty) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("total_errors", errors.size());
        JsonArray arr = new JsonArray();
        errors.forEach(err -> {
            JsonObject o = new JsonObject();
            o.addProperty("id", err.getEntryId());
            o.addProperty("error", err.getMessage());
            o.addProperty("exception_type", err.getExceptionType());
            arr.add(o);
        });
        root.add("errors", arr);
        AtomicFileWriter.write(outputDir.resolve("errors.json"), StableJson.toStableJson(root, pretty));
    }

    @SuppressWarnings("rawtypes")
    private Codec getCodec() {
        switch (type) {
            case CONFIGURED_FEATURES: return ConfiguredFeature.DIRECT_CODEC;
            case PLACED_FEATURES: return PlacedFeature.DIRECT_CODEC;
            case STRUCTURES: return Structure.DIRECT_CODEC;
            default: return null;
        }
    }
}
