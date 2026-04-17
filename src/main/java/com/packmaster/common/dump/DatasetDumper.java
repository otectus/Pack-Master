package com.packmaster.common.dump;

import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;
import java.util.List;

/**
 * Interface for dataset-specific dumpers.
 * Each implementation handles one dataset type (e.g., items, blocks, recipes).
 */
public interface DatasetDumper {

    /**
     * @return Unique identifier for this dataset (e.g., "registries/items", "tags/items", "recipes")
     */
    String getDatasetId();

    /**
     * @return Human-readable description of what this dataset contains.
     */
    String getDescription();

    /**
     * @return List of supported filter keys for this dataset.
     */
    List<String> getSupportedFilters();

    /**
     * @return true if this dumper requires a loaded world/server to operate.
     */
    boolean requiresWorldContext();

    /**
     * @return true if this dumper must run on the server main thread. Dumpers that
     * touch {@code RecipeManager}, {@code LootDataManager}, {@code ServerAdvancementManager},
     * tag registries, biome/worldgen registries, or server-owned villager trade maps
     * should return true — those structures are not safe for concurrent access from
     * worker threads.
     * <p>
     * Default: false. The parallel executor in {@code DumpRunner} is then free to
     * run this dumper concurrently with others.
     */
    default boolean isMainThreadOnly() {
        return false;
    }

    /**
     * Execute the dump.
     *
     * @param outputDir     The base output directory for this dataset
     * @param filter        Filtering options
     * @param server        The Minecraft server instance (may be null for client-only)
     * @param pretty        Whether to pretty-print JSON
     * @param dryRun        If true, count entries but don't write files
     * @param runTimestamp   ISO-8601 timestamp for this dump run, shared across all datasets
     * @return The result of the dump operation
     */
    DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server, boolean pretty, boolean dryRun, String runTimestamp);
}
