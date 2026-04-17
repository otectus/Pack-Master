package com.packmaster.common.lag;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Captures per-level entity/block-entity/chunk statistics from loaded data only.
 */
public final class WorldSnapshotter {

    private WorldSnapshotter() {}

    public static WorldSnapshot capture(MinecraftServer server, int topN, int maxTypes,
                                        @Nullable ResourceLocation dimensionFilter) {
        List<LevelSnapshot> levels = new ArrayList<>();

        for (ServerLevel level : server.getAllLevels()) {
            ResourceLocation dimId = level.dimension().location();
            if (dimensionFilter != null && !dimId.equals(dimensionFilter)) {
                continue;
            }

            int loadedChunks = level.getChunkSource().getLoadedChunksCount();
            int playerCount = level.players().size();

            // Count entities by type
            Map<String, Integer> entityCounts = new HashMap<>();
            int totalEntities = 0;
            for (Entity entity : level.getAllEntities()) {
                totalEntities++;
                ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
                String key = typeId != null ? typeId.toString() : entity.getType().toString();
                if (entityCounts.size() < maxTypes || entityCounts.containsKey(key)) {
                    entityCounts.merge(key, 1, Integer::sum);
                }
            }

            // Count block entities by scanning loaded chunks discovered via entity positions
            // and player positions. This avoids the protected ChunkMap.getChunks() API.
            Map<String, Integer> blockEntityCounts = new HashMap<>();
            int totalBlockEntities = 0;
            Set<Long> visitedChunks = new HashSet<>();

            // Collect chunk positions from entities and players
            for (Entity entity : level.getAllEntities()) {
                visitedChunks.add(ChunkPos.asLong(entity.blockPosition().getX() >> 4,
                        entity.blockPosition().getZ() >> 4));
            }
            // Also add chunks around each player (covers render distance area roughly)
            for (net.minecraft.server.level.ServerPlayer player : level.players()) {
                int pcx = player.blockPosition().getX() >> 4;
                int pcz = player.blockPosition().getZ() >> 4;
                int viewDist = level.getServer().getPlayerList().getViewDistance();
                for (int dx = -viewDist; dx <= viewDist; dx++) {
                    for (int dz = -viewDist; dz <= viewDist; dz++) {
                        visitedChunks.add(ChunkPos.asLong(pcx + dx, pcz + dz));
                    }
                }
            }

            for (long packed : visitedChunks) {
                int cx = ChunkPos.getX(packed);
                int cz = ChunkPos.getZ(packed);
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    totalBlockEntities++;
                    ResourceLocation beTypeId = ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(be.getType());
                    String key = beTypeId != null ? beTypeId.toString() : be.getType().toString();
                    if (blockEntityCounts.size() < maxTypes || blockEntityCounts.containsKey(key)) {
                        blockEntityCounts.merge(key, 1, Integer::sum);
                    }
                }
            }

            List<TypeCount> topEntities = getTopN(entityCounts, topN);
            List<TypeCount> topBlockEntities = getTopN(blockEntityCounts, topN);

            levels.add(new LevelSnapshot(
                    dimId.toString(), loadedChunks, playerCount,
                    totalEntities, topEntities,
                    totalBlockEntities, topBlockEntities
            ));
        }

        return new WorldSnapshot(levels);
    }

    private static List<TypeCount> getTopN(Map<String, Integer> counts, int n) {
        PriorityQueue<TypeCount> pq = new PriorityQueue<>(Comparator.comparingInt(a -> a.count));
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            pq.offer(new TypeCount(entry.getKey(), entry.getValue()));
            if (pq.size() > n) {
                pq.poll();
            }
        }
        List<TypeCount> result = new ArrayList<>(pq);
        result.sort((a, b) -> Integer.compare(b.count, a.count));
        return result;
    }

    public static class WorldSnapshot {
        public final List<LevelSnapshot> levels;

        public WorldSnapshot(List<LevelSnapshot> levels) {
            this.levels = levels;
        }
    }

    public static class LevelSnapshot {
        public final String dimension;
        public final int loadedChunks;
        public final int playerCount;
        public final int totalEntities;
        public final List<TypeCount> topEntities;
        public final int totalBlockEntities;
        public final List<TypeCount> topBlockEntities;

        public LevelSnapshot(String dimension, int loadedChunks, int playerCount,
                             int totalEntities, List<TypeCount> topEntities,
                             int totalBlockEntities, List<TypeCount> topBlockEntities) {
            this.dimension = dimension;
            this.loadedChunks = loadedChunks;
            this.playerCount = playerCount;
            this.totalEntities = totalEntities;
            this.topEntities = topEntities;
            this.totalBlockEntities = totalBlockEntities;
            this.topBlockEntities = topBlockEntities;
        }
    }

    public static class TypeCount {
        public final String type;
        public final int count;

        public TypeCount(String type, int count) {
            this.type = type;
            this.count = count;
        }
    }
}
