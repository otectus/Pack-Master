package com.packmaster.forge.dumper.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * Dumps mob entities only (living creatures that spawn in the world),
 * categorized as peaceful, neutral, hostile, boss, or uncategorized.
 */
public class MobDumper extends AbstractRegistryDumper<EntityType<?>> {

    private static final String[] MOB_CATEGORIES = {
            "peaceful", "neutral", "hostile", "boss"
    };

    private final Categorizer<EntityType<?>> categorizer = new MobCategorizer();

    @Override
    public String getDatasetId() { return "mobs"; }

    @Override
    public String getDescription() {
        return "All mob entity types (vanilla + modded), excluding non-mob entities like " +
               "projectiles, vehicles, and decorations. " +
               "Categories: peaceful, neutral, hostile, boss, uncategorized.";
    }

    @Override
    protected Map<ResourceLocation, EntityType<?>> getEntries() {
        Map<ResourceLocation, EntityType<?>> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries()) {
            EntityType<?> type = entry.getValue();
            // Filter to mob-like entities only: anything with a living MobCategory
            // that isn't MISC (projectiles, vehicles, decorations, etc.)
            MobCategory cat = type.getCategory();
            if (cat == MobCategory.MISC) continue;

            entries.put(entry.getKey().location(), type);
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

        // Spawn egg
        ResourceLocation spawnEggId = null;
        try {
            var egg = net.minecraft.world.item.SpawnEggItem.byId(entityType);
            if (egg != null) {
                spawnEggId = ForgeRegistries.ITEMS.getKey(egg);
            }
        } catch (Exception ignored) {}
        if (spawnEggId != null) {
            json.addProperty("spawn_egg", spawnEggId.toString());
        }

        // Loot table
        try {
            json.addProperty("default_loot_table", entityType.getDefaultLootTable().toString());
        } catch (Exception ignored) {}

        json.addProperty("entity_class", entityType.getClass().getName());

        // Tags
        JsonArray tags = new JsonArray();
        try {
            var tagManager = ForgeRegistries.ENTITY_TYPES.tags();
            if (tagManager != null) {
                tagManager.getTagNames().forEach(tagKey -> {
                    var tag = tagManager.getTag(tagKey);
                    if (tag.contains(entityType)) {
                        tags.add(tagKey.location().toString());
                    }
                });
            }
        } catch (Exception ignored) {}
        if (tags.size() > 0) {
            json.add("tags", tags);
        }

        return json;
    }

    @Override
    protected Categorizer<EntityType<?>> getCategorizer() {
        return categorizer;
    }

    @SuppressWarnings("unchecked")
    private static class MobCategorizer implements Categorizer<EntityType<?>> {

        // Known boss entity type IDs
        private static final Set<String> BOSS_IDS = Set.of(
                "minecraft:ender_dragon",
                "minecraft:wither",
                "minecraft:elder_guardian",
                "minecraft:warden"
        );

        // Known neutral mob IDs that MobCategory marks as MONSTER or CREATURE
        // but are actually neutral (only attack when provoked)
        private static final Set<String> NEUTRAL_IDS = Set.of(
                "minecraft:wolf",
                "minecraft:bee",
                "minecraft:polar_bear",
                "minecraft:llama",
                "minecraft:trader_llama",
                "minecraft:panda",
                "minecraft:iron_golem",
                "minecraft:dolphin",
                "minecraft:goat"
        );

        // Enderman, zombified piglin, spider are neutral but in MONSTER category
        private static final Set<String> NEUTRAL_MONSTERS = Set.of(
                "minecraft:enderman",
                "minecraft:zombified_piglin",
                "minecraft:spider",
                "minecraft:cave_spider",
                "minecraft:piglin"
        );

        @Override
        public String categorize(EntityType<?> entityType) {
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entityType);
            String idStr = id != null ? id.toString() : "";

            // Boss check first — takes priority
            if (BOSS_IDS.contains(idStr)) {
                return "boss";
            }

            // Modded boss heuristics: check class name and entity type name
            if (id != null) {
                String path = id.getPath().toLowerCase();
                if (path.contains("boss") || path.endsWith("_king") || path.endsWith("_queen")
                        || path.endsWith("_lord")) {
                    return "boss";
                }
            }

            // Known neutrals that sit in odd MobCategories
            if (NEUTRAL_IDS.contains(idStr) || NEUTRAL_MONSTERS.contains(idStr)) {
                return "neutral";
            }

            // Categorize by MobCategory
            MobCategory cat = entityType.getCategory();
            switch (cat) {
                case MONSTER:
                    return "hostile";

                case CREATURE:
                case WATER_CREATURE:
                case WATER_AMBIENT:
                case UNDERGROUND_WATER_CREATURE:
                case AMBIENT:
                    return "peaceful";

                default:
                    return "uncategorized";
            }
        }

        @Override
        public String[] getKnownCategories() {
            return MOB_CATEGORIES;
        }
    }
}
