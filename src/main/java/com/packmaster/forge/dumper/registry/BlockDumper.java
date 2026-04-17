package com.packmaster.forge.dumper.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class BlockDumper extends AbstractRegistryDumper<Block> {

    private static final String[] BLOCK_CATEGORIES = {
            "ore", "stone", "wood", "plant", "fluid", "redstone", "decoration",
            "utility", "light", "rail", "stairs_slabs", "glass", "wool_carpet",
            "concrete", "terracotta", "coral", "sculk", "misc"
    };

    private final Categorizer<Block> categorizer = new BlockCategorizer();

    @Override
    public String getDatasetId() { return "registries/blocks"; }

    @Override
    public String getDescription() {
        return "All registered blocks (vanilla + modded) with properties and state info. " +
               "Categories: ore, stone, wood, plant, fluid, redstone, decoration, utility, " +
               "light, rail, stairs_slabs, glass, wool_carpet, concrete, terracotta, coral, sculk, misc, uncategorized.";
    }

    @Override
    protected Map<ResourceLocation, Block> getEntries() {
        Map<ResourceLocation, Block> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, Block block) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        try {
            json.addProperty("display_name", block.getName().getString());
        } catch (Exception e) {
            json.addProperty("display_name", id.getPath());
        }

        BlockState defaultState = block.defaultBlockState();
        json.addProperty("hardness", block.defaultDestroyTime());
        json.addProperty("blast_resistance", block.getExplosionResistance());
        json.addProperty("requires_tool", defaultState.requiresCorrectToolForDrops());
        json.addProperty("has_collision", defaultState.blocksMotion());

        try {
            json.addProperty("light_emission", defaultState.getLightEmission());
        } catch (Exception ignored) {}

        json.addProperty("is_air", defaultState.isAir());
        json.addProperty("block_class", block.getClass().getName());

        // Block state properties
        Collection<Property<?>> stateProps = block.getStateDefinition().getProperties();
        if (!stateProps.isEmpty()) {
            JsonObject props = new JsonObject();
            for (Property<?> prop : stateProps) {
                JsonArray values = new JsonArray();
                for (Object val : prop.getPossibleValues()) {
                    values.add(val.toString());
                }
                props.add(prop.getName(), values);
            }
            json.add("block_state_properties", props);
        }

        // Tags via item stack tags (blocks don't have direct tag iteration in 1.20.1 forge easily)
        // We'll capture tags in the tag dumper instead
        return json;
    }

    @Override
    protected Categorizer<Block> getCategorizer() {
        return categorizer;
    }

    private static class BlockCategorizer implements Categorizer<Block> {
        @Override
        public String categorize(Block block) {
            if (block instanceof DropExperienceBlock) return "ore";
            if (block instanceof StairBlock || block instanceof SlabBlock) return "stairs_slabs";
            if (block instanceof LiquidBlock) return "fluid";
            if (block instanceof BushBlock || block instanceof VineBlock
                    || block instanceof CropBlock || block instanceof StemBlock
                    || block instanceof SaplingBlock) return "plant";
            if (block instanceof RedStoneWireBlock || block instanceof RepeaterBlock
                    || block instanceof ComparatorBlock || block instanceof PistonBaseBlock
                    || block instanceof ObserverBlock || block instanceof LeverBlock
                    || block instanceof ButtonBlock || block instanceof PressurePlateBlock
                    || block instanceof TripWireHookBlock || block instanceof DaylightDetectorBlock
                    || block instanceof DropperBlock || block instanceof DispenserBlock
                    || block instanceof HopperBlock) return "redstone";
            if (block instanceof BaseRailBlock) return "rail";
            if (block instanceof GlassBlock || block instanceof StainedGlassBlock
                    || block instanceof StainedGlassPaneBlock || block instanceof IronBarsBlock) return "glass";
            if (block instanceof WoolCarpetBlock) return "wool_carpet";
            if (block instanceof TorchBlock || block instanceof LanternBlock
                    || block instanceof CandleBlock || block instanceof SeaPickleBlock
                    || block instanceof GlowLichenBlock) return "light";
            if (block instanceof SculkBlock || block instanceof SculkSensorBlock
                    || block instanceof SculkShriekerBlock
                    || block instanceof SculkVeinBlock) return "sculk";

            // Check path-based heuristics
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            String path = id != null ? id.getPath() : "";

            if (path.contains("ore")) return "ore";
            if (path.contains("log") || path.contains("planks") || path.contains("wood")) return "wood";
            if (path.contains("stone") || path.contains("cobble") || path.contains("bricks")
                    || path.contains("deepslate") || path.contains("granite")
                    || path.contains("diorite") || path.contains("andesite")) return "stone";
            if (path.contains("concrete")) return "concrete";
            if (path.contains("terracotta")) return "terracotta";
            if (path.contains("wool") || path.contains("carpet")) return "wool_carpet";
            if (path.contains("coral")) return "coral";

            if (block instanceof CraftingTableBlock || block instanceof FurnaceBlock
                    || block instanceof AbstractFurnaceBlock || block instanceof AnvilBlock
                    || block instanceof EnchantmentTableBlock || block instanceof BrewingStandBlock
                    || block instanceof ChestBlock || block instanceof BarrelBlock
                    || block instanceof ShulkerBoxBlock || block instanceof BeaconBlock
                    || block instanceof BedBlock) return "utility";

            return "uncategorized";
        }

        @Override
        public String[] getKnownCategories() {
            return BLOCK_CATEGORIES;
        }
    }
}
