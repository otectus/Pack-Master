package com.packmaster.forge.dumper.misc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.StableJson;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Dumps all game rules with their current and default values.
 */
public class GameRuleDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "game_rules"; }

    @Override
    public String getDescription() {
        return "All game rules with current server values and types.";
    }

    @Override
    public List<String> getSupportedFilters() {
        return List.of();
    }

    @Override
    public boolean requiresWorldContext() { return true; }

    @Override
    public DumpResult dump(Path outputDir, DumpFilter filter, MinecraftServer server,
                           boolean pretty, boolean dryRun, String runTimestamp) {
        long startTime = System.currentTimeMillis();
        List<DumpResult.DumpError> errors = new ArrayList<>();

        if (server == null) {
            return new DumpResult(getDatasetId(), 0, 0, 0, 0, outputDir, errors);
        }

        JsonArray rulesArray = new JsonArray();
        GameRules rules = server.getGameRules();

        GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
            @Override
            public <T extends GameRules.Value<T>> void visit(GameRules.Key<T> key, GameRules.Type<T> type) {
                try {
                    T value = rules.getRule(key);
                    JsonObject ruleJson = new JsonObject();
                    ruleJson.addProperty("name", key.getId());
                    ruleJson.addProperty("category", key.getCategory().name());
                    ruleJson.addProperty("current_value", value.serialize());
                    ruleJson.addProperty("value_class", value.getClass().getSimpleName());
                    rulesArray.add(ruleJson);
                } catch (Exception e) {
                    PackMaster.LOGGER.debug("Failed to read game rule {}: {}", key.getId(), e.getMessage());
                }
            }
        });

        int totalEntries = rulesArray.size();
        int writtenFiles = 0;

        if (!dryRun && totalEntries > 0) {
            try {
                JsonObject root = new JsonObject();
                root.addProperty("dataset", getDatasetId());
                root.addProperty("total_count", totalEntries);

                JsonObject meta = new JsonObject();
                meta.addProperty("dump_timestamp", runTimestamp);
                root.add("packmaster_meta", meta);

                root.add("rules", rulesArray);

                AtomicFileWriter.write(outputDir.resolve("game_rules.json"),
                        StableJson.toStableJson(root, pretty));
                writtenFiles++;

                // Also write index
                JsonObject index = new JsonObject();
                index.addProperty("dataset", getDatasetId());
                index.addProperty("total_count", totalEntries);
                JsonArray indexEntries = new JsonArray();
                for (var el : rulesArray) {
                    JsonObject ie = new JsonObject();
                    ie.addProperty("name", el.getAsJsonObject().get("name").getAsString());
                    ie.addProperty("value", el.getAsJsonObject().get("current_value").getAsString());
                    indexEntries.add(ie);
                }
                index.add("entries", indexEntries);
                AtomicFileWriter.write(outputDir.resolve("index.json"),
                        StableJson.toStableJson(index, pretty));
            } catch (IOException e) {
                PackMaster.LOGGER.error("Failed to write game rules", e);
                errors.add(new DumpResult.DumpError("game_rules", e.getMessage(), e.getClass().getSimpleName()));
            }
        }

        long duration = System.currentTimeMillis() - startTime;
        return new DumpResult(getDatasetId(), totalEntries, writtenFiles, errors.size(), duration, outputDir, errors);
    }
}
