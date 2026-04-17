package com.packmaster.common.lag;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.dump.PackIdGenerator;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.StableJson;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Builds JSON objects and writes them atomically for all lag diagnostic output types.
 */
public final class LagDiagnosticsOutput {

    private static final DateTimeFormatter TIMESTAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter ISO_FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private LagDiagnosticsOutput() {}

    /**
     * Write a lag report to disk.
     */
    public static Path writeReport(LagSession session, MinecraftServer server, String commandArgs) {
        LocalDateTime now = LocalDateTime.now();
        Path outputDir = resolveOutputDir(server, "report", session, now);

        try {
            JsonObject manifest = buildManifest(server, "lag_report", commandArgs, session, now);
            AtomicFileWriter.write(outputDir.resolve("manifest.json"),
                    StableJson.toStableJson(manifest, true));

            JsonObject report = buildReportJson(session, now);
            AtomicFileWriter.write(outputDir.resolve("report.json"),
                    StableJson.toStableJson(report, true));

            PackMaster.LOGGER.info("Lag report written to {}", outputDir);
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to write lag report", e);
        }

        return outputDir;
    }

    /**
     * Write a chunk scan result to disk.
     */
    public static Path writeScanChunks(ChunkScanner.ScanResult result, MinecraftServer server,
                                       String commandArgs) {
        LocalDateTime now = LocalDateTime.now();
        String dimPath = result.dimension.replace(':', '/');
        Path outputDir = resolveOutputDirForDimension(server, dimPath, now);

        try {
            // Build a minimal session-like manifest
            JsonObject manifest = new JsonObject();
            manifest.addProperty("type", "lag_scan_chunks");
            manifest.addProperty("timestamp", now.format(ISO_FMT));
            manifest.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
            manifest.addProperty("forge_version", PackIdGenerator.getForgeVersion());
            manifest.addProperty("pack_id", PackIdGenerator.generate());
            manifest.addProperty("command_args", commandArgs);
            addServerProperties(manifest, server);
            AtomicFileWriter.write(outputDir.resolve("manifest.json"),
                    StableJson.toStableJson(manifest, true));

            JsonObject scan = buildScanChunksJson(result, now);
            AtomicFileWriter.write(outputDir.resolve("scan_chunks.json"),
                    StableJson.toStableJson(scan, true));

            PackMaster.LOGGER.info("Chunk scan written to {}", outputDir);
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to write chunk scan", e);
        }

        return outputDir;
    }

    /**
     * Write a watch session result to disk.
     */
    public static Path writeWatch(LagSession session, MinecraftServer server, String commandArgs) {
        LocalDateTime now = LocalDateTime.now();
        Path outputDir = resolveOutputDir(server, "watch", session, now);

        try {
            JsonObject manifest = buildManifest(server, "lag_watch", commandArgs, session, now);
            AtomicFileWriter.write(outputDir.resolve("manifest.json"),
                    StableJson.toStableJson(manifest, true));

            JsonObject watch = buildWatchJson(session, now);
            AtomicFileWriter.write(outputDir.resolve("watch.json"),
                    StableJson.toStableJson(watch, true));

            PackMaster.LOGGER.info("Lag watch written to {}", outputDir);
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to write lag watch", e);
        }

        return outputDir;
    }

    // ---- JSON Builders ----

    private static JsonObject buildManifest(MinecraftServer server, String type,
                                            String commandArgs, LagSession session,
                                            LocalDateTime timestamp) {
        JsonObject obj = new JsonObject();
        obj.addProperty("type", type);
        obj.addProperty("timestamp", timestamp.format(ISO_FMT));
        obj.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
        obj.addProperty("forge_version", PackIdGenerator.getForgeVersion());
        obj.addProperty("pack_id", PackIdGenerator.generate());
        obj.addProperty("duration_seconds", session.getDurationSeconds());
        obj.addProperty("ticks_elapsed", session.getTicksElapsed());
        obj.addProperty("command_args", commandArgs);
        if (session.getDimensionFilter() != null) {
            obj.addProperty("dimension_filter", session.getDimensionFilter().toString());
        }
        addServerProperties(obj, server);
        return obj;
    }

    private static void addServerProperties(JsonObject obj, MinecraftServer server) {
        JsonObject props = new JsonObject();
        props.addProperty("view_distance", server.getPlayerList().getViewDistance());
        props.addProperty("simulation_distance", server.getPlayerList().getSimulationDistance());
        props.addProperty("max_players", server.getMaxPlayers());
        props.addProperty("online_players", server.getPlayerCount());
        obj.add("server_properties", props);
    }

    private static JsonObject buildReportJson(LagSession session, LocalDateTime timestamp) {
        JsonObject obj = new JsonObject();
        obj.addProperty("timestamp", timestamp.format(ISO_FMT));
        obj.addProperty("duration_seconds", session.getDurationSeconds());
        obj.addProperty("ticks_elapsed", session.getTicksElapsed());

        // Tick stats
        TickTimeCollector.TickStats stats = session.getTickStats();
        if (stats != null) {
            obj.add("tick_stats", tickStatsToJson(stats));
        }

        // World snapshot
        WorldSnapshotter.WorldSnapshot snapshot = session.getEndSnapshot();
        if (snapshot != null) {
            obj.add("world_snapshot", worldSnapshotToJson(snapshot));
        }

        return obj;
    }

    private static JsonObject buildScanChunksJson(ChunkScanner.ScanResult result,
                                                  LocalDateTime timestamp) {
        JsonObject obj = new JsonObject();
        obj.addProperty("timestamp", timestamp.format(ISO_FMT));
        obj.addProperty("dimension", result.dimension);
        obj.addProperty("center_chunk_x", result.centerX);
        obj.addProperty("center_chunk_z", result.centerZ);
        obj.addProperty("radius", result.radius);
        obj.addProperty("total_chunks_in_range", result.totalChunksInRange);
        obj.addProperty("loaded_chunks_scanned", result.loadedChunksScanned);

        JsonArray chunks = new JsonArray();
        for (ChunkScanner.ChunkScore cs : result.topChunks) {
            JsonObject chunk = new JsonObject();
            chunk.addProperty("chunk_x", cs.chunkX);
            chunk.addProperty("chunk_z", cs.chunkZ);
            chunk.addProperty("score", cs.score);
            chunk.addProperty("entity_count", cs.entityCount);
            chunk.addProperty("block_entity_count", cs.blockEntityCount);
            chunk.add("top_entity_types", typeCountsToJson(cs.topEntityTypes));
            chunk.add("top_block_entity_types", typeCountsToJson(cs.topBlockEntityTypes));
            chunks.add(chunk);
        }
        obj.add("top_chunks", chunks);

        return obj;
    }

    private static JsonObject buildWatchJson(LagSession session, LocalDateTime timestamp) {
        JsonObject obj = new JsonObject();
        obj.addProperty("timestamp", timestamp.format(ISO_FMT));
        obj.addProperty("duration_seconds", session.getDurationSeconds());
        obj.addProperty("ticks_elapsed", session.getTicksElapsed());
        obj.addProperty("spike_threshold_ms", session.getSpikeThresholdMs());
        obj.addProperty("spike_count", session.getSpikes().size());

        // Tick stats
        TickTimeCollector.TickStats stats = session.getTickStats();
        if (stats != null) {
            obj.add("tick_stats", tickStatsToJson(stats));
        }

        // Spikes
        JsonArray spikesArr = new JsonArray();
        for (LagSession.WatchSpike spike : session.getSpikes()) {
            JsonObject s = new JsonObject();
            s.addProperty("tick_number", spike.tickNumber);
            s.addProperty("mspt", roundMs(spike.mspt));
            s.add("world_snapshot", worldSnapshotToJson(spike.snapshot));
            spikesArr.add(s);
        }
        obj.add("spikes", spikesArr);

        return obj;
    }

    // ---- Shared Serializers ----

    private static JsonObject tickStatsToJson(TickTimeCollector.TickStats stats) {
        JsonObject obj = new JsonObject();
        obj.addProperty("sample_ticks", stats.sampleTicks);
        obj.addProperty("avg_mspt", roundMs(stats.avgMspt));
        obj.addProperty("p95_mspt", roundMs(stats.p95Mspt));
        obj.addProperty("max_mspt", roundMs(stats.maxMspt));
        obj.addProperty("behind_ticks", stats.behindTicks);
        obj.addProperty("time_debt_ms", roundMs(stats.timeDebtMs));
        return obj;
    }

    private static JsonObject worldSnapshotToJson(WorldSnapshotter.WorldSnapshot snapshot) {
        JsonObject obj = new JsonObject();
        JsonArray levels = new JsonArray();
        for (WorldSnapshotter.LevelSnapshot level : snapshot.levels) {
            JsonObject lObj = new JsonObject();
            lObj.addProperty("dimension", level.dimension);
            lObj.addProperty("loaded_chunks", level.loadedChunks);
            lObj.addProperty("player_count", level.playerCount);
            lObj.addProperty("total_entities", level.totalEntities);
            lObj.add("top_entities", typeCountsToJson(level.topEntities));
            lObj.addProperty("total_block_entities", level.totalBlockEntities);
            lObj.add("top_block_entities", typeCountsToJson(level.topBlockEntities));
            levels.add(lObj);
        }
        obj.add("levels", levels);
        return obj;
    }

    private static JsonArray typeCountsToJson(List<WorldSnapshotter.TypeCount> counts) {
        JsonArray arr = new JsonArray();
        for (WorldSnapshotter.TypeCount tc : counts) {
            JsonObject obj = new JsonObject();
            obj.addProperty("type", tc.type);
            obj.addProperty("count", tc.count);
            arr.add(obj);
        }
        return arr;
    }

    private static double roundMs(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    // ---- Path Resolution ----

    private static Path resolveOutputDir(MinecraftServer server, String subtype,
                                         LagSession session, LocalDateTime timestamp) {
        String dimPath;
        if (session.getDimensionFilter() != null) {
            dimPath = session.getDimensionFilter().toString().replace(':', '/');
        } else {
            dimPath = "all";
        }
        return resolveOutputDirForDimension(server, dimPath, timestamp);
    }

    private static Path resolveOutputDirForDimension(MinecraftServer server, String dimPath,
                                                     LocalDateTime timestamp) {
        Path gameDir = server.getServerDirectory().toPath();
        String outputRoot = PackMasterConfig.OUTPUT_ROOT.get();
        String timestampStr = timestamp.format(TIMESTAMP_FMT);
        return gameDir.resolve(outputRoot).resolve("diagnostics").resolve("lag")
                .resolve(dimPath).resolve(timestampStr);
    }
}
