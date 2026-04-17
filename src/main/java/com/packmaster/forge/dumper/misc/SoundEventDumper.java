package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class SoundEventDumper extends AbstractRegistryDumper<SoundEvent> {

    private static final String[] SOUND_CATEGORIES = {
            "entity", "block", "music", "ambient", "weather", "item", "ui", "enchant", "other"
    };

    @Override
    public String getDatasetId() { return "sounds"; }

    @Override
    public String getDescription() {
        return "All registered sound events with inferred categories and subtitle keys (vanilla + modded). " +
               "Categories: entity, block, music, ambient, weather, item, ui, enchant, other.";
    }

    @Override
    protected Map<ResourceLocation, SoundEvent> getEntries() {
        Map<ResourceLocation, SoundEvent> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.SOUND_EVENTS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, SoundEvent soundEvent) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());
        json.addProperty("sound_location", soundEvent.getLocation().toString());

        // Fixed range detection
        float range = soundEvent.getRange(1.0f);
        json.addProperty("is_fixed_range", range > 0.0f);
        if (range > 0.0f) {
            json.addProperty("fixed_range", range);
        }

        // Inferred category from path
        String path = id.getPath();
        json.addProperty("inferred_category", inferCategory(path));

        // Subtitle key convention
        json.addProperty("subtitle_key", "subtitles." + path);

        return json;
    }

    @Override
    protected Categorizer<SoundEvent> getCategorizer() {
        return new Categorizer<>() {
            @Override
            public String categorize(SoundEvent soundEvent) {
                return inferCategory(soundEvent.getLocation().getPath());
            }

            @Override
            public String[] getKnownCategories() { return SOUND_CATEGORIES; }
        };
    }

    private static String inferCategory(String path) {
        if (path.startsWith("entity.") || path.startsWith("mob.")) return "entity";
        if (path.startsWith("block.")) return "block";
        if (path.startsWith("music.") || path.startsWith("music_disc.")) return "music";
        if (path.startsWith("ambient.")) return "ambient";
        if (path.startsWith("weather.")) return "weather";
        if (path.startsWith("item.")) return "item";
        if (path.startsWith("ui.")) return "ui";
        if (path.startsWith("enchant.")) return "enchant";
        return "other";
    }
}
