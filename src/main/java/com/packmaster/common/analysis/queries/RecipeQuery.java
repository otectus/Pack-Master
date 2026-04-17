package com.packmaster.common.analysis.queries;

import com.packmaster.common.analysis.GameDataIndex;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class RecipeQuery {

    /**
     * Items that are not produced by any recipe.
     * Filters out block items, spawn eggs, and other naturally recipe-less items.
     */
    public static List<ResourceLocation> itemsWithNoRecipe(GameDataIndex index, String namespace) {
        List<ResourceLocation> orphans = new ArrayList<>();
        Set<ResourceLocation> hasRecipe = index.getItemsWithRecipeOutput();

        for (ResourceLocation id : index.getAllItemIds()) {
            if (namespace != null && !id.getNamespace().equals(namespace)) continue;
            if (hasRecipe.contains(id)) continue;

            // Filter out items that naturally don't have recipes
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item instanceof BlockItem) continue;
            if (item instanceof SpawnEggItem) continue;
            if (id.getPath().equals("air")) continue;

            orphans.add(id);
        }

        orphans.sort(Comparator.comparing(ResourceLocation::toString));
        return orphans;
    }

    /**
     * Items where multiple recipes produce the same output.
     * Returns a map of output item -> list of recipe IDs.
     */
    public static Map<ResourceLocation, List<ResourceLocation>> duplicateRecipeOutputs(
            GameDataIndex index, String namespace) {
        Map<ResourceLocation, List<ResourceLocation>> duplicates = new LinkedHashMap<>();
        for (var entry : index.getOutputToRecipes().entrySet()) {
            if (namespace != null && !entry.getKey().getNamespace().equals(namespace)) continue;
            if (entry.getValue().size() > 1) {
                duplicates.put(entry.getKey(), entry.getValue());
            }
        }
        return duplicates;
    }
}
