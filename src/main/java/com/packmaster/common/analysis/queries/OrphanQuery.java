package com.packmaster.common.analysis.queries;

import com.packmaster.common.analysis.GameDataIndex;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class OrphanQuery {

    /**
     * Summonable entities that have no spawn egg.
     */
    public static List<ResourceLocation> entitiesWithoutSpawnEggs(GameDataIndex index, String namespace) {
        List<ResourceLocation> orphans = new ArrayList<>();
        Set<ResourceLocation> hasEgg = index.getEntitiesWithSpawnEggs();

        for (ResourceLocation id : index.getAllEntityIds()) {
            if (namespace != null && !id.getNamespace().equals(namespace)) continue;
            if (hasEgg.contains(id)) continue;

            // Only include summonable entities
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type != null && type.canSummon()) {
                orphans.add(id);
            }
        }

        orphans.sort(Comparator.comparing(ResourceLocation::toString));
        return orphans;
    }
}
