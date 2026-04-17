package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.StableJson;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.Pack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Dumps information about loaded data packs and their order.
 */
public class DataPackDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "data_packs"; }

    @Override
    public String getDescription() {
        return "All loaded data packs with IDs, titles, descriptions, and load order.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of();
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();

        if (server == null) {
            return new DumpResult(getDatasetId(), 0, 0, 0, 0, outputDir, errors);
        }

        Collection<Pack> selectedPacks = server.getPackRepository().getSelectedPacks();
        Collection<Pack> availablePacks = server.getPackRepository().getAvailablePacks();

        int totalEntries = selectedPacks.size() + availablePacks.size();
        int writtenFiles = 0;

        if (!dryRun) {
            try {
                JsonObject root = new JsonObject();
                root.addProperty("dataset", getDatasetId());

                // Selected (active) packs in load order
                JsonArray selectedArr = new JsonArray();
                int order = 0;
                for (Pack pack : selectedPacks) {
                    JsonObject packJson = new JsonObject();
                    packJson.addProperty("id", pack.getId());
                    packJson.addProperty("load_order", order++);
                    packJson.addProperty("active", true);
                    try {
                        packJson.addProperty("title", pack.getTitle().getString());
                        packJson.addProperty("description", pack.getDescription().getString());
                    } catch (Exception ignored) {}
                    packJson.addProperty("source", pack.getPackSource().toString());
                    packJson.addProperty("required", pack.isRequired());
                    selectedArr.add(packJson);
                }
                root.add("selected_packs", selectedArr);
                root.addProperty("selected_count", selectedPacks.size());

                // Available but not selected
                Set<String> selectedIds = new HashSet<>();
                selectedPacks.forEach(p -> selectedIds.add(p.getId()));

                JsonArray availableArr = new JsonArray();
                for (Pack pack : availablePacks) {
                    if (selectedIds.contains(pack.getId())) continue;
                    JsonObject packJson = new JsonObject();
                    packJson.addProperty("id", pack.getId());
                    packJson.addProperty("active", false);
                    try {
                        packJson.addProperty("title", pack.getTitle().getString());
                        packJson.addProperty("description", pack.getDescription().getString());
                    } catch (Exception ignored) {}
                    availableArr.add(packJson);
                }
                root.add("available_packs", availableArr);

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                root.add("packmaster_meta", meta);

                AtomicFileWriter.write(outputDir.resolve("data_packs.json"),
                        StableJson.toStableJson(root, pretty));
                writtenFiles++;

                // Index
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", selectedPacks.size());
                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write data packs", e);
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }
}
