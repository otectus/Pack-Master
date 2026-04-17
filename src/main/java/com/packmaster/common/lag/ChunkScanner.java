package com.packmaster.common.lag;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

import java.util.*;

/**
 * Scans loaded chunks in a radius around a position, scoring them by entity/BE density.
 * Never force-loads chunks.
 */
public final class ChunkScanner {

    private static final int TOP_TYPES_PER_CHUNK = 5;

    private ChunkScanner() {}

    public static ScanResult scan(ServerLevel level, int centerChunkX, int centerChunkZ,
                                  int radius, int topN, int maxTypes) {
        List<ChunkScore> allScores = new ArrayList<>();
        int totalChecked = 0;
        int loadedCount = 0;

        for (int cx = centerChunkX - radius; cx <= centerChunkX + radius; cx++) {
            for (int cz = centerChunkZ - radius; cz <= centerChunkZ + radius; cz++) {
                totalChecked++;
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                loadedCount++;

                // Count entities in this chunk's AABB
                int minX = cx << 4;
                int minZ = cz << 4;
                AABB chunkBB = new AABB(minX, level.getMinBuildHeight(), minZ,
                        minX + 16, level.getMaxBuildHeight(), minZ + 16);

                Map<String, Integer> entityTypes = new HashMap<>();
                int[] entityCountHolder = {0};
                level.getEntities().get(chunkBB, (Entity entity) -> {
                    entityCountHolder[0]++;
                    ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
                    String key = typeId != null ? typeId.toString() : entity.getType().toString();
                    if (entityTypes.size() < maxTypes || entityTypes.containsKey(key)) {
                        entityTypes.merge(key, 1, Integer::sum);
                    }
                });
                int entityCount = entityCountHolder[0];

                // Count block entities
                Map<String, Integer> beTypes = new HashMap<>();
                int beCount = 0;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    beCount++;
                    ResourceLocation beTypeId = ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(be.getType());
                    String key = beTypeId != null ? beTypeId.toString() : be.getType().toString();
                    if (beTypes.size() < maxTypes || beTypes.containsKey(key)) {
                        beTypes.merge(key, 1, Integer::sum);
                    }
                }

                int score = entityCount + 3 * beCount;
                if (score > 0) {
                    allScores.add(new ChunkScore(
                            cx, cz, score, entityCount, beCount,
                            getTopN(entityTypes, TOP_TYPES_PER_CHUNK),
                            getTopN(beTypes, TOP_TYPES_PER_CHUNK)
                    ));
                }
            }
        }

        // Get top-N chunks by score
        allScores.sort((a, b) -> Integer.compare(b.score, a.score));
        List<ChunkScore> topChunks = allScores.subList(0, Math.min(topN, allScores.size()));

        return new ScanResult(
                level.dimension().location().toString(),
                centerChunkX, centerChunkZ, radius,
                totalChecked, loadedCount,
                new ArrayList<>(topChunks)
        );
    }

    private static List<WorldSnapshotter.TypeCount> getTopN(Map<String, Integer> counts, int n) {
        PriorityQueue<WorldSnapshotter.TypeCount> pq = new PriorityQueue<>(
                Comparator.comparingInt(a -> a.count));
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            pq.offer(new WorldSnapshotter.TypeCount(entry.getKey(), entry.getValue()));
            if (pq.size() > n) pq.poll();
        }
        List<WorldSnapshotter.TypeCount> result = new ArrayList<>(pq);
        result.sort((a, b) -> Integer.compare(b.count, a.count));
        return result;
    }

    public static class ScanResult {
        public final String dimension;
        public final int centerX;
        public final int centerZ;
        public final int radius;
        public final int totalChunksInRange;
        public final int loadedChunksScanned;
        public final List<ChunkScore> topChunks;

        public ScanResult(String dimension, int centerX, int centerZ, int radius,
                          int totalChunksInRange, int loadedChunksScanned,
                          List<ChunkScore> topChunks) {
            this.dimension = dimension;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.radius = radius;
            this.totalChunksInRange = totalChunksInRange;
            this.loadedChunksScanned = loadedChunksScanned;
            this.topChunks = topChunks;
        }
    }

    public static class ChunkScore {
        public final int chunkX;
        public final int chunkZ;
        public final int score;
        public final int entityCount;
        public final int blockEntityCount;
        public final List<WorldSnapshotter.TypeCount> topEntityTypes;
        public final List<WorldSnapshotter.TypeCount> topBlockEntityTypes;

        public ChunkScore(int chunkX, int chunkZ, int score, int entityCount, int blockEntityCount,
                          List<WorldSnapshotter.TypeCount> topEntityTypes,
                          List<WorldSnapshotter.TypeCount> topBlockEntityTypes) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.score = score;
            this.entityCount = entityCount;
            this.blockEntityCount = blockEntityCount;
            this.topEntityTypes = topEntityTypes;
            this.topBlockEntityTypes = topBlockEntityTypes;
        }
    }
}
