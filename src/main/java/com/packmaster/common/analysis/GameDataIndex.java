package com.packmaster.common.analysis;

import com.packmaster.PackMaster;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory index of game data for fast analysis queries.
 * Built lazily on first query from live registries and RecipeManager.
 * Invalidated on server stop.
 */
public class GameDataIndex {

    private static volatile GameDataIndex instance;

    // Recipe indexes
    private final Map<ResourceLocation, List<ResourceLocation>> outputToRecipes = new HashMap<>();
    private final Map<ResourceLocation, List<ResourceLocation>> inputToRecipes = new HashMap<>();

    // Mod contribution counts
    private final Map<String, int[]> modCounts = new LinkedHashMap<>(); // [items, blocks, entities, recipes]
    private static final int IDX_ITEMS = 0, IDX_BLOCKS = 1, IDX_ENTITIES = 2, IDX_RECIPES = 3;

    // Spawn egg mapping
    private final Set<ResourceLocation> entitiesWithSpawnEggs = new HashSet<>();

    // All items/blocks/entities for iteration
    private final Set<ResourceLocation> allItemIds = new LinkedHashSet<>();
    private final Set<ResourceLocation> allBlockIds = new LinkedHashSet<>();
    private final Set<ResourceLocation> allEntityIds = new LinkedHashSet<>();
    private final Set<ResourceLocation> itemsWithRecipeOutput = new HashSet<>();

    // Display name cache
    private final Map<ResourceLocation, String> displayNames = new ConcurrentHashMap<>();

    private GameDataIndex() {}

    public static GameDataIndex get(MinecraftServer server) {
        if (instance != null) return instance;
        synchronized (GameDataIndex.class) {
            if (instance != null) return instance;
            instance = new GameDataIndex();
            instance.build(server);
            return instance;
        }
    }

    public static void invalidate() {
        instance = null;
        com.packmaster.common.categorize.ItemCategorizer.clearCache();
    }

    private void build(MinecraftServer server) {
        long start = System.currentTimeMillis();

        // Index items
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            ResourceLocation id = entry.getKey().location();
            allItemIds.add(id);
            modCounts.computeIfAbsent(id.getNamespace(), k -> new int[4])[IDX_ITEMS]++;

            // Spawn egg check
            if (entry.getValue() instanceof SpawnEggItem eggItem) {
                var entityType = eggItem.getType(null);
                if (entityType != null) {
                    ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(entityType);
                    if (entityId != null) {
                        entitiesWithSpawnEggs.add(entityId);
                    }
                }
            }

            // Cache display name
            try {
                displayNames.put(id, new ItemStack(entry.getValue()).getHoverName().getString());
            } catch (Exception ignored) {}
        }

        // Index blocks
        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            ResourceLocation id = entry.getKey().location();
            allBlockIds.add(id);
            modCounts.computeIfAbsent(id.getNamespace(), k -> new int[4])[IDX_BLOCKS]++;
        }

        // Index entities
        for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries()) {
            ResourceLocation id = entry.getKey().location();
            allEntityIds.add(id);
            modCounts.computeIfAbsent(id.getNamespace(), k -> new int[4])[IDX_ENTITIES]++;
        }

        // Index recipes
        try {
            var recipeManager = server.getRecipeManager();
            var registryAccess = server.registryAccess();

            for (Recipe<?> recipe : recipeManager.getRecipes()) {
                ResourceLocation recipeId = recipe.getId();
                modCounts.computeIfAbsent(recipeId.getNamespace(), k -> new int[4])[IDX_RECIPES]++;

                // Output index
                try {
                    ItemStack output = recipe.getResultItem(registryAccess);
                    if (!output.isEmpty()) {
                        ResourceLocation outputId = ForgeRegistries.ITEMS.getKey(output.getItem());
                        if (outputId != null) {
                            outputToRecipes.computeIfAbsent(outputId, k -> new ArrayList<>()).add(recipeId);
                            itemsWithRecipeOutput.add(outputId);
                        }
                    }
                } catch (Exception ignored) {}

                // Input index
                try {
                    for (Ingredient ingredient : recipe.getIngredients()) {
                        if (ingredient.isEmpty()) continue;
                        for (ItemStack stack : ingredient.getItems()) {
                            ResourceLocation inputId = ForgeRegistries.ITEMS.getKey(stack.getItem());
                            if (inputId != null) {
                                inputToRecipes.computeIfAbsent(inputId, k -> new ArrayList<>()).add(recipeId);
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            PackMaster.LOGGER.warn("Failed to index recipes: {}", e.getMessage());
        }

        long elapsed = System.currentTimeMillis() - start;
        PackMaster.LOGGER.info("GameDataIndex built in {}ms: {} items, {} blocks, {} entities",
                elapsed, allItemIds.size(), allBlockIds.size(), allEntityIds.size());
    }

    // --- Accessors ---

    public Map<ResourceLocation, List<ResourceLocation>> getOutputToRecipes() { return Collections.unmodifiableMap(outputToRecipes); }
    public Map<ResourceLocation, List<ResourceLocation>> getInputToRecipes() { return Collections.unmodifiableMap(inputToRecipes); }
    public Map<String, int[]> getModCounts() { return Collections.unmodifiableMap(modCounts); }
    public Set<ResourceLocation> getEntitiesWithSpawnEggs() { return Collections.unmodifiableSet(entitiesWithSpawnEggs); }
    public Set<ResourceLocation> getAllItemIds() { return Collections.unmodifiableSet(allItemIds); }
    public Set<ResourceLocation> getAllBlockIds() { return Collections.unmodifiableSet(allBlockIds); }
    public Set<ResourceLocation> getAllEntityIds() { return Collections.unmodifiableSet(allEntityIds); }
    public Set<ResourceLocation> getItemsWithRecipeOutput() { return Collections.unmodifiableSet(itemsWithRecipeOutput); }
    public Map<ResourceLocation, String> getDisplayNames() { return Collections.unmodifiableMap(displayNames); }

    public List<ResourceLocation> recipesFor(ResourceLocation outputItem) {
        return outputToRecipes.getOrDefault(outputItem, Collections.emptyList());
    }

    public List<ResourceLocation> recipesUsing(ResourceLocation inputItem) {
        return inputToRecipes.getOrDefault(inputItem, Collections.emptyList());
    }

    public String getDisplayName(ResourceLocation itemId) {
        return displayNames.getOrDefault(itemId, itemId.getPath());
    }
}
