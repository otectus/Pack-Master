package com.packmaster.forge.dumper.registry;

import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class FluidDumper extends AbstractRegistryDumper<Fluid> {

    @Override
    public String getDatasetId() { return "registries/fluids"; }

    @Override
    public String getDescription() {
        return "All registered fluids (vanilla + modded). No categorization beyond by_mod.";
    }

    @Override
    protected Map<ResourceLocation, Fluid> getEntries() {
        Map<ResourceLocation, Fluid> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.FLUIDS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, Fluid fluid) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        json.addProperty("is_source", fluid.isSource(fluid.defaultFluidState()));
        json.addProperty("fluid_class", fluid.getClass().getName());

        // Forge fluid type info
        try {
            FluidType type = fluid.getFluidType();
            json.addProperty("temperature", type.getTemperature());
            json.addProperty("density", type.getDensity());
            json.addProperty("viscosity", type.getViscosity());
            json.addProperty("lighter_than_air", type.isLighterThanAir());
        } catch (Exception ignored) {}

        // Associated bucket
        try {
            ResourceLocation bucketId = ForgeRegistries.ITEMS.getKey(fluid.getBucket());
            if (bucketId != null) {
                json.addProperty("bucket_item", bucketId.toString());
            }
        } catch (Exception ignored) {}

        // Associated block
        try {
            var blockState = fluid.defaultFluidState().createLegacyBlock();
            ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(blockState.getBlock());
            if (blockId != null) {
                json.addProperty("block", blockId.toString());
            }
        } catch (Exception ignored) {}

        return json;
    }

    @Override
    protected Categorizer<Fluid> getCategorizer() {
        return null; // No categorization for fluids
    }
}
