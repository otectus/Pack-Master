package com.packmaster.common.audit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Compares two audit reports and classifies findings as fixed, introduced, or persisting.
 */
public final class AuditDiffEngine {

    private AuditDiffEngine() {}

    /**
     * Identity key for a finding. Uses (severity, category, message) for comparison.
     * Context is excluded since details may change while the core issue persists.
     */
    public record FindingKey(String severity, String category, String message) {}

    public static AuditDiffResult compare(Path runDirA, Path runDirB) throws IOException {
        JsonObject reportA = parseReport(runDirA.resolve("audit-report.json"));
        JsonObject reportB = parseReport(runDirB.resolve("audit-report.json"));

        String runIdA = runDirA.getFileName().toString();
        String runIdB = runDirB.getFileName().toString();
        String timestampA = reportA.has("timestamp") ? reportA.get("timestamp").getAsString() : "";
        String timestampB = reportB.has("timestamp") ? reportB.get("timestamp").getAsString() : "";

        List<FindingKey> findingsA = extractFindings(reportA);
        List<FindingKey> findingsB = extractFindings(reportB);

        Set<FindingKey> setA = new LinkedHashSet<>(findingsA);
        Set<FindingKey> setB = new LinkedHashSet<>(findingsB);

        // Fixed: in A but not in B
        List<FindingKey> fixed = new ArrayList<>();
        for (FindingKey f : findingsA) {
            if (!setB.contains(f)) fixed.add(f);
        }

        // Introduced: in B but not in A
        List<FindingKey> introduced = new ArrayList<>();
        for (FindingKey f : findingsB) {
            if (!setA.contains(f)) introduced.add(f);
        }

        // Persisting: in both A and B
        List<FindingKey> persisting = new ArrayList<>();
        for (FindingKey f : findingsB) {
            if (setA.contains(f)) persisting.add(f);
        }

        return new AuditDiffResult(runIdA, runIdB, timestampA, timestampB,
            fixed, introduced, persisting);
    }

    private static JsonObject parseReport(Path path) throws IOException {
        String content = Files.readString(path);
        return JsonParser.parseString(content).getAsJsonObject();
    }

    private static List<FindingKey> extractFindings(JsonObject report) {
        List<FindingKey> findings = new ArrayList<>();
        if (!report.has("categories")) return findings;

        JsonObject categories = report.getAsJsonObject("categories");
        for (String category : categories.keySet()) {
            JsonObject cat = categories.getAsJsonObject(category);
            if (!cat.has("findings")) continue;
            JsonArray findingArray = cat.getAsJsonArray("findings");
            for (JsonElement elem : findingArray) {
                JsonObject fo = elem.getAsJsonObject();
                String severity = fo.has("severity") ? fo.get("severity").getAsString() : "";
                String message = fo.has("message") ? fo.get("message").getAsString() : "";
                findings.add(new FindingKey(severity, category, message));
            }
        }
        return findings;
    }
}
