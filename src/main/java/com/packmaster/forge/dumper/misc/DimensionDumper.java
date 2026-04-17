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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

public class DimensionDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "dimensions"; }

    @Override
    public String getDescription() {
        return "All registered dimensions and dimension types.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains");
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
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

        // Collect levels into a sortable list
        List<ServerLevel> levels = new ArrayList<>();
        server.getAllLevels().forEach(levels::add);
        levels.sort(Comparator.comparing(l -> l.dimension().location().toString()));

        for (ServerLevel level : levels) {
            ResourceLocation id = level.dimension().location();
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

                DimensionType dimType = level.dimensionType();
                JsonObject typeInfo = new JsonObject();
                typeInfo.addProperty("min_y", dimType.minY());
                typeInfo.addProperty("height", dimType.height());
                typeInfo.addProperty("logical_height", dimType.logicalHeight());
                typeInfo.addProperty("natural", dimType.natural());
                typeInfo.addProperty("has_skylight", dimType.hasSkyLight());
                typeInfo.addProperty("has_ceiling", dimType.hasCeiling());
                typeInfo.addProperty("ultrawarm", dimType.ultraWarm());
                typeInfo.addProperty("piglin_safe", dimType.piglinSafe());
                typeInfo.addProperty("bed_works", dimType.bedWorks());
                typeInfo.addProperty("respawn_anchor_works", dimType.respawnAnchorWorks());
                typeInfo.addProperty("has_raids", dimType.hasRaids());
                typeInfo.addProperty("ambient_light", dimType.ambientLight());
                typeInfo.addProperty("coordinate_scale", dimType.coordinateScale());
                json.add("dimension_type", typeInfo);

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
                PackMaster.LOGGER.error("Failed to dump dimension: {}", id, e);
                errors.add(new DumpResult.DumpError(id.toString(), e.getMessage(), e.getClass().getSimpleName()));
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
                PackMaster.LOGGER.error("Failed to write dimension index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write dimension errors", e);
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
