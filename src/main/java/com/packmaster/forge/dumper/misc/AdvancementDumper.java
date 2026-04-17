package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.ItemStackSerializer;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.ReflectionHelper;
import com.packmaster.common.util.StableJson;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

public class AdvancementDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "advancements"; }

    @Override
    public String getDescription() {
        return "All registered advancements with full criteria, rewards, and display info (vanilla + datapacks + modded).";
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

        ServerAdvancementManager advManager = server.getAdvancements();
        JsonArray indexEntries = new JsonArray();

        // In 1.20.1, advancements are Advancement objects directly
        List<Advancement> advancements = new ArrayList<>();
        advManager.getAllAdvancements().forEach(advancements::add);
        advancements.sort(Comparator.comparing(a -> a.getId().toString()));

        for (Advancement advancement : advancements) {
            ResourceLocation id = advancement.getId();

            if (!filter.matchesResourceLocation(id)) continue;

            totalEntries++;

            if (dryRun) {
                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                indexEntries.add(ie);
                continue;
            }

            try {
                JsonObject json = serializeAdvancement(advancement, server, runTimestamp);

                String content = StableJson.toStableJson(json, pretty);

                Path filePath = outputDir.resolve(PathSanitizer.sanitize(id.getNamespace()))
                        .resolve(PathSanitizer.sanitize(id.getPath()) + ".json");
                AtomicFileWriter.write(filePath, content);
                writtenFiles++;

                // Index entry
                JsonObject ie = new JsonObject();
                ie.addProperty("id", id.toString());
                ie.addProperty("namespace", id.getNamespace());
                DisplayInfo display = advancement.getDisplay();
                if (display != null) {
                    try {
                        ie.addProperty("title", display.getTitle().getString());
                        ie.addProperty("frame", display.getFrame().getName());
                    } catch (Exception ignored) {}
                }
                ie.addProperty("criteria_count", advancement.getCriteria().size());
                indexEntries.add(ie);

            } catch (Exception e) {
                PackMaster.LOGGER.error("Failed to dump advancement: {}", id, e);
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
                        .forEach(entry -> nsSummary.addProperty(entry.getKey(), entry.getValue()));
                index.add("namespace_summary", nsSummary);

                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write advancement index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write advancement errors", e);
                }
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }

    private JsonObject serializeAdvancement(Advancement advancement, MinecraftServer server,
                                            String runTimestamp) {
        ResourceLocation id = advancement.getId();
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        // Display info
        DisplayInfo display = advancement.getDisplay();
        if (display != null) {
            JsonObject displayJson = new JsonObject();
            try {
                displayJson.addProperty("title", display.getTitle().getString());
                displayJson.addProperty("description", display.getDescription().getString());
            } catch (Exception ignored) {}
            displayJson.addProperty("frame", display.getFrame().getName());
            displayJson.addProperty("show_toast", display.shouldShowToast());
            displayJson.addProperty("announce_to_chat", display.shouldAnnounceChat());
            displayJson.addProperty("hidden", display.isHidden());

            // Display icon
            try {
                ItemStack icon = display.getIcon();
                if (!icon.isEmpty()) {
                    displayJson.add("icon", ItemStackSerializer.serialize(icon));
                }
            } catch (Exception ignored) {}

            // Background texture (only on root advancements)
            try {
                ResourceLocation background = display.getBackground();
                if (background != null) {
                    displayJson.addProperty("background", background.toString());
                }
            } catch (Exception ignored) {}

            json.add("display", displayJson);
        }

        // Parent
        Advancement parent = advancement.getParent();
        if (parent != null) {
            json.addProperty("parent", parent.getId().toString());
        }

        // Criteria with full trigger details
        Map<String, Criterion> criteria = advancement.getCriteria();
        json.addProperty("criteria_count", criteria.size());
        JsonObject criteriaJson = new JsonObject();
        for (var entry : criteria.entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).toList()) {
            JsonObject critObj = new JsonObject();
            try {
                var trigger = entry.getValue().getTrigger();
                if (trigger != null) {
                    critObj.addProperty("trigger", trigger.getCriterion().toString());

                    // Serialize trigger conditions
                    try {
                        SerializationContext ctx = new SerializationContext();
                        JsonObject triggerJson = trigger.serializeToJson(ctx);
                        if (triggerJson != null && triggerJson.size() > 0) {
                            critObj.add("conditions", triggerJson);
                        }
                    } catch (Exception e) {
                        critObj.addProperty("conditions_error", e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                critObj.addProperty("error", e.getMessage());
            }
            criteriaJson.add(entry.getKey(), critObj);
        }
        json.add("criteria", criteriaJson);

        // Requirements (full OR-groups of AND-criteria)
        String[][] requirements = advancement.getRequirements();
        json.addProperty("requirement_group_count", requirements.length);
        JsonArray reqArray = new JsonArray();
        for (String[] group : requirements) {
            JsonArray groupArr = new JsonArray();
            for (String s : group) groupArr.add(s);
            reqArray.add(groupArr);
        }
        json.add("requirements", reqArray);

        // Rewards
        AdvancementRewards rewards = advancement.getRewards();
        if (rewards != null && rewards != AdvancementRewards.EMPTY) {
            JsonObject rewardsJson = new JsonObject();

            // Experience (primitive int field)
            int xp = ReflectionHelper.getIntField(rewards, "experience", 0);
            if (xp > 0) {
                rewardsJson.addProperty("experience", xp);
            }

            // Loot tables
            ResourceLocation[] loot = ReflectionHelper.getField(rewards, "loot", ResourceLocation[].class);
            if (loot != null && loot.length > 0) {
                JsonArray lootArr = new JsonArray();
                for (ResourceLocation rl : loot) lootArr.add(rl.toString());
                rewardsJson.add("loot", lootArr);
            }

            // Recipe unlocks
            ResourceLocation[] recipes = ReflectionHelper.getField(rewards, "recipes", ResourceLocation[].class);
            if (recipes != null && recipes.length > 0) {
                JsonArray recipesArr = new JsonArray();
                for (ResourceLocation rl : recipes) recipesArr.add(rl.toString());
                rewardsJson.add("recipes", recipesArr);
            }

            // Function to run
            ResourceLocation function = ReflectionHelper.getField(rewards, "function", ResourceLocation.class);
            if (function != null) {
                rewardsJson.addProperty("function", function.toString());
            }

            if (rewardsJson.size() > 0) {
                json.add("rewards", rewardsJson);
            }
        }

        // Children count
        Iterable<Advancement> children = advancement.getChildren();
        int childCount = 0;
        JsonArray childIds = new JsonArray();
        for (Advancement child : children) {
            childCount++;
            childIds.add(child.getId().toString());
        }
        if (childCount > 0) {
            json.addProperty("children_count", childCount);
            json.add("children", childIds);
        }

        JsonObject meta = new JsonObject();
        meta.addProperty("dump_timestamp", runTimestamp);
        json.add("packmaster_meta", meta);

        return json;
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
