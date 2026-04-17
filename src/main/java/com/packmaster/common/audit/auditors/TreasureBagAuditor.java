package com.packmaster.common.audit.auditors;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.packmaster.common.audit.AuditContext;
import com.packmaster.common.audit.AuditFinding;
import com.packmaster.common.audit.AuditFinding.Severity;
import com.packmaster.common.audit.Auditor;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class TreasureBagAuditor implements Auditor {

    private static final String ID = "treasure_bags";
    private static final String DISPLAY = "Treasure Bags";
    private static final String BAGS_DIR = "kubejs/data/runic_loot/treasurebags_types";
    private static final String LOOT_DIR = "kubejs/data/runic_loot/loot_tables/bags";
    private static final Gson GSON = new Gson();

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }

    @Override
    public boolean isApplicable(AuditContext context) {
        return Files.isDirectory(context.getGameDir().resolve(BAGS_DIR));
    }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        List<AuditFinding> findings = new ArrayList<>();
        Path bagsDir = context.getGameDir().resolve(BAGS_DIR);
        Path lootDir = context.getGameDir().resolve(LOOT_DIR);

        if (!Files.isDirectory(bagsDir)) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "Treasure bags directory not found, skipping", BAGS_DIR));
            return findings;
        }

        int bagCount = 0, missingTables = 0, invalidItems = 0;

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(bagsDir, "*.json")) {
            for (Path file : stream) {
                bagCount++;
                String fileName = file.getFileName().toString();
                try {
                    BagType bag = GSON.fromJson(Files.readString(file), BagType.class);
                    if (bag.lootTable == null || bag.lootTable.isBlank()) {
                        findings.add(new AuditFinding(Severity.ERROR, ID,
                            "Bag '" + fileName + "' has no lootTable reference", BAGS_DIR));
                        continue;
                    }
                    Path resolved = resolveLootTable(bag.lootTable, context.getGameDir());
                    if (resolved == null || !Files.exists(resolved)) {
                        findings.add(new AuditFinding(Severity.ERROR, ID,
                            "Bag '" + fileName + "' references missing loot table: " + bag.lootTable,
                            BAGS_DIR + "/" + fileName));
                        missingTables++;
                    }
                } catch (JsonSyntaxException | IOException e) {
                    findings.add(new AuditFinding(Severity.ERROR, ID,
                        "Failed to process bag " + fileName + ": " + e.getMessage(), BAGS_DIR));
                }
            }
        } catch (IOException e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Failed to scan bags directory: " + e.getMessage(), BAGS_DIR));
        }

        if (Files.isDirectory(lootDir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(lootDir, "*.json")) {
                for (Path file : stream) {
                    String fileName = file.getFileName().toString();
                    try {
                        LootTable table = GSON.fromJson(Files.readString(file), LootTable.class);
                        if (table.pools == null) continue;
                        for (Pool pool : table.pools) {
                            if (pool.entries == null) continue;
                            for (Entry entry : pool.entries) {
                                if (!"minecraft:item".equals(entry.type) || entry.name == null) continue;
                                if (!context.isValidItem(entry.name)) {
                                    findings.add(new AuditFinding(Severity.ERROR, ID,
                                        "Loot table '" + fileName + "' references unregistered item '" + entry.name + "'",
                                        LOOT_DIR + "/" + fileName));
                                    invalidItems++;
                                }
                            }
                        }
                    } catch (JsonSyntaxException | IOException e) {
                        findings.add(new AuditFinding(Severity.ERROR, ID,
                            "Failed to process loot table " + fileName + ": " + e.getMessage(), LOOT_DIR));
                    }
                }
            } catch (IOException e) {
                findings.add(new AuditFinding(Severity.ERROR, ID,
                    "Failed to scan loot tables: " + e.getMessage(), LOOT_DIR));
            }
        }

        findings.add(new AuditFinding(Severity.INFO, ID,
            "Audited " + bagCount + " bags, " + missingTables + " missing tables, "
                + invalidItems + " invalid items", BAGS_DIR));
        return findings;
    }

    private Path resolveLootTable(String resourceLocation, Path gameDir) {
        int colon = resourceLocation.indexOf(':');
        if (colon == -1) return null;
        String namespace = resourceLocation.substring(0, colon);
        String path = resourceLocation.substring(colon + 1);
        return gameDir.resolve("kubejs/data/" + namespace + "/loot_tables/" + path + ".json");
    }

    private static class BagType { String lootTable; }
    private static class LootTable { List<Pool> pools; }
    private static class Pool { List<Entry> entries; }
    private static class Entry { String type; String name; }
}
