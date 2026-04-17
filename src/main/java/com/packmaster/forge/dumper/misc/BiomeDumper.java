package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

public class BiomeDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "biomes"; }

    @Override
    public String getDescription() {
        return "All registered biomes with climate, visual effects, mob spawns, and feature data. " +
               "Requires world context for datapack biomes.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains");
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
    public boolean isMainThreadOnly() { return true; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        if (server == null) {
            return new DumpResult(getDatasetId(), 0, 0, 0,
                    System.currentTimeMillis() - startTime, outputDir, errors);
        }

        Registry<Biome> biomeRegistry = server.registryAccess().registryOrThrow(Registries.BIOME);
        JsonArray indexEntries = new JsonArray();

        List<Map.Entry<ResourceLocation, Biome>> sorted = new ArrayList<>();
        biomeRegistry.entrySet().forEach(entry ->
                sorted.add(Map.entry(entry.getKey().location(), entry.getValue())));
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (var entry : sorted) {
            ResourceLocation id = entry.getKey();
            Biome biome = entry.getValue();

            if (!filter.matchesResourceLocation(id)) continue;

            totalEntries++;

            if (dryRun) {
                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                indexEntries.add(ie);
                continue;
            }

            try {
                JsonObject json = new JsonObject();
                json.addProperty("id", id.toString());
                json.addProperty("namespace", id.getNamespace());
                json.addProperty("path", id.getPath());

                // Climate
                JsonObject climate = new JsonObject();
                climate.addProperty("temperature", biome.getBaseTemperature());
                json.add("climate", climate);

                // Special Effects (colors, sounds, particles)
                try {
                    BiomeSpecialEffects effects = biome.getSpecialEffects();
                    JsonObject effectsJson = new JsonObject();
                    effectsJson.addProperty("fog_color", String.format("#%06X", effects.getFogColor()));
                    effectsJson.addProperty("water_color", String.format("#%06X", effects.getWaterColor()));
                    effectsJson.addProperty("water_fog_color", String.format("#%06X", effects.getWaterFogColor()));
                    effectsJson.addProperty("sky_color", String.format("#%06X", effects.getSkyColor()));

                    effects.getFoliageColorOverride().ifPresent(c ->
                            effectsJson.addProperty("foliage_color_override", String.format("#%06X", c)));
                    effects.getGrassColorOverride().ifPresent(c ->
                            effectsJson.addProperty("grass_color_override", String.format("#%06X", c)));

                    effectsJson.addProperty("grass_color_modifier", effects.getGrassColorModifier().name());

                    effects.getAmbientParticleSettings().ifPresent(ps ->
                            effectsJson.addProperty("ambient_particle", ps.getOptions().getType().toString()));

                    effects.getAmbientMoodSettings().ifPresent(ms -> {
                        JsonObject mood = new JsonObject();
                        mood.addProperty("sound", ms.getSoundEvent().value().getLocation().toString());
                        mood.addProperty("tick_delay", ms.getTickDelay());
                        mood.addProperty("block_search_extent", ms.getBlockSearchExtent());
                        mood.addProperty("sound_position_offset", ms.getSoundPositionOffset());
                        effectsJson.add("ambient_mood", mood);
                    });

                    effects.getAmbientLoopSoundEvent().ifPresent(sound ->
                            effectsJson.addProperty("ambient_loop_sound", sound.value().getLocation().toString()));

                    effects.getAmbientAdditionsSettings().ifPresent(as -> {
                        JsonObject additions = new JsonObject();
                        additions.addProperty("sound", as.getSoundEvent().value().getLocation().toString());
                        additions.addProperty("tick_chance", as.getTickChance());
                        effectsJson.add("ambient_additions", additions);
                    });

                    effects.getBackgroundMusic().ifPresent(m ->
                            effectsJson.addProperty("background_music", m.getEvent().value().getLocation().toString()));

                    json.add("effects", effectsJson);
                } catch (Exception e) {
                    json.addProperty("effects_error", e.getMessage());
                }

                // Mob Spawn Settings
                try {
                    MobSpawnSettings spawnSettings = biome.getMobSettings();
                    JsonObject spawnJson = new JsonObject();
                    spawnJson.addProperty("creature_spawn_probability", spawnSettings.getCreatureProbability());

                    for (MobCategory cat : MobCategory.values()) {
                        var spawnerList = spawnSettings.getMobs(cat);
                        if (spawnerList != null && !spawnerList.isEmpty()) {
                            JsonArray catSpawns = new JsonArray();
                            for (var spawner : spawnerList.unwrap()) {
                                JsonObject s = new JsonObject();
                                ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(spawner.type);
                                s.addProperty("entity", entityId != null ? entityId.toString() : "unknown");
                                s.addProperty("weight", spawner.getWeight().asInt());
                                s.addProperty("min_count", spawner.minCount);
                                s.addProperty("max_count", spawner.maxCount);
                                catSpawns.add(s);
                            }
                            spawnJson.add(cat.getName(), catSpawns);
                        }
                    }

                    json.add("mob_spawns", spawnJson);
                } catch (Exception e) {
                    json.addProperty("mob_spawns_error", e.getMessage());
                }

                // Raw codec data (best-effort, kept as bonus)
                try {
                    var holder = biomeRegistry.getHolder(biomeRegistry.getResourceKey(biome)
                            .orElseThrow(() -> new IllegalStateException("No resource key for biome: " + id))).orElse(null);
                    if (holder != null) {
                        JsonElement rawData = Biome.CODEC.encodeStart(
                                JsonOps.INSTANCE, holder).result().orElse(null);
                        if (rawData != null) {
                            json.add("raw_data", rawData);
                        }
                    }
                } catch (Exception e) {
                    json.addProperty("raw_data_note", "Codec serialization unavailable for this entry");
                }

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                json.add("packmaster_meta", meta);

                String content = StableJson.toStableJson(json, pretty);

                Path filePath = outputDir.resolve("by_mod")
                        .resolve(PathSanitizer.sanitize(id.getNamespace()))
                        .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                AtomicFileWriter.write(filePath, content);
                writtenFiles++;

                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                ie.addProperty("namespace", id.getNamespace());
                ie.addProperty("temperature", biome.getBaseTemperature());
                ie.addProperty("file_path", outputDir.relativize(filePath).toString().replace('\\', '/'));
                indexEntries.add(ie);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump biome: {}", id, e);
                errors.add(new DumpResult.DumpError(id.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);

                // Namespace summary
                Map<String, Integer> nsCounts = new LinkedHashMap<>();
                for (var e : indexEntries) {
                    String ns = e.getAsJsonObject().has("namespace")
                            ? e.getAsJsonObject().get("namespace").getAsString() : "unknown";
                    nsCounts.merge(ns, 1, Integer::sum);
                }
                JsonObject nsSummary = new JsonObject();
                nsCounts.entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .forEach(e -> nsSummary.addProperty(e.getKey(), e.getValue()));
                index.add("namespace_summary", nsSummary);

                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write biome index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write biome errors", e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }

    private void writeErrors(Path outputDir, List<DumpResult.DumpError> errors, boolean pretty) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("total_errors", errors.size());
        JsonArray arr = new JsonArray();
        errors.forEach(err -> {
            JsonObject o = new JsonObject();
            o.addProperty("id", err.getEntryId());
            o.addProperty("error", err.getMessage());
            o.addProperty("exception_type", err.getExceptionType());
            arr.add(o);
        });
        root.add("errors", arr);
        AtomicFileWriter.write(outputDir.resolve("errors.json"), StableJson.toStableJson(root, pretty));
    }
}
