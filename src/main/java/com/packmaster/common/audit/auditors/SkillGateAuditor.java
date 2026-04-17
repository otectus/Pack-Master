package com.packmaster.common.audit.auditors;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.packmaster.common.audit.*;
import com.packmaster.common.audit.AuditFinding.Severity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class SkillGateAuditor implements Auditor {

    private static final String ID = "skill_gates";
    private static final String DISPLAY = "RunicSkills Lock Items";
    private static final String CONFIG_PATH = "config/RunicSkills/runicskills.lockItems.json5";
    private static final Gson GSON = new Gson();

    private static final Set<String> VALID_SKILLS = Set.of(
        "Strength", "Constitution", "Dexterity", "Endurance",
        "Intelligence", "Building", "Wisdom", "Magic", "Fortune"
    );
    private static final int MIN_LEVEL = 1;
    private static final int MAX_LEVEL = 32;

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }

    @Override
    public boolean isApplicable(AuditContext context) {
        return Files.exists(context.getGameDir().resolve(CONFIG_PATH));
    }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        List<AuditFinding> findings = new ArrayList<>();
        Path file = context.getGameDir().resolve(CONFIG_PATH);

        if (!Files.exists(file)) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "RunicSkills lockItems config not found, skipping", CONFIG_PATH));
            return findings;
        }

        String raw;
        try { raw = Files.readString(file); }
        catch (IOException e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Failed to read file: " + e.getMessage(), CONFIG_PATH));
            return findings;
        }

        LockItemsFile parsed;
        try {
            parsed = GSON.fromJson(Json5Preprocessor.toStrictJson(raw), LockItemsFile.class);
        } catch (JsonSyntaxException e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "JSON parse failed: " + e.getMessage(), CONFIG_PATH));
            return findings;
        }

        if (parsed.lockItemList == null) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "lockItemList is null or missing", CONFIG_PATH));
            return findings;
        }

        int validCount = 0;
        for (LockItemEntry entry : parsed.lockItemList) {
            if (entry.item == null || entry.item.isBlank()) {
                findings.add(new AuditFinding(Severity.ERROR, ID,
                    "Entry has null or blank item ID", CONFIG_PATH));
                continue;
            }
            if (!context.isValidItem(entry.item)) {
                findings.add(new AuditFinding(Severity.ERROR, ID,
                    "Item '" + entry.item + "' is not registered", CONFIG_PATH));
            }
            if (entry.skills != null) {
                for (SkillReq req : entry.skills) {
                    if (req.skill == null || !VALID_SKILLS.contains(req.skill)) {
                        findings.add(new AuditFinding(Severity.ERROR, ID,
                            "Item '" + entry.item + "' has invalid skill: '" + req.skill + "'",
                            CONFIG_PATH));
                    }
                    if (req.level < MIN_LEVEL || req.level > MAX_LEVEL) {
                        findings.add(new AuditFinding(Severity.WARNING, ID,
                            "Item '" + entry.item + "' has level " + req.level
                                + " outside [" + MIN_LEVEL + "-" + MAX_LEVEL + "]",
                            CONFIG_PATH));
                    }
                }
            }
            validCount++;
        }

        findings.add(new AuditFinding(Severity.INFO, ID,
            "Audited " + validCount + " lock item entries", CONFIG_PATH));
        return findings;
    }

    private static class LockItemsFile { List<LockItemEntry> lockItemList; }
    private static class LockItemEntry { String item; List<SkillReq> skills; }
    private static class SkillReq { String skill; int level; }
}
