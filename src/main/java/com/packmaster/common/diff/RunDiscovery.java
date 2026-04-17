package com.packmaster.common.diff;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.packmaster.PackMaster;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Discovers available dump runs in the output directory.
 */
public final class RunDiscovery {

    private RunDiscovery() {}

    /**
     * Find all dump runs for a given pack_id, sorted by run_id (most recent last).
     */
    public static List<RunInfo> findRuns(Path outputRoot, String packId) {
        Path packDir = outputRoot.resolve(packId);
        if (!Files.isDirectory(packDir)) {
            return Collections.emptyList();
        }

        List<RunInfo> runs = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(packDir)) {
            for (Path runDir : stream) {
                if (!Files.isDirectory(runDir)) continue;
                Path manifestPath = runDir.resolve("manifest.json");
                if (!Files.exists(manifestPath)) continue;

                try {
                    String content = Files.readString(manifestPath);
                    JsonObject manifest = JsonParser.parseString(content).getAsJsonObject();
                    String runId = manifest.has("run_id") ? manifest.get("run_id").getAsString() : runDir.getFileName().toString();
                    String timestamp = manifest.has("timestamp") ? manifest.get("timestamp").getAsString() : "";
                    int datasetCount = 0;
                    int totalEntries = 0;
                    if (manifest.has("datasets") && manifest.get("datasets").isJsonArray()) {
                        var datasets = manifest.getAsJsonArray("datasets");
                        datasetCount = datasets.size();
                        for (var ds : datasets) {
                            if (ds.isJsonObject() && ds.getAsJsonObject().has("total_entries")) {
                                totalEntries += ds.getAsJsonObject().get("total_entries").getAsInt();
                            }
                        }
                    }
                    runs.add(new RunInfo(runId, timestamp, runDir, datasetCount, totalEntries));
                } catch (Exception e) {
                    PackMaster.LOGGER.debug("Skipping unreadable run directory: {}", runDir, e);
                }
            }
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to scan run directories in {}", packDir, e);
        }

        runs.sort(Comparator.comparing(RunInfo::runId));
        return runs;
    }

    /**
     * Find all pack IDs in the output root.
     */
    public static List<String> findPackIds(Path outputRoot) {
        if (!Files.isDirectory(outputRoot)) return Collections.emptyList();
        List<String> packIds = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(outputRoot)) {
            for (Path dir : stream) {
                if (Files.isDirectory(dir)) {
                    packIds.add(dir.getFileName().toString());
                }
            }
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to scan pack IDs in {}", outputRoot, e);
        }
        Collections.sort(packIds);
        return packIds;
    }

    public record RunInfo(String runId, String timestamp, Path path, int datasetCount, int totalEntries) {}
}
