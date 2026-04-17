package com.packmaster.forge.dumper.trade;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.dump.*;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.ItemStackSerializer;
import com.packmaster.common.util.PathSanitizer;
import com.packmaster.common.util.StableJson;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

public class VillagerTradeDumper implements DatasetDumper {

    @Override
    public String getDatasetId() { return "villager_trades"; }

    @Override
    public String getDescription() {
        return "Villager trades organized by profession and level. " +
               "Includes inputs, outputs, max uses, XP, and price multiplier.";
    }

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

        // Get all trades by profession
        Map<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> allTrades =
                VillagerTrades.TRADES;

        List<Map.Entry<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>>> sorted =
                new ArrayList<>(allTrades.entrySet());
        sorted.sort(Comparator.comparing(e -> {
            ResourceLocation id = ForgeRegistries.VILLAGER_PROFESSIONS.getKey(e.getKey());
            return id != null ? id.toString() : "";
        }));

        for (var entry : sorted) {
            VillagerProfession profession = entry.getKey();
            Int2ObjectMap<VillagerTrades.ItemListing[]> levelTrades = entry.getValue();

            ResourceLocation profId = ForgeRegistries.VILLAGER_PROFESSIONS.getKey(profession);
            if (profId == null) continue;
            if (!filter.matchesResourceLocation(profId)) continue;

            List<Integer> levels = new ArrayList<>(levelTrades.keySet());
            Collections.sort(levels);
            for (int level : levels) {
                VillagerTrades.ItemListing[] listings = levelTrades.get(level);
                if (listings == null || listings.length == 0) continue;

                totalEntries++;

                if (dryRun) {
                    JsonObject ie = new JsonObject();
                    ie.addProperty("profession", profId.toString());
                    ie.addProperty("level", level);
                    ie.addProperty("trade_count", listings.length);
                    indexEntries.add(ie);
                    continue;
                }

                try {
                    JsonObject json = new JsonObject();
                    json.addProperty("profession", profId.toString());
                    json.addProperty("level", level);

                    JsonArray tradesArr = new JsonArray();
                    for (int i = 0; i < listings.length; i++) {
                        VillagerTrades.ItemListing listing = listings[i];
                        JsonObject trade = new JsonObject();
                        trade.addProperty("index", i);
                        trade.addProperty("listing_class", listing.getClass().getName());

                        // Try to create a MerchantOffer for inspection
                        try {
                            // Use null entity since we can't create one easily
                            MerchantOffer offer = listing.getOffer(null, net.minecraft.util.RandomSource.create(42));
                            if (offer != null) {
                                trade.add("cost_a", ItemStackSerializer.serialize(offer.getBaseCostA()));
                                trade.add("cost_b", ItemStackSerializer.serialize(offer.getCostB()));
                                trade.add("result", ItemStackSerializer.serialize(offer.getResult()));
                                trade.addProperty("max_uses", offer.getMaxUses());
                                trade.addProperty("xp", offer.getXp());
                                trade.addProperty("price_multiplier", offer.getPriceMultiplier());
                            } else {
                                trade.addProperty("note", "Could not resolve offer (requires entity context)");
                            }
                        } catch (Exception e) {
                            trade.addProperty("resolve_error", "Requires entity context: " + e.getClass().getSimpleName());
                        }

                        tradesArr.add(trade);
                    }
                    json.add("trades", tradesArr);

                    JsonObject meta = new JsonObject();
                    meta.addProperty("dump_timestamp", runTimestamp);
                    json.add("packmaster_meta", meta);

                    String content = StableJson.toStableJson(json, pretty);

                    // by_profession/<profession>/level_<n>.json
                    Path profDir = outputDir.resolve("by_profession")
                            .resolve(PathSanitizer.toSafeString(profId));
                    Path filePath = profDir.resolve("level_" + level + ".json");
                    AtomicFileWriter.write(filePath, content);
                    writtenFiles++;

                    JsonObject ie = new JsonObject();
                    ie.addProperty("profession", profId.toString());
                    ie.addProperty("level", level);
                    ie.addProperty("trade_count", listings.length);
                    ie.addProperty("file_path", outputDir.relativize(filePath).toString().replace('\\', '/'));
                    indexEntries.add(ie);

                } catch (Exception e) {
                    PackMaster.LOGGER.error("Failed to dump trades for {} level {}", profId, level, e);
                    errors.add(new DumpResult.DumpError(
                            profId + "/level_" + level, e.getMessage(), e.getClass().getSimpleName()));
                }
            }
        }

        // Wandering trader
        try {
            Int2ObjectMap<VillagerTrades.ItemListing[]> wanderingTrades = VillagerTrades.WANDERING_TRADER_TRADES;
            if (wanderingTrades != null && !wanderingTrades.isEmpty()) {
                List<Integer> wanderingLevels = new ArrayList<>(wanderingTrades.keySet());
                Collections.sort(wanderingLevels);

                for (int level : wanderingLevels) {
                    VillagerTrades.ItemListing[] listings = wanderingTrades.get(level);
                    if (listings == null || listings.length == 0) continue;

                    totalEntries++;

                    String levelLabel = level == 1 ? "generic" : level == 2 ? "rare" : "level_" + level;

                    if (dryRun) {
                        JsonObject ie = new JsonObject();
                        ie.addProperty("profession", "minecraft:wandering_trader");
                        ie.addProperty("level", level);
                        ie.addProperty("level_label", levelLabel);
                        ie.addProperty("trade_count", listings.length);
                        indexEntries.add(ie);
                        continue;
                    }

                    try {
                        JsonObject json = new JsonObject();
                        json.addProperty("profession", "minecraft:wandering_trader");
                        json.addProperty("level", level);
                        json.addProperty("level_label", levelLabel);
                        json.addProperty("note", "Wandering trader trades (not a normal profession)");

                        JsonArray tradesArr = new JsonArray();
                        for (int i = 0; i < listings.length; i++) {
                            VillagerTrades.ItemListing listing = listings[i];
                            JsonObject trade = new JsonObject();
                            trade.addProperty("index", i);
                            trade.addProperty("listing_class", listing.getClass().getName());

                            try {
                                MerchantOffer offer = listing.getOffer(null, net.minecraft.util.RandomSource.create(42));
                                if (offer != null) {
                                    trade.add("cost_a", ItemStackSerializer.serialize(offer.getBaseCostA()));
                                    trade.add("cost_b", ItemStackSerializer.serialize(offer.getCostB()));
                                    trade.add("result", ItemStackSerializer.serialize(offer.getResult()));
                                    trade.addProperty("max_uses", offer.getMaxUses());
                                    trade.addProperty("xp", offer.getXp());
                                    trade.addProperty("price_multiplier", offer.getPriceMultiplier());
                                } else {
                                    trade.addProperty("note", "Could not resolve offer (requires entity context)");
                                }
                            } catch (Exception e) {
                                trade.addProperty("resolve_error", "Requires entity context: " + e.getClass().getSimpleName());
                            }

                            tradesArr.add(trade);
                        }
                        json.add("trades", tradesArr);

                        JsonObject meta = new JsonObject();
                        meta.addProperty("dump_timestamp", runTimestamp);
                        json.add("packmaster_meta", meta);

                        Path filePath = outputDir.resolve("by_profession")
                                .resolve("minecraft__wandering_trader")
                                .resolve(levelLabel + ".json");
                        AtomicFileWriter.write(filePath, StableJson.toStableJson(json, pretty));
                        writtenFiles++;

                        JsonObject ie = new JsonObject();
                        ie.addProperty("profession", "minecraft:wandering_trader");
                        ie.addProperty("level", level);
                        ie.addProperty("level_label", levelLabel);
                        ie.addProperty("trade_count", listings.length);
                        ie.addProperty("file_path", outputDir.relativize(filePath).toString().replace('\\', '/'));
                        indexEntries.add(ie);

                    } catch (Exception e) {
                        PackMaster.LOGGER.error("Failed to dump wandering trader trades level {}", level, e);
                        errors.add(new DumpResult.DumpError(
                                "minecraft:wandering_trader/level_" + level, e.getMessage(), e.getClass().getSimpleName()));
                    }
                }
            }
        } catch (Exception e) {
            PackMaster.LOGGER.warn("Failed to dump wandering trader trades", e);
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
                PackMaster.LOGGER.error("Failed to write villager trade index", e);
            }

            if (!errors.isEmpty()) {
                try {
                    writeErrors(outputDir, errors, pretty);
                } catch (IOException e) {
                    PackMaster.LOGGER.error("Failed to write villager trade errors", e);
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
