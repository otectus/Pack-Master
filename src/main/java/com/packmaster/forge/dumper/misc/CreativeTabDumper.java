package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.ItemStackSerializer;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Dumps all creative mode tabs with their display items.
 */
public class CreativeTabDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "creative_tabs"; }

    @Override
    public String getDescription() {
        return "All creative mode tabs with icon and item lists.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of();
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

        List<Map.Entry<ResourceLocation, CreativeModeTab>> tabs = new ArrayList<>();
        for (var entry : BuiltInRegistries.CREATIVE_MODE_TAB.entrySet()) {
            tabs.add(Map.entry(entry.getKey().location(), entry.getValue()));
        }
        tabs.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (var entry : tabs) {
            ResourceLocation id = entry.getKey();
            CreativeModeTab tab = entry.getValue();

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

                try {
                    json.addProperty("display_name", tab.getDisplayName().getString());
                } catch (Exception ignored) {}

                // Icon
                try {
                    ItemStack icon = tab.getIconItem();
                    if (!icon.isEmpty()) {
                        json.add("icon", ItemStackSerializer.serialize(icon));
                    }
                } catch (Exception ignored) {}

                // Display items
                try {
                    Collection<ItemStack> displayItems = tab.getDisplayItems();
                    json.addProperty("item_count", displayItems.size());

                    JsonArray itemIds = new JsonArray();
                    for (ItemStack stack : displayItems) {
                        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
                        if (itemId != null) {
                            itemIds.add(itemId.toString());
                        }
                    }
                    json.add("items", itemIds);
                } catch (Exception e) {
                    json.addProperty("items_note", "Could not enumerate tab contents: " + e.getMessage());
                }

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                json.add("packmaster_meta", meta);

                String content = StableJson.toStableJson(json, pretty);
                Path filePath = outputDir.resolve(PathSanitizer.sanitize(id.getNamespace()))
                        .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                AtomicFileWriter.write(filePath, content);
                writtenFiles++;

                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                ie.addProperty("namespace", id.getNamespace());
                try {
                    ie.addProperty("display_name", tab.getDisplayName().getString());
                    ie.addProperty("item_count", tab.getDisplayItems().size());
                } catch (Exception ignored) {}
                indexEntries.add(ie);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump creative tab: {}", id, e);
                errors.add(new DumpResult.DumpError(id.toString(), e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        if (!dryRun) {
            try {
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                index.add("entries", indexEntries);
                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write creative tabs index", e);
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }
}
