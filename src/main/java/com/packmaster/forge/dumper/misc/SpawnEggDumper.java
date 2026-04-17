package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

public class SpawnEggDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "spawn_eggs"; }

    @Override
    public String getDescription() {
        return "Spawn egg item to entity type mappings.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains");
    }

    @Override
    public boolean requiresWorldContext() { return false; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;
        JsonArray indexEntries = new JsonArray();

        List<Map.Entry<ResourceLocation, SpawnEggItem>> eggEntries = new ArrayList<>();

        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            Item item = entry.getValue();
            if (item instanceof SpawnEggItem spawnEgg) {
                eggEntries.add(Map.entry(entry.getKey().location(), spawnEgg));
            }
        }

        eggEntries.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (var entry : eggEntries) {
            ResourceLocation itemId = entry.getKey();
            SpawnEggItem egg = entry.getValue();

            if (!filter.matchesResourceLocation(itemId)) continue;

            totalEntries++;

            if (dryRun) {
                JsonObject ie = new JsonObject();
                ie.addProperty("item_id", itemId.toString());
                indexEntries.add(ie);
                continue;
            }

            try {
                JsonObject json = new JsonObject();
                json.addProperty("item_id", itemId.toString());
                json.addProperty("namespace", itemId.getNamespace());
                json.addProperty("path", itemId.getPath());

                EntityType<?> entityType = egg.getType(null);
                ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(entityType);
                json.addProperty("entity_type", entityId != null ? entityId.toString() : "unknown");

                try {
                    json.addProperty("display_name", egg.getDefaultInstance().getHoverName().getString());
                } catch (Exception ignored) {}

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                json.add("packmaster_meta", meta);

                String content = StableJson.toStableJson(json, pretty);

                Path filePath = outputDir.resolve(PathSanitizer.sanitize(itemId.getNamespace()))
                        .resolve(PathSanitizer.sanitize(itemId.getPath()) + ".json");
                AtomicFileWriter.write(filePath, content);
                writtenFiles++;

                JsonObject ie = new JsonObject();
                ie.addProperty("item_id", itemId.toString());
                ie.addProperty("entity_type", entityId != null ? entityId.toString() : "unknown");
                indexEntries.add(ie);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump spawn egg: {}", itemId, e);
                errors.add(new DumpResult.DumpError(itemId.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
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
                PackMaster.LOGGER.error("Failed to write spawn egg index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write spawn egg errors", e);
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
}
