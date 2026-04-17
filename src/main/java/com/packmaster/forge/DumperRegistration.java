package com.packmaster.forge;

import com.packmaster.common.dump.DatasetRegistry;
import com.packmaster.forge.dumper.DataDrivenRegistryDumper;
import com.packmaster.forge.dumper.loot.LootTableDumper;
import com.packmaster.forge.dumper.misc.*;
import com.packmaster.forge.dumper.recipe.RecipeDumper;
import com.packmaster.forge.dumper.registry.*;
import com.packmaster.forge.dumper.tag.TagDumper;
import com.packmaster.forge.dumper.trade.VillagerTradeDumper;
import com.packmaster.forge.dumper.worldgen.WorldgenDumper;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ChatType;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Registers all dataset dumpers at mod initialization time.
 */
public final class DumperRegistration {

    private DumperRegistration() {}

    public static void registerAll() {
        // Registries
        DatasetRegistry.register(new ItemDumper());
        DatasetRegistry.register(new BlockDumper());
        DatasetRegistry.register(new EntityDumper());
        DatasetRegistry.register(new MobDumper());
        DatasetRegistry.register(new FluidDumper());

        // Tags
        DatasetRegistry.register(new TagDumper<>("tags/items", "Item tags (vanilla + forge + modded)",
                ForgeRegistries.ITEMS, item -> ForgeRegistries.ITEMS.getKey(item)));
        DatasetRegistry.register(new TagDumper<>("tags/blocks", "Block tags (vanilla + forge + modded)",
                ForgeRegistries.BLOCKS, block -> ForgeRegistries.BLOCKS.getKey(block)));
        DatasetRegistry.register(new TagDumper<>("tags/entities", "Entity type tags",
                ForgeRegistries.ENTITY_TYPES, et -> ForgeRegistries.ENTITY_TYPES.getKey(et)));

        // Recipes, Loot Tables
        DatasetRegistry.register(new RecipeDumper());
        DatasetRegistry.register(new LootTableDumper());

        // Miscellaneous registries
        DatasetRegistry.register(new EnchantmentDumper());
        DatasetRegistry.register(new MobEffectDumper());
        DatasetRegistry.register(new AttributeDumper());
        DatasetRegistry.register(new SoundEventDumper());

        // World-context
        DatasetRegistry.register(new BiomeDumper());
        DatasetRegistry.register(new DimensionDumper());
        DatasetRegistry.register(new AdvancementDumper());

        // Trades, Worldgen, Spawn Eggs
        DatasetRegistry.register(new VillagerTradeDumper());
        DatasetRegistry.register(new SpawnEggDumper());
        DatasetRegistry.register(new WorldgenDumper(WorldgenDumper.WorldgenType.CONFIGURED_FEATURES));
        DatasetRegistry.register(new WorldgenDumper(WorldgenDumper.WorldgenType.PLACED_FEATURES));
        DatasetRegistry.register(new WorldgenDumper(WorldgenDumper.WorldgenType.STRUCTURES));

        // New: Tier 1 datasets
        DatasetRegistry.register(new GameRuleDumper());
        DatasetRegistry.register(new BrewingRecipeDumper());
        DatasetRegistry.register(new CreativeTabDumper());

        // New: Tier 2 datasets
        DatasetRegistry.register(new DataPackDumper());
        DatasetRegistry.register(new PaintingVariantDumper());

        // Data-driven registries (codec-serialized)
        DatasetRegistry.register(new DataDrivenRegistryDumper<>(
                "damage_types",
                "All damage types with scaling, exhaustion, and effects (1.20+ data-driven).",
                Registries.DAMAGE_TYPE,
                DamageType.CODEC));

        DatasetRegistry.register(new DataDrivenRegistryDumper<>(
                "trim_patterns",
                "All armor trim patterns with template items and asset IDs.",
                Registries.TRIM_PATTERN,
                TrimPattern.DIRECT_CODEC));

        DatasetRegistry.register(new DataDrivenRegistryDumper<>(
                "trim_materials",
                "All armor trim materials with ingredients and model indices.",
                Registries.TRIM_MATERIAL,
                TrimMaterial.DIRECT_CODEC));

        DatasetRegistry.register(new DataDrivenRegistryDumper<>(
                "chat_types",
                "Data-driven chat type registry: decoration, narration, and style per type.",
                Registries.CHAT_TYPE,
                ChatType.CODEC));
    }
}
