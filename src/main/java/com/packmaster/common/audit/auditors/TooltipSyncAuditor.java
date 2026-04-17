package com.packmaster.common.audit.auditors;

import com.google.gson.Gson;
import com.packmaster.common.audit.*;
import com.packmaster.common.audit.AuditFinding.Severity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TooltipSyncAuditor implements Auditor {

    private static final String ID = "tooltip_sync";
    private static final String DISPLAY = "Tooltip/SkillGate Sync";
    private static final String TOOLTIP_PATH = "kubejs/client_scripts/tooltips.js";
    private static final String LOCK_ITEMS_PATH = "config/RunicSkills/runicskills.lockItems.json5";
    private static final Gson GSON = new Gson();

    private static final Pattern GATE_PATTERN = Pattern.compile(
        "\\{\\s*item:\\s*'([^']+)'\\s*,\\s*req:\\s*'([^']+)'\\s*\\}"
    );

    private static final List<String> SHULKER_COLORS = List.of(
        "", "white_", "light_gray_", "gray_", "black_", "brown_",
        "red_", "orange_", "yellow_", "lime_", "green_", "cyan_",
        "light_blue_", "blue_", "purple_", "magenta_", "pink_"
    );

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }

    @Override
    public boolean isApplicable(AuditContext context) {
        Path gameDir = context.getGameDir();
        return Files.exists(gameDir.resolve(TOOLTIP_PATH))
            || Files.exists(gameDir.resolve(LOCK_ITEMS_PATH));
    }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        List<AuditFinding> findings = new ArrayList<>();

        Map<String, String> tooltipGates = extractTooltipGates(context.getGameDir(), findings);
        Map<String, String> lockItemGates = extractLockItemGates(context.getGameDir(), findings);

        if (tooltipGates == null || lockItemGates == null) return findings;

        int matched = 0, tooltipOnly = 0, lockOnly = 0, mismatched = 0;

        for (Map.Entry<String, String> entry : tooltipGates.entrySet()) {
            String item = entry.getKey();
            String tooltipReq = entry.getValue();

            if (!lockItemGates.containsKey(item)) {
                findings.add(new AuditFinding(Severity.WARNING, ID,
                    "Tooltip gate for '" + item + "' (" + tooltipReq
                        + ") has no matching lockItems entry", TOOLTIP_PATH));
                tooltipOnly++;
            } else {
                String lockReq = lockItemGates.get(item);
                if (!tooltipReq.equals(lockReq)) {
                    findings.add(new AuditFinding(Severity.ERROR, ID,
                        "Gate mismatch for '" + item + "': tooltip='" + tooltipReq
                            + "' vs lockItems='" + lockReq + "'",
                        TOOLTIP_PATH + " vs " + LOCK_ITEMS_PATH));
                    mismatched++;
                } else {
                    matched++;
                }
            }
        }

        for (String item : lockItemGates.keySet()) {
            if (!tooltipGates.containsKey(item)) lockOnly++;
        }

        findings.add(new AuditFinding(Severity.INFO, ID,
            "Sync: " + matched + " matched, " + mismatched + " mismatched, "
                + tooltipOnly + " tooltip-only, " + lockOnly + " lockItems-only",
            TOOLTIP_PATH));
        return findings;
    }

    private Map<String, String> extractTooltipGates(Path gameDir, List<AuditFinding> findings) {
        Path file = gameDir.resolve(TOOLTIP_PATH);
        if (!Files.exists(file)) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "tooltips.js not found, skipping sync check", TOOLTIP_PATH));
            return null;
        }

        String content;
        try { content = Files.readString(file); }
        catch (IOException e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Failed to read tooltips.js: " + e.getMessage(), TOOLTIP_PATH));
            return null;
        }

        Map<String, String> gates = new LinkedHashMap<>();
        Matcher matcher = GATE_PATTERN.matcher(content);
        while (matcher.find()) gates.put(matcher.group(1), matcher.group(2));

        if (content.contains("shulkerColors")) {
            for (String color : SHULKER_COLORS) {
                gates.put("minecraft:" + color + "shulker_box", "Magic 12");
            }
        }

        if (gates.isEmpty()) {
            findings.add(new AuditFinding(Severity.WARNING, ID,
                "Could not extract any gates from tooltips.js", TOOLTIP_PATH));
            return null;
        }
        return gates;
    }

    private Map<String, String> extractLockItemGates(Path gameDir, List<AuditFinding> findings) {
        Path file = gameDir.resolve(LOCK_ITEMS_PATH);
        if (!Files.exists(file)) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "lockItems config not found, skipping sync check", LOCK_ITEMS_PATH));
            return null;
        }

        LockItemsFile parsed;
        try {
            String json = Json5Preprocessor.toStrictJson(Files.readString(file));
            parsed = GSON.fromJson(json, LockItemsFile.class);
        } catch (Exception e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Failed to parse lockItems: " + e.getMessage(), LOCK_ITEMS_PATH));
            return null;
        }

        if (parsed.lockItemList == null) return Map.of();

        Map<String, String> gates = new LinkedHashMap<>();
        for (LockItemEntry entry : parsed.lockItemList) {
            if (entry.item == null || entry.skills == null) continue;
            StringJoiner joiner = new StringJoiner(", ");
            for (SkillReq req : entry.skills) {
                if (req.skill != null) joiner.add(req.skill + " " + req.level);
            }
            gates.put(entry.item, joiner.toString());
        }
        return gates;
    }

    private static class LockItemsFile { List<LockItemEntry> lockItemList; }
    private static class LockItemEntry { String item; List<SkillReq> skills; }
    private static class SkillReq { String skill; int level; }
}
