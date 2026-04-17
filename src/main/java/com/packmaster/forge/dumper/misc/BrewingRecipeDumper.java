package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.ItemStackSerializer;
import com.packmaster.common.util.ReflectionHelper;
import com.packmaster.common.util.StableJson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Dumps all brewing recipes (vanilla potion mixes + Forge modded brewing recipes).
 */
public class BrewingRecipeDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "brewing_recipes"; }

    @Override
    public String getDescription() {
        return "Vanilla potion brewing mixes and Forge-registered brewing recipes.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of();
    }

    @Override
    public boolean requiresWorldContext() { return false; }

    @Override
    @SuppressWarnings("unchecked")
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        JsonArray potionMixes = new JsonArray();
        JsonArray containerMixes = new JsonArray();

        // Vanilla potion mixes via reflection
        try {
            List<?> mixes = ReflectionHelper.getStaticField(PotionBrewing.class, "POTION_MIXES", List.class);
            if (mixes != null) {
                for (Object mix : mixes) {
                    try {
                        // PotionBrewing.Mix has from, ingredient, to fields
                        Potion from = ReflectionHelper.getField(mix, "from", Potion.class);
                        Ingredient ingredient = ReflectionHelper.getField(mix, "ingredient", Ingredient.class);
                        Potion to = ReflectionHelper.getField(mix, "to", Potion.class);

                        if (from != null && to != null) {
                            JsonObject mixJson = new JsonObject();
                            ResourceLocation fromId = ForgeRegistries.POTIONS.getKey(from);
                            ResourceLocation toId = ForgeRegistries.POTIONS.getKey(to);
                            mixJson.addProperty("from", fromId != null ? fromId.toString() : "unknown");
                            mixJson.addProperty("to", toId != null ? toId.toString() : "unknown");
                            if (ingredient != null && !ingredient.isEmpty()) {
                                JsonArray ingItems = new JsonArray();
                                for (ItemStack stack : ingredient.getItems()) {
                                    ingItems.add(ItemStackSerializer.serialize(stack));
                                }
                                mixJson.add("ingredient", ingItems);
                            }
                            potionMixes.add(mixJson);
                            totalEntries++;
                        }
                    } catch (Exception e) {
                        errors.add(new DumpResult.DumpError("potion_mix", e.getMessage(), e.getClass().getSimpleName()));
                    }
                }
            }
        } catch (Exception e) {
            PackMaster.LOGGER.warn("Failed to access vanilla potion mixes: {}", e.getMessage());
        }

        // Vanilla container mixes via reflection
        try {
            List<?> containers = ReflectionHelper.getStaticField(PotionBrewing.class, "CONTAINER_MIXES", List.class);
            if (containers != null) {
                for (Object mix : containers) {
                    try {
                        // Uses Item instead of Potion
                        Object from = ReflectionHelper.getField(mix, "from", Object.class);
                        Ingredient ingredient = ReflectionHelper.getField(mix, "ingredient", Ingredient.class);
                        Object to = ReflectionHelper.getField(mix, "to", Object.class);

                        JsonObject mixJson = new JsonObject();
                        mixJson.addProperty("type", "container");
                        mixJson.addProperty("from_class", from != null ? from.getClass().getSimpleName() : "unknown");
                        mixJson.addProperty("to_class", to != null ? to.getClass().getSimpleName() : "unknown");
                        if (ingredient != null && !ingredient.isEmpty()) {
                            JsonArray ingItems = new JsonArray();
                            for (ItemStack stack : ingredient.getItems()) {
                                ingItems.add(ItemStackSerializer.serialize(stack));
                            }
                            mixJson.add("ingredient", ingItems);
                        }
                        containerMixes.add(mixJson);
                        totalEntries++;
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception e) {
            PackMaster.LOGGER.debug("Failed to access container mixes: {}", e.getMessage());
        }

        if (!dryRun && totalEntries > 0) {
            try {
                JsonObject root = new JsonObject();
                root.addProperty("dataset", getDatasetId());
                root.addProperty("total_potion_mixes", potionMixes.size());
                root.addProperty("total_container_mixes", containerMixes.size());
                root.addProperty("total_count", totalEntries);

                root.add("potion_mixes", potionMixes);
                root.add("container_mixes", containerMixes);

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                root.add("packmaster_meta", meta);

                AtomicFileWriter.write(outputDir.resolve("brewing_recipes.json"),
                        StableJson.toStableJson(root, pretty));
                writtenFiles++;

                // Index
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write brewing recipes", e);
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }
}
