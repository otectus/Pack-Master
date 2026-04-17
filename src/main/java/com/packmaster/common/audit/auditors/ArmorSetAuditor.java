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

public class ArmorSetAuditor implements Auditor {

    private static final String ID = "armor_sets";
    private static final String DISPLAY = "Armor Sets";
    private static final String CONFIG_DIR = "config/armorsets";
    private static final Gson GSON = new Gson();

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }

    @Override
    public boolean isApplicable(AuditContext context) {
        return Files.isDirectory(context.getGameDir().resolve(CONFIG_DIR));
    }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        List<AuditFinding> findings = new ArrayList<>();
        Path dir = context.getGameDir().resolve(CONFIG_DIR);

        if (!Files.isDirectory(dir)) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "Armor sets directory not found, skipping", CONFIG_DIR));
            return findings;
        }

        int fileCount = 0, invalidItems = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.json")) {
            for (Path file : stream) {
                fileCount++;
                String fileName = file.getFileName().toString();
                try {
                    ArmorSetFile set = GSON.fromJson(Files.readString(file), ArmorSetFile.class);
                    invalidItems += checkSlot(set.head, "head", fileName, context, findings);
                    invalidItems += checkSlot(set.chest, "chest", fileName, context, findings);
                    invalidItems += checkSlot(set.legs, "legs", fileName, context, findings);
                    invalidItems += checkSlot(set.boots, "boots", fileName, context, findings);
                } catch (JsonSyntaxException | IOException e) {
                    findings.add(new AuditFinding(Severity.ERROR, ID,
                        "Failed to process " + fileName + ": " + e.getMessage(), CONFIG_DIR));
                }
            }
        } catch (IOException e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Failed to scan directory: " + e.getMessage(), CONFIG_DIR));
        }

        findings.add(new AuditFinding(Severity.INFO, ID,
            "Audited " + fileCount + " armor set files, " + invalidItems + " invalid items", CONFIG_DIR));
        return findings;
    }

    private int checkSlot(ArmorSlot slot, String slotName, String fileName,
                          AuditContext context, List<AuditFinding> findings) {
        if (slot == null || slot.itemKey == null || slot.itemKey.isBlank() || slot.mustBeEmpty) return 0;
        if (!context.isValidItem(slot.itemKey)) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Armor set '" + fileName + "' " + slotName + " item '" + slot.itemKey + "' is not registered",
                CONFIG_DIR + "/" + fileName));
            return 1;
        }
        return 0;
    }

    private static class ArmorSetFile { String armorSetName; ArmorSlot head, chest, legs, boots; }
    private static class ArmorSlot { String itemKey; boolean mustBeEmpty; }
}
