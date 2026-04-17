package com.packmaster.common.dump;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.audit.*;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.HashUtil;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import com.packmaster.forge.command.AuditCommands;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.ModList;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Orchestrates dataset dumpers, writes indexes, manifest, and checksums.
 */
public class DumpRunner {

    private static final DateTimeFormatter RUN_ID_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneOffset.UTC);

    public static DumpRunResult execute(DumpRequest request, MinecraftServer server, Path gameDir) {
        long startTime = System.currentTimeMillis();
        String packId = PackIdGenerator.generate();
        String runId = RUN_ID_FORMAT.format(Instant.now());
        String runTimestamp = Instant.now().toString();

        Path outputRoot = request.getOutputRoot() != null
                ? request.getOutputRoot()
                : gameDir.resolve(PackMasterConfig.OUTPUT_ROOT.get());

        // Defence in depth: refuse runs that would write outside the server directory.
        try {
            PathSanitizer.assertWithinRoot(gameDir, outputRoot);
        } catch (IOException e) {
            PackMaster.LOGGER.error("Refusing dump: outputRoot escapes gameDir: {}", e.getMessage());
            return new DumpRunResult(outputRoot, packId, runId, List.of(), List.of(),
                    System.currentTimeMillis() - startTime, request.isDryRun());
        }

        Path runDir = outputRoot.resolve(packId).resolve(runId);
        Path datasetsDir = runDir.resolve("datasets");

        boolean pretty = PackMasterConfig.PRETTY_JSON.get();
        boolean dryRun = request.isDryRun();

        List<String> skippedDatasets = new ArrayList<>();

        PackMaster.LOGGER.info("Starting dump run: pack_id={}, run_id={}, dry_run={}", packId, runId, dryRun);
        PackMaster.LOGGER.info("Output directory: {}", runDir);

        // Determine which dumpers to run
        Collection<DatasetDumper> dumpers;
        if (request.isDumpAll()) {
            dumpers = DatasetRegistry.getAll();
        } else {
            List<DatasetDumper> resolved = new ArrayList<>();
            for (String datasetId : request.getDatasets()) {
                Optional<DatasetDumper> opt = DatasetRegistry.get(datasetId);
                if (opt.isPresent()) {
                    resolved.add(opt.get());
                } else {
                    PackMaster.LOGGER.warn("Requested dataset '{}' not found in registry, skipping", datasetId);
                    skippedDatasets.add(datasetId);
                }
            }
            dumpers = resolved;
        }

        // Separate world-context and static dumpers
        List<DatasetDumper> staticDumpers = dumpers.stream()
                .filter(d -> !d.requiresWorldContext())
                .collect(Collectors.toList());
        List<DatasetDumper> worldDumpers = dumpers.stream()
                .filter(DatasetDumper::requiresWorldContext)
                .collect(Collectors.toList());

        // Check world availability for world-context dumpers
        boolean worldAvailable = server != null && server.overworld() != null;
        if (!worldAvailable) {
            worldDumpers.forEach(d -> {
                PackMaster.LOGGER.warn("Skipping dataset '{}': requires world context but no world is loaded", d.getDatasetId());
                skippedDatasets.add(d.getDatasetId());
            });
            worldDumpers.clear();
        }

        List<DatasetDumper> allDumpers = new ArrayList<>(staticDumpers);
        allDumpers.addAll(worldDumpers);

        // Partition by thread-safety: main-thread-only dumpers (RecipeManager,
        // LootDataManager, ServerAdvancementManager, tag/registry iteration) must
        // not run concurrently with each other or with world ticks.
        List<DatasetDumper> mainThreadDumpers = allDumpers.stream()
                .filter(DatasetDumper::isMainThreadOnly)
                .collect(Collectors.toList());
        List<DatasetDumper> parallelDumpers = allDumpers.stream()
                .filter(d -> !d.isMainThreadOnly())
                .collect(Collectors.toList());

        // Execute dumpers
        List<DumpResult> results = Collections.synchronizedList(new ArrayList<>());
        int parallelism = PackMasterConfig.MAX_PARALLELISM.get();

        if (parallelism > 1 && parallelDumpers.size() > 1) {
            ExecutorService executor = Executors.newFixedThreadPool(
                    Math.min(parallelism, parallelDumpers.size()),
                    r -> {
                        Thread t = new Thread(r, "PackMasterDump");
                        t.setDaemon(true);
                        return t;
                    });
            try {
                List<Future<DumpResult>> futures = new ArrayList<>();
                for (DatasetDumper dumper : parallelDumpers) {
                    Path datasetDir = datasetsDir.resolve(dumper.getDatasetId());
                    futures.add(executor.submit(() -> runDumper(dumper, datasetDir, request, server, pretty, dryRun, runTimestamp)));
                }
                for (int i = 0; i < futures.size(); i++) {
                    try {
                        results.add(futures.get(i).get(5, TimeUnit.MINUTES));
                    } catch (Exception e) {
                        String failedDataset = parallelDumpers.get(i).getDatasetId();
                        PackMaster.LOGGER.error("Dump task failed for dataset '{}'", failedDataset, e);
                        results.add(new DumpResult(failedDataset, 0, 0, 1, 0,
                                datasetsDir.resolve(failedDataset),
                                List.of(new DumpResult.DumpError(failedDataset,
                                        "Dump task failed: " + e.getMessage(),
                                        e.getClass().getSimpleName()))));
                    }
                }
            } finally {
                executor.shutdown();
                try {
                    if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                        executor.shutdownNow();
                        PackMaster.LOGGER.warn("Dump executor did not terminate gracefully, forced shutdown");
                    }
                } catch (InterruptedException e) {
                    executor.shutdownNow();
                    Thread.currentThread().interrupt();
                }
            }
        } else {
            for (DatasetDumper dumper : parallelDumpers) {
                Path datasetDir = datasetsDir.resolve(dumper.getDatasetId());
                results.add(runDumper(dumper, datasetDir, request, server, pretty, dryRun, runTimestamp));
            }
        }

        // Run main-thread-only dumpers sequentially. If we were called from a worker
        // thread (e.g. the command-async path), hop onto the server thread for each
        // one; if we're already on the server thread, just run them inline.
        for (DatasetDumper dumper : mainThreadDumpers) {
            Path datasetDir = datasetsDir.resolve(dumper.getDatasetId());
            results.add(runOnServerThread(server, () ->
                    runDumper(dumper, datasetDir, request, server, pretty, dryRun, runTimestamp), datasetDir));
        }

        // Write metadata files
        if (!dryRun) {
            try {
                writeManifest(runDir, packId, runId, runTimestamp, results, request, pretty);
                writeModlist(runDir, pretty);
                writeTopLevelIndex(runDir, packId, runTimestamp, results, pretty);
                writeReadme(runDir, packId, runId);

                if (PackMasterConfig.INCLUDE_CHECKSUMS.get()) {
                    writeChecksums(runDir, pretty);
                }
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write metadata files", e);
            }

            // Optionally include audit report in dump output
            if (PackMasterConfig.INCLUDE_AUDIT_IN_DUMPS.get()) {
                try {
                    List<Auditor> auditors = AuditCommands.resolveAuditors(List.of());
                    if (!auditors.isEmpty()) {
                        String version = AuditCommands.getModVersion();
                        AuditEngine engine = new AuditEngine(version, auditors);
                        AuditResult auditResult = engine.runAll(gameDir);
                        AuditReport.writeIntoDumpRun(auditResult, runDir);
                        PackMaster.LOGGER.info("Audit report included in dump: {} errors, {} warnings",
                            auditResult.totalErrors(), auditResult.totalWarnings());
                    }
                } catch (Exception e) {
                    PackMaster.LOGGER.error("Failed to include audit report in dump", e);
                }
            }
        }

        long totalDuration = System.currentTimeMillis() - startTime;
        PackMaster.LOGGER.info("Dump run complete in {}ms. Path: {}", totalDuration, runDir);

        return new DumpRunResult(runDir, packId, runId, results, skippedDatasets, totalDuration, dryRun);
    }

    /**
     * Runs a single dumper and logs timing. Exceptions are caught and folded
     * into a DumpError result so one failure does not abort the whole run.
     */
    private static DumpResult runDumper(DatasetDumper dumper, Path datasetDir, DumpRequest request,
                                        MinecraftServer server, boolean pretty, boolean dryRun,
                                        String runTimestamp) {
        PackMaster.LOGGER.info("Dumping dataset: {}", dumper.getDatasetId());
        long ds = System.currentTimeMillis();
        try {
            DumpResult result = dumper.dump(datasetDir, request.getFilter(), server, pretty, dryRun, runTimestamp);
            PackMaster.LOGGER.info("Finished dataset '{}': {} entries, {} files, {} errors in {}ms",
                    dumper.getDatasetId(), result.getTotalEntries(),
                    result.getWrittenFiles(), result.getErrors(),
                    System.currentTimeMillis() - ds);
            return result;
        } catch (Exception e) {
            PackMaster.LOGGER.error("Dump failed for dataset '{}'", dumper.getDatasetId(), e);
            return new DumpResult(dumper.getDatasetId(), 0, 0, 1,
                    System.currentTimeMillis() - ds, datasetDir,
                    List.of(new DumpResult.DumpError(dumper.getDatasetId(),
                            e.getMessage() != null ? e.getMessage() : "Dump failed",
                            e.getClass().getSimpleName())));
        }
    }

    /**
     * Run the given work on the server main thread and wait for completion.
     * If the server is null or we are already on the server thread, run inline.
     */
    private static DumpResult runOnServerThread(MinecraftServer server,
                                                java.util.function.Supplier<DumpResult> work,
                                                Path datasetDir) {
        if (server == null || server.isSameThread()) {
            return work.get();
        }
        try {
            return server.submit(work::get).get(5, TimeUnit.MINUTES);
        } catch (Exception e) {
            PackMaster.LOGGER.error("Main-thread dump task failed", e);
            return new DumpResult("unknown", 0, 0, 1, 0, datasetDir,
                    List.of(new DumpResult.DumpError("unknown",
                            "Main-thread dispatch failed: " + e.getMessage(),
                            e.getClass().getSimpleName())));
        }
    }

    private static void writeManifest(Path runDir, String packId, String runId,
                                       String timestamp, List<DumpResult> results,
                                       DumpRequest request, boolean pretty) throws IOException {
        JsonObject manifest = new JsonObject();
        manifest.addProperty("pack_id", packId);
        manifest.addProperty("run_id", runId);
        manifest.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
        manifest.addProperty("forge_version", PackIdGenerator.getForgeVersion());
        manifest.addProperty("packmaster_version", PackIdGenerator.getPackMasterVersion());
        manifest.addProperty("timestamp", timestamp);
        manifest.addProperty("dry_run", request.isDryRun());
        manifest.addProperty("dump_all", request.isDumpAll());

        JsonObject options = new JsonObject();
        options.addProperty("pretty_json", PackMasterConfig.PRETTY_JSON.get());
        options.addProperty("include_indexes", PackMasterConfig.INCLUDE_INDEXES.get());
        options.addProperty("include_checksums", PackMasterConfig.INCLUDE_CHECKSUMS.get());
        manifest.add("options", options);

        if (!request.getFilter().isEmpty()) {
            manifest.addProperty("filter", request.getFilter().toString());
        }

        JsonArray datasetsArr = new JsonArray();
        for (DumpResult r : results) {
            JsonObject ds = new JsonObject();
            ds.addProperty("dataset", r.getDataset());
            ds.addProperty("total_entries", r.getTotalEntries());
            ds.addProperty("written_files", r.getWrittenFiles());
            ds.addProperty("errors", r.getErrors());
            ds.addProperty("duration_ms", r.getDurationMs());
            datasetsArr.add(ds);
        }
        manifest.add("datasets", datasetsArr);

        manifest.addProperty("mod_count", PackIdGenerator.getModList().size());

        AtomicFileWriter.write(runDir.resolve("manifest.json"),
                StableJson.toStableJson(manifest, pretty));
    }

    private static void writeModlist(Path runDir, boolean pretty) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
        root.addProperty("forge_version", PackIdGenerator.getForgeVersion());
        root.add("mods", PackIdGenerator.getModListJson());
        root.addProperty("total_mods", PackIdGenerator.getModList().size());

        AtomicFileWriter.write(runDir.resolve("modlist.json"),
                StableJson.toStableJson(root, pretty));
    }

    private static void writeTopLevelIndex(Path runDir, String packId, String timestamp,
                                            List<DumpResult> results, boolean pretty) throws IOException {
        JsonObject index = new JsonObject();
        index.addProperty("pack_id", packId);
        index.addProperty("timestamp", timestamp);

        int totalEntries = 0;
        int totalFiles = 0;
        int totalErrors = 0;

        JsonArray datasets = new JsonArray();
        for (DumpResult r : results) {
            JsonObject ds = new JsonObject();
            ds.addProperty("id", r.getDataset());
            ds.addProperty("path", "datasets/" + r.getDataset());
            ds.addProperty("entries", r.getTotalEntries());
            ds.addProperty("files", r.getWrittenFiles());
            ds.addProperty("errors", r.getErrors());
            datasets.add(ds);

            totalEntries += r.getTotalEntries();
            totalFiles += r.getWrittenFiles();
            totalErrors += r.getErrors();
        }
        index.add("datasets", datasets);

        JsonObject summary = new JsonObject();
        summary.addProperty("total_datasets", results.size());
        summary.addProperty("total_entries", totalEntries);
        summary.addProperty("total_files", totalFiles);
        summary.addProperty("total_errors", totalErrors);
        index.add("summary", summary);

        AtomicFileWriter.write(runDir.resolve("index.json"),
                StableJson.toStableJson(index, pretty));
    }

    private static void writeChecksums(Path runDir, boolean pretty) throws IOException {
        JsonObject checksums = new JsonObject();
        try (Stream<Path> walker = Files.walk(runDir)) {
            walker.filter(Files::isRegularFile)
                .filter(p -> !p.getFileName().toString().equals("checksums.json"))
                .filter(p -> !p.getFileName().toString().endsWith(".tmp"))
                .sorted(Comparator.comparing(p -> runDir.relativize(p).toString()))
                .forEach(p -> {
                    try {
                        byte[] content = Files.readAllBytes(p);
                        String hash = HashUtil.sha256(content);
                        String relPath = runDir.relativize(p).toString().replace('\\', '/');
                        checksums.addProperty(relPath, hash);
                    } catch (IOException e) {
                        PackMaster.LOGGER.warn("Failed to hash file: {}", p, e);
                    }
                });
        }

        AtomicFileWriter.write(runDir.resolve("checksums.json"),
                StableJson.toStableJson(checksums, pretty));
    }

    private static void writeReadme(Path runDir, String packId, String runId) throws IOException {
        String readme = """
                Pack Master Data Dump
                =====================

                Pack ID:  %s
                Run ID:   %s

                This directory contains exported Minecraft game data organized for
                easy querying by tools and LLMs.

                Structure:
                  manifest.json   - Pack info, versions, mod list, dump options, timestamps
                  index.json      - Top-level summary and pointers to all datasets
                  checksums.json  - SHA-256 hashes of all files for quick diffing
                  modlist.json    - Complete list of installed mods with versions
                  datasets/       - All exported data, organized by dataset type

                Each dataset folder contains:
                  index.json      - Entry count, file list, minimal metadata
                  by_mod/         - Entries organized by source mod namespace
                  categorized/    - Entries organized by type/category (where applicable)
                  uncategorized/  - Entries that don't fit any category
                  errors.json     - Any entries that failed to export (if any)

                File Naming:
                  Resource locations (e.g., minecraft:diamond_sword) become paths:
                    namespace/path.json (e.g., minecraft/diamond_sword.json)

                Generated by Pack Master mod.
                """.formatted(packId, runId);

        AtomicFileWriter.write(runDir.resolve("README.txt"), readme);
    }

    /**
     * Overall result of a dump run.
     */
    public static class DumpRunResult {
        private final Path outputPath;
        private final String packId;
        private final String runId;
        private final List<DumpResult> results;
        private final List<String> skippedDatasets;
        private final long totalDurationMs;
        private final boolean dryRun;

        public DumpRunResult(Path outputPath, String packId, String runId,
                             List<DumpResult> results, List<String> skippedDatasets,
                             long totalDurationMs, boolean dryRun) {
            this.outputPath = outputPath;
            this.packId = packId;
            this.runId = runId;
            this.results = results;
            this.skippedDatasets = skippedDatasets;
            this.totalDurationMs = totalDurationMs;
            this.dryRun = dryRun;
        }

        public Path getOutputPath() { return outputPath; }
        public String getPackId() { return packId; }
        public String getRunId() { return runId; }
        public List<DumpResult> getResults() { return results; }
        public List<String> getSkippedDatasets() { return skippedDatasets; }
        public long getTotalDurationMs() { return totalDurationMs; }
        public boolean isDryRun() { return dryRun; }

        public int getTotalEntries() { return results.stream().mapToInt(DumpResult::getTotalEntries).sum(); }
        public int getTotalFiles() { return results.stream().mapToInt(DumpResult::getWrittenFiles).sum(); }
        public int getTotalErrors() { return results.stream().mapToInt(DumpResult::getErrors).sum(); }
    }
}
