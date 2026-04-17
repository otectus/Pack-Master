package com.packmaster.forge.dumper.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class EntityDumper extends AbstractRegistryDumper<EntityType<?>> {

    private static final String[] ENTITY_CATEGORIES = {
            "hostile", "passive", "neutral", "water", "ambient", "projectile",
            "vehicle", "decoration", "misc"
    };

    private final Categorizer<EntityType<?>> categorizer = new EntityCategorizer();

    @Override
    public String getDatasetId() { return "registries/entities"; }

    @Override
    public String getDescription() {
        return "All registered entity types with default attributes, loot tables, and tracking info (vanilla + modded). " +
               "Categories: hostile, passive, neutral, water, ambient, projectile, vehicle, decoration, misc, uncategorized.";
    }

    @Override
    protected Map<ResourceLocation, EntityType<?>> getEntries() {
        Map<ResourceLocation, EntityType<?>> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, EntityType<?> entityType) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        try {
            json.addProperty("display_name", entityType.getDescription().getString());
        } catch (Exception e) {
            json.addProperty("display_name", id.getPath());
        }

        json.addProperty("mob_category", entityType.getCategory().name());
        json.addProperty("is_summonable", entityType.canSummon());
        json.addProperty("fireproof", entityType.fireImmune());
        json.addProperty("can_serialize", entityType.canSerialize());

        try {
            json.addProperty("width", entityType.getWidth());
            json.addProperty("height", entityType.getHeight());
        } catch (Exception ignored) {}

        // Default loot table
        try {
            ResourceLocation lootTable = entityType.getDefaultLootTable();
            if (lootTable != null) {
                json.addProperty("default_loot_table", lootTable.toString());
            }
        } catch (Exception ignored) {}

        // Tracking range and update interval
        try {
            json.addProperty("client_tracking_range", entityType.clientTrackingRange());
            json.addProperty("update_interval", entityType.updateInterval());
        } catch (Exception ignored) {}

        // Default attributes (for LivingEntity types)
        try {
            if (DefaultAttributes.hasSupplier(entityType)) {
                @SuppressWarnings("unchecked")
                AttributeSupplier supplier = DefaultAttributes.getSupplier(
                        (EntityType<? extends net.minecraft.world.entity.LivingEntity>) entityType);
                JsonObject attrs = new JsonObject();
                for (var attrEntry : ForgeRegistries.ATTRIBUTES.getEntries()) {
                    Attribute attr = attrEntry.getValue();
                    try {
                        if (supplier.hasAttribute(attr)) {
                            double val = supplier.getBaseValue(attr);
                            ResourceLocation attrId = attrEntry.getKey().location();
                            attrs.addProperty(attrId.toString(), val);
                        }
                    } catch (Exception ignored) {}
                }
                if (attrs.size() > 0) {
                    json.add("default_attributes", attrs);
                }
            }
        } catch (Exception ignored) {}

        // Tags
        try {
            var tagManager = ForgeRegistries.ENTITY_TYPES.tags();
            if (tagManager != null) {
                JsonArray tags = new JsonArray();
                tagManager.getTagNames().forEach(tagKey -> {
                    var tag = tagManager.getTag(tagKey);
                    if (tag != null && tag.contains(entityType)) {
                        tags.add(tagKey.location().toString());
                    }
                });
                if (tags.size() > 0) {
                    json.add("tags", tags);
                }
            }
        } catch (Exception ignored) {}

        json.addProperty("entity_class", entityType.getClass().getName());

        return json;
    }

    @Override
    protected Categorizer<EntityType<?>> getCategorizer() {
        return categorizer;
    }

    private static class EntityCategorizer implements Categorizer<EntityType<?>> {
        @Override
        public String categorize(EntityType<?> entityType) {
            MobCategory cat = entityType.getCategory();
            switch (cat) {
                case MONSTER: return "hostile";
                case CREATURE: return "passive";
                case WATER_CREATURE:
                case WATER_AMBIENT:
                case UNDERGROUND_WATER_CREATURE: return "water";
                case AMBIENT: return "ambient";
                case MISC: {
                    String name = entityType.toShortString();
                    if (name.contains("arrow") || name.contains("fireball")
                            || name.contains("snowball") || name.contains("egg")
                            || name.contains("ender_pearl") || name.contains("trident")
                            || name.contains("potion") || name.contains("shulker_bullet")
                            || name.contains("llama_spit") || name.contains("wither_skull")
                            || name.contains("dragon_fireball") || name.contains("firework")) {
                        return "projectile";
                    }
                    if (name.contains("boat") || name.contains("minecart")) {
                        return "vehicle";
                    }
                    if (name.contains("painting") || name.contains("item_frame")
                            || name.contains("armor_stand") || name.contains("glow_item_frame")) {
                        return "decoration";
                    }
                    return "misc";
                }
                default: return "uncategorized";
            }
        }

        @Override
        public String[] getKnownCategories() {
            return ENTITY_CATEGORIES;
        }
    }
}
