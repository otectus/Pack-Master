package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class EnchantmentDumper extends AbstractRegistryDumper<Enchantment> {

    private static final String[] CATEGORIES = {
            "weapon", "armor", "tool", "bow", "crossbow", "trident", "fishing_rod", "misc"
    };

    // Pre-computed incompatibility map, built lazily on first use per dump
    private Map<ResourceLocation, List<ResourceLocation>> incompatibilityMap;

    @Override
    public String getDatasetId() { return "enchantments"; }

    @Override
    public String getDescription() {
        return "All registered enchantments with levels, rarity, and compatible items.";
    }

    @Override
    protected Map<ResourceLocation, Enchantment> getEntries() {
        Map<ResourceLocation, Enchantment> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.ENCHANTMENTS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, Enchantment enchantment) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        try {
            json.addProperty("display_name", enchantment.getFullname(1).getString().replaceAll(" [IV]+$", "").trim());
        } catch (Exception e) {
            json.addProperty("display_name", id.getPath());
        }

        json.addProperty("max_level", enchantment.getMaxLevel());
        json.addProperty("min_level", enchantment.getMinLevel());
        json.addProperty("rarity", enchantment.getRarity().name());
        json.addProperty("is_curse", enchantment.isCurse());
        json.addProperty("is_tradeable", enchantment.isTradeable());
        json.addProperty("is_discoverable", enchantment.isDiscoverable());
        json.addProperty("is_treasure", enchantment.isTreasureOnly());

        if (enchantment.category != null) {
            json.addProperty("category", enchantment.category.name());
        }

        // Incompatible enchantments (pre-computed)
        List<ResourceLocation> incompat = getIncompatibilityMap().getOrDefault(id, List.of());
        if (!incompat.isEmpty()) {
            JsonArray incompatible = new JsonArray();
            incompat.forEach(loc -> incompatible.add(loc.toString()));
            json.add("incompatible_with", incompatible);
        }

        json.addProperty("enchantment_class", enchantment.getClass().getName());

        return json;
    }

    private Map<ResourceLocation, List<ResourceLocation>> getIncompatibilityMap() {
        if (incompatibilityMap != null) return incompatibilityMap;

        incompatibilityMap = new LinkedHashMap<>();
        var entries = new ArrayList<>(ForgeRegistries.ENCHANTMENTS.getEntries());
        for (int i = 0; i < entries.size(); i++) {
            var a = entries.get(i);
            ResourceLocation aId = a.getKey().location();
            for (int j = i + 1; j < entries.size(); j++) {
                var b = entries.get(j);
                ResourceLocation bId = b.getKey().location();
                if (!a.getValue().isCompatibleWith(b.getValue())) {
                    incompatibilityMap.computeIfAbsent(aId, k -> new ArrayList<>()).add(bId);
                    incompatibilityMap.computeIfAbsent(bId, k -> new ArrayList<>()).add(aId);
                }
            }
        }
        // Sort each list for deterministic output
        incompatibilityMap.values().forEach(list -> list.sort(Comparator.comparing(ResourceLocation::toString)));
        return incompatibilityMap;
    }

    @Override
    protected Categorizer<Enchantment> getCategorizer() {
        return new Categorizer<>() {
            @Override
            public String categorize(Enchantment enchantment) {
                if (enchantment.category == null) return "uncategorized";
                return switch (enchantment.category) {
                    case WEAPON, BREAKABLE -> "weapon";
                    case ARMOR, ARMOR_HEAD, ARMOR_CHEST, ARMOR_LEGS, ARMOR_FEET, WEARABLE -> "armor";
                    case DIGGER -> "tool";
                    case BOW -> "bow";
                    case CROSSBOW -> "crossbow";
                    case TRIDENT -> "trident";
                    case FISHING_ROD -> "fishing_rod";
                    default -> "misc";
                };
            }

            @Override
            public String[] getKnownCategories() { return CATEGORIES; }
        };
    }
}
