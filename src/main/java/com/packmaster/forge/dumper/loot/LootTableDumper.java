package com.packmaster.forge.dumper.loot;

import com.google.gson.*;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootTable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

public class LootTableDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "loot_tables"; }

    @Override
    public String getDescription() {
        return "All loot tables with full pool/entry/condition/function data (vanilla + datapacks + modded). " +
               "Organized by namespace and path segments.";
    }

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
            return new DumpResult(getDatasetId(), 0, 0, 0,
                    System.currentTimeMillis() - startTime, outputDir, errors);
        }

        JsonArray indexEntries = new JsonArray();
        LootDataManager lootData = server.getLootData();

        // Collect all loot table IDs
        List<ResourceLocation> lootTableIds = new ArrayList<>();
        lootData.getKeys(LootDataType.TABLE).forEach(lootTableIds::add);
        lootTableIds.sort(Comparator.comparing(ResourceLocation::toString));

        for (ResourceLocation id : lootTableIds) {
            if (!filter.matchesResourceLocation(id)) continue;

            totalEntries++;

            if (dryRun) {
                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                ie.addProperty("type", guessCategoryFromPath(id));
                indexEntries.add(ie);
                continue;
            }

            try {
                LootTable table = lootData.getLootTable(id);

                JsonObject json = new JsonObject();
                json.addProperty("id", id.toString());
                json.addProperty("namespace", id.getNamespace());
                json.addProperty("path", id.getPath());

                String pathCategory = guessCategoryFromPath(id);
                json.addProperty("type_guess", pathCategory);
                json.addProperty("loot_table_class", table.getClass().getName());
                json.addProperty("param_set", table.getParamSet().toString());

                // Full loot table data via Mojang's Gson serializer
                JsonElement fullData = LootTableSerializer.serialize(table);
                if (fullData != null && fullData.isJsonObject()) {
                    JsonObject fullObj = fullData.getAsJsonObject();
                    // Merge the serialized loot table fields into our json
                    if (fullObj.has("pools")) {
                        json.add("pools", fullObj.get("pools"));
                    }
                    if (fullObj.has("functions")) {
                        json.add("functions", fullObj.get("functions"));
                    }
                    if (fullObj.has("type")) {
                        json.addProperty("loot_table_type", fullObj.get("type").getAsString());
                    }
                    // Include any other top-level keys from the serialized form
                    for (Map.Entry<String, JsonElement> entry : fullObj.entrySet()) {
                        String key = entry.getKey();
                        if (!key.equals("pools") && !key.equals("functions") && !key.equals("type")) {
                            json.add("raw_" + key, entry.getValue());
                        }
                    }
                    json.addProperty("serialization_method", "gson");
                } else {
                    json.addProperty("serialization_method", "metadata_only");
                    json.addProperty("serialization_note",
                            "Full loot table serialization unavailable. Only metadata captured.");
                }

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                json.add("packmaster_meta", meta);

                String content = StableJson.toStableJson(json, pretty);

                // by_namespace
                Path byNsPath = outputDir.resolve("by_namespace")
                        .resolve(PathSanitizer.sanitize(id.getNamespace()))
                        .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                AtomicFileWriter.write(byNsPath, content);
                writtenFiles++;

                // by_path (first segment)
                Path byPathDir = outputDir.resolve("by_path").resolve(pathCategory)
                        .resolve(PathSanitizer.sanitize(id.getNamespace()))
                        .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                AtomicFileWriter.write(byPathDir, content);
                writtenFiles++;

                // Index entry
                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                ie.addProperty("namespace", id.getNamespace());
                ie.addProperty("type", pathCategory);
                if (fullData != null && fullData.isJsonObject()) {
                    JsonObject fullObj = fullData.getAsJsonObject();
                    if (fullObj.has("pools") && fullObj.get("pools").isJsonArray()) {
                        ie.addProperty("pool_count", fullObj.getAsJsonArray("pools").size());
                    }
                }
                indexEntries.add(ie);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump loot table: {}", id, e);
                errors.add(new DumpResult.DumpError(id.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        // Write index
        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);

                // Category summary
                Map<String, Integer> categoryCounts = new LinkedHashMap<>();
                for (JsonElement e : indexEntries) {
                    String type = e.getAsJsonObject().has("type")
                            ? e.getAsJsonObject().get("type").getAsString() : "unknown";
                    categoryCounts.merge(type, 1, Integer::sum);
                }
                JsonObject categorySummary = new JsonObject();
                categoryCounts.entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .forEach(entry -> categorySummary.addProperty(entry.getKey(), entry.getValue()));
                index.add("category_summary", categorySummary);

                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write loot table index", e);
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
                        o.addProperty("exception_type", err.getExceptionType());
                        arr.add(o);
                    });
                    root.add("errors", arr);
                    AtomicFileWriter.write(outputDir.resolve("errors.json"),
                            StableJson.toStableJson(root, pretty));
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write loot table errors", e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }

    private String guessCategoryFromPath(ResourceLocation id) {
        String path = id.getPath();
        if (path.startsWith("blocks/")) return "blocks";
        if (path.startsWith("entities/")) return "entities";
        if (path.startsWith("chests/")) return "chests";
        if (path.startsWith("gameplay/")) return "gameplay";
        if (path.startsWith("archaeology/")) return "archaeology";
        return "other";
    }
}
