package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class MobEffectDumper extends AbstractRegistryDumper<MobEffect> {

    private static final String[] CATEGORIES = {"beneficial", "harmful", "neutral"};

    @Override
    public String getDatasetId() { return "mob_effects"; }

    @Override
    public String getDescription() {
        return "All registered mob/status effects with attribute modifiers. Categories: beneficial, harmful, neutral.";
    }

    @Override
    protected Map<ResourceLocation, MobEffect> getEntries() {
        Map<ResourceLocation, MobEffect> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.MOB_EFFECTS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, MobEffect effect) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        try {
            json.addProperty("display_name", effect.getDisplayName().getString());
        } catch (Exception e) {
            json.addProperty("display_name", id.getPath());
        }

        json.addProperty("category", effect.getCategory().name());
        json.addProperty("color", String.format("#%06X", effect.getColor()));
        json.addProperty("is_instanteneous", effect.isInstantenous());
        json.addProperty("description_id", effect.getDescriptionId());

        // Attribute modifiers
        try {
            Map<Attribute, AttributeModifier> modifiers = effect.getAttributeModifiers();
            if (modifiers != null && !modifiers.isEmpty()) {
                JsonArray modsArr = new JsonArray();
                for (var entry : modifiers.entrySet()) {
                    JsonObject modJson = new JsonObject();
                    ResourceLocation attrId = ForgeRegistries.ATTRIBUTES.getKey(entry.getKey());
                    modJson.addProperty("attribute", attrId != null ? attrId.toString() : entry.getKey().getDescriptionId());
                    modJson.addProperty("amount", entry.getValue().getAmount());
                    modJson.addProperty("operation", entry.getValue().getOperation().name());
                    modJson.addProperty("modifier_name", entry.getValue().getName());
                    modJson.addProperty("modifier_id", entry.getValue().getId().toString());
                    modsArr.add(modJson);
                }
                json.add("attribute_modifiers", modsArr);
            }
        } catch (Exception ignored) {}

        json.addProperty("effect_class", effect.getClass().getName());

        return json;
    }

    @Override
    protected Categorizer<MobEffect> getCategorizer() {
        return new Categorizer<>() {
            @Override
            public String categorize(MobEffect effect) {
                return switch (effect.getCategory()) {
                    case BENEFICIAL -> "beneficial";
                    case HARMFUL -> "harmful";
                    case NEUTRAL -> "neutral";
                };
            }

            @Override
            public String[] getKnownCategories() { return CATEGORIES; }
        };
    }
}
