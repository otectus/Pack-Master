package com.packmaster.forge.dumper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Base class for dumpers that export from a Forge registry.
 * Handles by_mod, categorized, uncategorized, and index generation.
 *
 * @param <T> Registry entry type
 */
public abstract class AbstractRegistryDumper<T> implements DatasetDumper {

    @Override
    public boolean requiresWorldContext() {
        return false;
    }

    @Override
    public List<String> getSupportedFilters() {
        List<String> filters = new ArrayList<>(List.of("namespace", "path_contains"));
        if (getCategorizer() != null) {
            filters.add("category");
        }
        return filters;
    }

    /**
     * @return All entries in the registry with their IDs.
     */
    protected abstract Map<ResourceLocation, T> getEntries();

    /**
     * Serialize a single entry to JSON.
     */
    protected abstract JsonObject serializeEntry(ResourceLocation id, T entry);

    /**
     * @return Categorizer, or null if this dataset doesn't support categorization.
     */
    protected abstract Categorizer<T> getCategorizer();

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        Map<ResourceLocation, T> entries = getEntries();
        Categorizer<T> categorizer = getCategorizer();

        // Index data
        JsonArray indexEntries = new JsonArray();

        // Sort entries for deterministic output
        List<Map.Entry<ResourceLocation, T>> sorted = entries.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().toString()))
                .collect(Collectors.toList());

        for (Map.Entry<ResourceLocation, T> entry : sorted) {
            ResourceLocation id = entry.getKey();
            T value = entry.getValue();

            // Apply filters
            if (!filter.matchesResourceLocation(id)) continue;

            String category = categorizer != null ? categorizer.categorize(value) : null;
            if (category != null && !filter.matchesCategory(category)) continue;

            totalEntries++;

            if (dryRun) {
                // Still build index
                JsonObject indexEntry = new JsonObject();
                indexEntry.addProperty("id", id.toString());
                indexEntry.addProperty("namespace", id.getNamespace());
                indexEntry.addProperty("path", id.getPath());
                if (category != null) indexEntry.addProperty("category", category);
                indexEntries.add(indexEntry);
                continue;
            }

            try {
                JsonObject json = serializeEntry(id, value);
                // Add packmaster_meta
                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                meta.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
                if (category != null) meta.addProperty("category", category);
                json.add("packmaster_meta", meta);

                String content = StableJson.toStableJson(json, pretty);

                // Write to by_mod/<namespace>/<path>.json
                Path byModPath = outputDir.resolve("by_mod")
                        .resolve(PathSanitizer.sanitize(id.getNamespace()))
                        .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                AtomicFileWriter.write(byModPath, content);
                writtenFiles++;

                // Write to categorized/<category>/<namespace>/<path>.json
                if (category != null) {
                    Path catDir = category.equals("uncategorized")
                            ? outputDir.resolve("uncategorized")
                            : outputDir.resolve("categorized").resolve(category);
                    Path catPath = catDir
                            .resolve(PathSanitizer.sanitize(id.getNamespace()))
                            .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                    AtomicFileWriter.write(catPath, content);
                    writtenFiles++;
                }

                // Build index entry
                JsonObject indexEntry = new JsonObject();
                indexEntry.addProperty("id", id.toString());
                indexEntry.addProperty("namespace", id.getNamespace());
                indexEntry.addProperty("path", id.getPath());
                if (category != null) indexEntry.addProperty("category", category);
                indexEntry.addProperty("by_mod_path", outputDir.relativize(byModPath).toString().replace('\\', '/'));
                indexEntries.add(indexEntry);

            } catch (StackOverflowError soe) {
                PackMaster.LOGGER.error("StackOverflowError dumping entry: {} (class: {})",
                        id, value.getClass().getName());
                errors.add(new DumpResult.DumpError(
                        id.toString(), "StackOverflowError during serialization",
                        "StackOverflowError"));
            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump entry: {}", id, e);
                errors.add(new DumpResult.DumpError(
                        id.toString(), e.getMessage(),
                        e.getClass().getSimpleName()));
            }
        }

        // Write index.json
        if (!dryRun) {
            try {
                writeIndex(outputDir, indexEntries, totalEntries, pretty);
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write index for {}", getDatasetId(), e);
            }

            // Write errors.json if any
            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write errors for {}", getDatasetId(), e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles,
                errors.size(), duration, outputDir, errors);
    }

    private void writeIndex(Path outputDir, JsonArray entries, int totalCount,
                            boolean pretty) throws IOException {
        JsonObject index = new JsonObject();
        index.addProperty("dataset", getDatasetId());
        index.addProperty("total_count", totalCount);
        index.add("entries", entries);

        // Add category summary if categorizer exists
        Categorizer<T> cat = getCategorizer();
        if (cat != null) {
            Map<String, Integer> categoryCounts = new LinkedHashMap<>();
            for (var e : entries) {
                String category = e.getAsJsonObject().has("category")
                        ? e.getAsJsonObject().get("category").getAsString()
                        : "uncategorized";
                categoryCounts.merge(category, 1, Integer::sum);
            }
            JsonObject catSummary = new JsonObject();
            categoryCounts.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> catSummary.addProperty(entry.getKey(), entry.getValue()));
            index.add("category_summary", catSummary);
        }

        // Namespace summary
        Map<String, Integer> nsCounts = new LinkedHashMap<>();
        for (var e : entries) {
            JsonObject obj = e.getAsJsonObject();
            JsonElement nsElem = obj.get("namespace");
            String ns = nsElem != null ? nsElem.getAsString() : "unknown";
            nsCounts.merge(ns, 1, Integer::sum);
        }
        JsonObject nsSummary = new JsonObject();
        nsCounts.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> nsSummary.addProperty(entry.getKey(), entry.getValue()));
        index.add("namespace_summary", nsSummary);

        AtomicFileWriter.write(outputDir.resolve("index.json"),
                StableJson.toStableJson(index, pretty));
    }

    private void writeErrors(Path outputDir, List<DumpResult.DumpError> errors,
                             boolean pretty) throws IOException {
        JsonArray arr = new JsonArray();
        for (DumpResult.DumpError err : errors) {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", err.getEntryId());
            obj.addProperty("error", err.getMessage());
            obj.addProperty("exception_type", err.getExceptionType());
            arr.add(obj);
        }
        JsonObject root = new JsonObject();
        root.addProperty("total_errors", errors.size());
        root.add("errors", arr);

        AtomicFileWriter.write(outputDir.resolve("errors.json"),
                StableJson.toStableJson(root, pretty));
    }
}
