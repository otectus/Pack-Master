package com.packmaster.forge.dumper.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.ItemStackSerializer;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.ReflectionHelper;
import com.packmaster.common.util.StableJson;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

public class RecipeDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "recipes"; }

    @Override
    public String getDescription() {
        return "All registered recipes (vanilla + modded). Organized by recipe type, output item, and source mod. " +
               "Includes result item, shaped patterns, smithing details, and cooking parameters.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains", "category");
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
    public boolean isMainThreadOnly() { return true; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        if (server == null) {
            return new DumpResult(getDatasetId(), 0, 0, 0,
                    System.currentTimeMillis() - startTime, outputDir, errors);
        }

        RecipeManager recipeManager = server.getRecipeManager();
        RegistryAccess registryAccess = server.registryAccess();
        JsonArray indexEntries = new JsonArray();

        // Get all recipes, sorted
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        recipeManager.getRecipes().forEach(r -> recipes.add(new RecipeHolder<>(r)));
        recipes.sort(Comparator.comparing(r -> r.id.toString()));

        for (RecipeHolder<?> holder : recipes) {
            ResourceLocation recipeId = holder.id;
            Recipe<?> recipe = holder.recipe;

            if (!filter.matchesResourceLocation(recipeId)) continue;

            totalEntries++;

            if (dryRun) {
                JsonObject ie = new JsonObject();
                ie.addProperty("id", recipeId.toString());
                ie.addProperty("type", getRecipeTypeId(recipe));
                indexEntries.add(ie);
                continue;
            }

            try {
                JsonObject json = serializeRecipe(recipeId, recipe, registryAccess, runTimestamp);
                String content = StableJson.toStableJson(json, pretty);
                String typeId = getRecipeTypeId(recipe);
                String safeTypeId = PathSanitizer.sanitize(typeId).replace(':', '_').replace('/', '_');

                // by_type
                Path byTypePath = outputDir.resolve("by_type").resolve(safeTypeId)
                        .resolve(PathSanitizer.sanitize(recipeId.getNamespace()))
                        .resolve(PathSanitizer.sanitize(recipeId.getPath()) + ".json");
                AtomicFileWriter.write(byTypePath, content);
                writtenFiles++;

                // by_mod
                Path byModPath = outputDir.resolve("by_mod")
                        .resolve(PathSanitizer.sanitize(recipeId.getNamespace()))
                        .resolve(PathSanitizer.sanitize(recipeId.getPath()) + ".json");
                AtomicFileWriter.write(byModPath, content);
                writtenFiles++;

                // by_output
                try {
                    ItemStack output = recipe.getResultItem(registryAccess);
                    if (!output.isEmpty()) {
                        ResourceLocation outputId = ForgeRegistries.ITEMS.getKey(output.getItem());
                        if (outputId != null) {
                            Path byOutputPath = outputDir.resolve("by_output")
                                    .resolve(PathSanitizer.sanitize(outputId.getNamespace()))
                                    .resolve(PathSanitizer.sanitize(outputId.getPath()))
                                    .resolve(PathSanitizer.sanitize(recipeId.getNamespace())
                                            + "__" + PathSanitizer.sanitize(recipeId.getPath()) + ".json");
                            AtomicFileWriter.write(byOutputPath, content);
                            writtenFiles++;
                        }
                    }
                } catch (Exception ignored) {}

                // Index entry
                JsonObject ie = new JsonObject();
                ie.addProperty("id", recipeId.toString());
                ie.addProperty("namespace", recipeId.getNamespace());
                ie.addProperty("type", typeId);
                try {
                    ItemStack output = recipe.getResultItem(registryAccess);
                    if (!output.isEmpty()) {
                        ResourceLocation oid = ForgeRegistries.ITEMS.getKey(output.getItem());
                        if (oid != null) ie.addProperty("output_item", oid.toString());
                        ie.addProperty("output_count", output.getCount());
                    }
                } catch (Exception ignored) {}
                indexEntries.add(ie);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump recipe: {}", recipeId, e);
                errors.add(new DumpResult.DumpError(recipeId.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        // Write index
        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);

                // Type summary
                Map<String, Integer> typeCounts = new LinkedHashMap<>();
                for (JsonElement e : indexEntries) {
                    String type = e.getAsJsonObject().has("type")
                            ? e.getAsJsonObject().get("type").getAsString() : "unknown";
                    typeCounts.merge(type, 1, Integer::sum);
                }
                JsonObject typeSummary = new JsonObject();
                typeCounts.entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .forEach(entry -> typeSummary.addProperty(entry.getKey(), entry.getValue()));
                index.add("type_summary", typeSummary);

                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write recipe index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write recipe errors", e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }

    private JsonObject serializeRecipe(ResourceLocation id, Recipe<?> recipe,
                                       RegistryAccess registryAccess, String runTimestamp) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());
        json.addProperty("type", getRecipeTypeId(recipe));
        json.addProperty("group", recipe.getGroup());
        json.addProperty("recipe_class", recipe.getClass().getName());

        // Result output
        try {
            ItemStack resultStack = recipe.getResultItem(registryAccess);
            if (!resultStack.isEmpty()) {
                json.add("result", ItemStackSerializer.serialize(resultStack));
            }
        } catch (Exception e) {
            json.addProperty("result_error", "Could not resolve result: " + e.getMessage());
        }

        // Ingredients
        JsonArray ingredients = new JsonArray();
        for (Ingredient ingredient : recipe.getIngredients()) {
            ingredients.add(serializeIngredient(ingredient));
        }
        json.add("ingredients", ingredients);

        // Type-specific data
        try {
            if (recipe instanceof ShapedRecipe shaped) {
                json.addProperty("width", shaped.getWidth());
                json.addProperty("height", shaped.getHeight());

                // Reconstruct the crafting grid pattern from ingredients
                JsonArray pattern = new JsonArray();
                var ings = shaped.getIngredients();
                for (int row = 0; row < shaped.getHeight(); row++) {
                    JsonArray rowArr = new JsonArray();
                    for (int col = 0; col < shaped.getWidth(); col++) {
                        int idx = row * shaped.getWidth() + col;
                        if (idx < ings.size() && !ings.get(idx).isEmpty()) {
                            rowArr.add(serializeIngredient(ings.get(idx)));
                        } else {
                            rowArr.add(JsonNull.INSTANCE);
                        }
                    }
                    pattern.add(rowArr);
                }
                json.add("pattern", pattern);
            }

            if (recipe instanceof ShapelessRecipe) {
                json.addProperty("shapeless", true);
            }

            if (recipe instanceof AbstractCookingRecipe cooking) {
                json.addProperty("cooking_time", cooking.getCookingTime());
                json.addProperty("experience", cooking.getExperience());
            }

            if (recipe instanceof SmithingRecipe) {
                json.addProperty("smithing", true);

                // SmithingTransformRecipe and SmithingTrimRecipe have template, base, addition fields
                if (recipe instanceof SmithingTransformRecipe) {
                    json.addProperty("smithing_type", "transform");
                    Ingredient template = ReflectionHelper.getField(recipe, "template", Ingredient.class);
                    Ingredient base = ReflectionHelper.getField(recipe, "base", Ingredient.class);
                    Ingredient addition = ReflectionHelper.getField(recipe, "addition", Ingredient.class);
                    if (template != null) json.add("template", serializeIngredient(template));
                    if (base != null) json.add("base", serializeIngredient(base));
                    if (addition != null) json.add("addition", serializeIngredient(addition));
                } else if (recipe instanceof SmithingTrimRecipe) {
                    json.addProperty("smithing_type", "trim");
                    Ingredient template = ReflectionHelper.getField(recipe, "template", Ingredient.class);
                    Ingredient base = ReflectionHelper.getField(recipe, "base", Ingredient.class);
                    Ingredient addition = ReflectionHelper.getField(recipe, "addition", Ingredient.class);
                    if (template != null) json.add("template", serializeIngredient(template));
                    if (base != null) json.add("base", serializeIngredient(base));
                    if (addition != null) json.add("addition", serializeIngredient(addition));
                }
            }

            if (recipe instanceof SingleItemRecipe) {
                json.addProperty("single_item_recipe", true);
                if (recipe instanceof StonecutterRecipe) {
                    json.addProperty("stonecutter", true);
                }
            }
        } catch (Exception e) {
            json.addProperty("type_data_error", e.getMessage());
        }

        JsonObject meta = new JsonObject();
        meta.addProperty("dump_timestamp", runTimestamp);
        json.add("packmaster_meta", meta);

        return json;
    }

    private JsonObject serializeIngredient(Ingredient ingredient) {
        JsonObject ing = new JsonObject();
        if (ingredient.isEmpty()) {
            ing.addProperty("empty", true);
            return ing;
        }
        JsonArray items = new JsonArray();
        for (ItemStack stack : ingredient.getItems()) {
            items.add(ItemStackSerializer.serialize(stack));
        }
        ing.add("matching_items", items);
        return ing;
    }

    private String getRecipeTypeId(Recipe<?> recipe) {
        ResourceLocation typeId = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
        return typeId != null ? typeId.toString() : recipe.getType().toString();
    }

    private void writeErrors(Path outputDir, List<DumpResult.DumpError> errors, boolean pretty) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("total_errors", errors.size());
        JsonArray arr = new JsonArray();
        errors.forEach(e -> {
            JsonObject o = new JsonObject();
            o.addProperty("id", e.getEntryId());
            o.addProperty("error", e.getMessage());
            o.addProperty("exception_type", e.getExceptionType());
            arr.add(o);
        });
        root.add("errors", arr);
        AtomicFileWriter.write(outputDir.resolve("errors.json"), StableJson.toStableJson(root, pretty));
    }

    /**
     * Wrapper to hold recipe ID and recipe together since 1.20.1 RecipeManager
     * returns Recipe<?> without the ID directly on the object.
     */
    private static class RecipeHolder<T extends Recipe<?>> {
        final ResourceLocation id;
        final T recipe;

        @SuppressWarnings("unchecked")
        RecipeHolder(Recipe<?> recipe) {
            this.id = recipe.getId();
            this.recipe = (T) recipe;
        }
    }
}
