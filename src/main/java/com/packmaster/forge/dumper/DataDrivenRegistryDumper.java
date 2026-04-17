package com.packmaster.forge.dumper;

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
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Generic base for data-driven registries that have a Codec for serialization.
 * Used for damage types, trim patterns, trim materials, banner patterns, etc.
 *
 * @param <T> the registry entry type
 */
public class DataDrivenRegistryDumper<T> implements DatasetDumper {

    private final String datasetId;
    private final String description;
    private final ResourceKey<Registry<T>> registryKey;
    private final Codec<T> codec;

    public DataDrivenRegistryDumper(String datasetId, String description,
                                    ResourceKey<Registry<T>> registryKey, Codec<T> codec) {
        this.datasetId = datasetId;
        this.description = description;
        this.registryKey = registryKey;
        this.codec = codec;
    }

    @Override
    public String getDatasetId() { return datasetId; }

    @Override
    public String getDescription() { return description; }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains");
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
    public boolean isMainThreadOnly() { return true; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        if (server == null) {
            return new DumpResult(datasetId, 0, 0, 0, 0, outputDir, errors);
        }

        Registry<T> registry;
        try {
            registry = server.registryAccess().registryOrThrow(registryKey);
        } catch (Exception e) {
            PackMaster.LOGGER.warn("Registry {} not available: {}", registryKey.location(), e.getMessage());
            return new DumpResult(datasetId, 0, 0, 0, System.currentTimeMillis() - startTime, outputDir, errors);
        }

        JsonArray indexEntries = new JsonArray();

        List<Map.Entry<ResourceLocation, T>> sorted = new ArrayList<>();
        registry.entrySet().forEach(entry ->
                sorted.add(Map.entry(entry.getKey().location(), entry.getValue())));
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (var entry : sorted) {
            ResourceLocation id = entry.getKey();
            T value = entry.getValue();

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
                json.addProperty("entry_class", value.getClass().getName());

                // Codec serialization
                try {
                    JsonElement rawData = codec.encodeStart(JsonOps.INSTANCE, value)
                            .result().orElse(null);
                    if (rawData != null) {
                        json.add("data", rawData);
                    }
                } catch (Exception e) {
                    json.addProperty("data_error", "Codec serialization failed: " + e.getMessage());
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
                PackMaster.LOGGER.error("Failed to dump {}: {}", datasetId, id, e);
                errors.add(new DumpResult.DumpError(id.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", datasetId);
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);

                Map<String, Integer> nsCounts = new LinkedHashMap<>();
                for (var e : indexEntries) {
                    String ns = e.getAsJsonObject().has("namespace")
                            ? e.getAsJsonObject().get("namespace").getAsString() : "unknown";
                    nsCounts.merge(ns, 1, Integer::sum);
                }
                JsonObject nsSummary = new JsonObject();
                nsCounts.entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .forEach(e -> nsSummary.addProperty(e.getKey(), e.getValue()));
                index.add("namespace_summary", nsSummary);

                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write {} index", datasetId, e);
            }

            if (!errors.isEmpty()) {
                try {
                    JsonObject root = new JsonObject();
                    root.addProperty("total_errors", errors.size());
                    JsonArray arr = new JsonArray();
                    errors.forEach(err -> {
                        JsonObject o = new JsonObject();
                        o.addProperty("id", err.getEntryId());
                        o.addProperty("error", err.getMessage());
                        arr.add(o);
                    });
                    root.add("errors", arr);
                    AtomicFileWriter.write(outputDir.resolve("errors.json"),
                            StableJson.toStableJson(root, pretty));
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write {} errors", datasetId, e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(datasetId, totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }
}
