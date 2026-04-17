package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * Dumps all painting variants with dimensions.
 */
public class PaintingVariantDumper extends AbstractRegistryDumper<PaintingVariant> {

    @Override
    public String getDatasetId() { return "painting_variants"; }

    @Override
    public String getDescription() {
        return "All registered painting variants with width and height.";
    }

    @Override
    protected Map<ResourceLocation, PaintingVariant> getEntries() {
        Map<ResourceLocation, PaintingVariant> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.PAINTING_VARIANTS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, PaintingVariant variant) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());
        json.addProperty("width", variant.getWidth());
        json.addProperty("height", variant.getHeight());
        json.addProperty("blocks_wide", variant.getWidth() / 16);
        json.addProperty("blocks_tall", variant.getHeight() / 16);
        return json;
    }

    @Override
    protected Categorizer<PaintingVariant> getCategorizer() {
        return null;
    }
}
