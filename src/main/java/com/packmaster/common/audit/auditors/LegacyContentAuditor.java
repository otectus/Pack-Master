package com.packmaster.common.audit.auditors;

import com.packmaster.common.audit.*;
import com.packmaster.common.audit.AuditFinding.Severity;
import net.minecraftforge.fml.ModList;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LegacyContentAuditor implements Auditor {

    private static final String ID = "legacy_content";
    private static final String DISPLAY = "Legacy Content";
    private static final Pattern ITEM_QUOTE = Pattern.compile("'([a-z_][a-z0-9_]*:[a-z0-9_/.]+)'");
    private static final Pattern ITEM_DQUOTE = Pattern.compile("\"([a-z_][a-z0-9_]*:[a-z0-9_/.]+)\"");

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }
    @Override public boolean isPostProcessor() { return true; }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        return List.of();
    }

    @Override
    public List<AuditFinding> postProcess(List<AuditFinding> priorFindings, AuditContext context) {
        return analyze(priorFindings);
    }

    public List<AuditFinding> analyze(List<AuditFinding> priorFindings) {
        List<AuditFinding> findings = new ArrayList<>();
        Map<String, Set<String>> invalidByNamespace = new LinkedHashMap<>();

        for (AuditFinding f : priorFindings) {
            if (f.getSeverity() != Severity.ERROR) continue;
            String msg = f.getMessage();
            if (!msg.contains("not registered") && !msg.contains("unregistered")) continue;

            String itemId = extractItemId(msg);
            if (itemId == null) continue;

            int colon = itemId.indexOf(':');
            if (colon <= 0) continue;
            invalidByNamespace.computeIfAbsent(itemId.substring(0, colon), k -> new LinkedHashSet<>())
                .add(itemId);
        }

        for (Map.Entry<String, Set<String>> entry : invalidByNamespace.entrySet()) {
            String ns = entry.getKey();
            Set<String> items = entry.getValue();

            if (!ModList.get().isLoaded(ns)) {
                findings.add(new AuditFinding(Severity.WARNING, ID,
                    "Mod '" + ns + "' is not installed; " + items.size()
                        + " item reference(s) will be invalid: " + abbreviate(items),
                    "ModList check"));
            } else {
                findings.add(new AuditFinding(Severity.WARNING, ID,
                    "Mod '" + ns + "' is installed but " + items.size()
                        + " item(s) not found — possible version mismatch: " + abbreviate(items),
                    "ModList check"));
            }
        }

        if (invalidByNamespace.isEmpty()) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "No legacy/stale item references detected", ""));
        }
        return findings;
    }

    private static String extractItemId(String msg) {
        Matcher m = ITEM_DQUOTE.matcher(msg);
        if (m.find()) return m.group(1);
        m = ITEM_QUOTE.matcher(msg);
        if (m.find()) return m.group(1);
        return null;
    }

    private static String abbreviate(Set<String> items) {
        if (items.size() <= 3) return items.toString();
        Iterator<String> it = items.iterator();
        return "[" + it.next() + ", " + it.next() + ", " + it.next()
            + ", ... +" + (items.size() - 3) + " more]";
    }
}
