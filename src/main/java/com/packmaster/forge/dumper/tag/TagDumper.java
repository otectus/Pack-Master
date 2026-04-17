package com.packmaster.forge.dumper.tag;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.tags.ITag;
import net.minecraftforge.registries.tags.ITagManager;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;

/**
 * Generic tag dumper that works with any Forge registry that has tag support.
 */
public class TagDumper<T> implements DatasetDumper {

    private final String datasetId;
    private final String description;
    private final IForgeRegistry<T> registry;
    private final Function<T, ResourceLocation> idGetter;

    public TagDumper(String datasetId, String description,
                     IForgeRegistry<T> registry, Function<T, ResourceLocation> idGetter) {
        this.datasetId = datasetId;
        this.description = description;
        this.registry = registry;
        this.idGetter = idGetter;
    }

    @Override
    public String getDatasetId() { return datasetId; }

    @Override
    public String getDescription() { return description; }

    @Override
    public List<String> getSupportedFilters() {
        return List.of("namespace", "path_contains");
    }

    @Override
    public boolean requiresWorldContext() { return false; }

    @Override
    public boolean isMainThreadOnly() { return true; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();
        int totalEntries = 0;
        int writtenFiles = 0;

        JsonArray indexEntries = new JsonArray();

        ITagManager<T> tagManager = registry.tags();
        if (tagManager == null) {
            PackMaster.LOGGER.warn("No tag manager available for {}", datasetId);
            return new DumpResult(datasetId, 0, 0, 0,
                    System.currentTimeMillis() - startTime, outputDir, errors);
        }

        // Collect and sort tags
        List<TagEntry> tagEntries = new ArrayList<>();
        tagManager.getTagNames().forEach(tagKey -> {
            ResourceLocation tagId = tagKey.location();
            if (!filter.matchesResourceLocation(tagId)) return;

            ITag<T> tag = tagManager.getTag(tagKey);
            if (tag == null) return;
            List<ResourceLocation> members = new ArrayList<>();
            tag.forEach(entry -> {
                ResourceLocation entryId = registry.getKey(entry);
                if (entryId != null) {
                    members.add(entryId);
                }
            });
            Collections.sort(members, Comparator.comparing(ResourceLocation::toString));
            tagEntries.add(new TagEntry(tagId, members));
        });

        tagEntries.sort(Comparator.comparing(e -> e.tagId.toString()));

        for (TagEntry entry : tagEntries) {
            totalEntries++;

            if (dryRun) {
                JsonObject indexEntry = new JsonObject();
                indexEntry.addProperty("tag_id", entry.tagId.toString());
                indexEntry.addProperty("member_count", entry.members.size());
                indexEntries.add(indexEntry);
                continue;
            }

            try {
                JsonObject json = new JsonObject();
                json.addProperty("tag_id", entry.tagId.toString());
                json.addProperty("namespace", entry.tagId.getNamespace());
                json.addProperty("path", entry.tagId.getPath());
                json.addProperty("member_count", entry.members.size());

                JsonArray membersArr = new JsonArray();
                entry.members.forEach(m -> membersArr.add(m.toString()));
                json.add("members", membersArr);

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                meta.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
                json.add("packmaster_meta", meta);

                String content = StableJson.toStableJson(json, pretty);

                Path filePath = outputDir.resolve(PathSanitizer.sanitize(entry.tagId.getNamespace()))
                        .resolve(PathSanitizer.sanitize(entry.tagId.getPath()) + ".json");
                AtomicFileWriter.write(filePath, content);
                writtenFiles++;

                JsonObject indexEntry = new JsonObject();
                indexEntry.addProperty("tag_id", entry.tagId.toString());
                indexEntry.addProperty("member_count", entry.members.size());
                indexEntry.addProperty("file_path", outputDir.relativize(filePath).toString().replace('\\', '/'));
                indexEntries.add(indexEntry);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump tag: {}", entry.tagId, e);
                errors.add(new DumpResult.DumpError(entry.tagId.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        // Write index
        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", datasetId);
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);

                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write tag index for {}", datasetId, e);
            }

            if (!errors.isEmpty()) {
                try {
                    JsonObject errRoot = new JsonObject();
                    errRoot.addProperty("total_errors", errors.size());
                    JsonArray errArr = new JsonArray();
                    errors.forEach(err -> {
                        JsonObject eo = new JsonObject();
                        eo.addProperty("id", err.getEntryId());
                        eo.addProperty("error", err.getMessage());
                        errArr.add(eo);
                    });
                    errRoot.add("errors", errArr);
                    AtomicFileWriter.write(outputDir.resolve("errors.json"),
                            StableJson.toStableJson(errRoot, pretty));
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write error file", e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(datasetId, totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }

    private static class TagEntry {
        final ResourceLocation tagId;
        final List<ResourceLocation> members;

        TagEntry(ResourceLocation tagId, List<ResourceLocation> members) {
            this.tagId = tagId;
            this.members = members;
        }
    }
}
