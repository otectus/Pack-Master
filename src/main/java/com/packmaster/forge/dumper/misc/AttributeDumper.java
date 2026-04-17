package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class AttributeDumper extends AbstractRegistryDumper<Attribute> {

    @Override
    public String getDatasetId() { return "attributes"; }

    @Override
    public String getDescription() {
        return "All registered entity attributes (e.g., max_health, attack_damage).";
    }

    @Override
    protected Map<ResourceLocation, Attribute> getEntries() {
        Map<ResourceLocation, Attribute> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.ATTRIBUTES.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, Attribute attribute) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());
        json.addProperty("default_value", attribute.getDefaultValue());
        json.addProperty("is_synced", attribute.isClientSyncable());
        json.addProperty("attribute_class", attribute.getClass().getName());

        if (attribute instanceof RangedAttribute ranged) {
            json.addProperty("min_value", ranged.getMinValue());
            json.addProperty("max_value", ranged.getMaxValue());
        }

        try {
            String descId = attribute.getDescriptionId();
            json.addProperty("description_id", descId);

            // Human-readable name derived from description ID
            String readable = descId
                    .replace("attribute.name.", "")
                    .replace("attribute.", "")
                    .replace("forge.", "forge:");
            json.addProperty("readable_name", readable);
            json.addProperty("translation_key", descId);
        } catch (Exception ignored) {}

        return json;
    }

    @Override
    protected Categorizer<Attribute> getCategorizer() {
        return null; // No categorization for attributes
    }
}
