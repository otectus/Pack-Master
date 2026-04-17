package com.packmaster.common.audit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.packmaster.PackMaster;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Discovers timestamped audit run directories under {outputRoot}/audit/.
 */
public final class AuditRunDiscovery {

    private AuditRunDiscovery() {}

    public record AuditRunInfo(String runId, String timestamp, Path path,
                               int totalFindings, long errors, long warnings) {}

    /**
     * Scans {outputRoot}/audit/ for run directories containing audit-report.json.
     * Returns a sorted list (oldest first).
     */
    public static List<AuditRunInfo> findRuns(Path outputRoot) {
        Path auditDir = outputRoot.resolve("audit");
        if (!Files.isDirectory(auditDir)) return Collections.emptyList();

        List<AuditRunInfo> runs = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(auditDir)) {
            for (Path runDir : stream) {
                if (!Files.isDirectory(runDir)) continue;
                Path reportPath = runDir.resolve("audit-report.json");
                if (!Files.exists(reportPath)) continue;

                try {
                    String content = Files.readString(reportPath);
                    JsonObject obj = JsonParser.parseString(content).getAsJsonObject();
                    String timestamp = obj.has("timestamp") ? obj.get("timestamp").getAsString() : "";
                    int totalFindings = 0;
                    long errors = 0;
                    long warnings = 0;
                    if (obj.has("summary")) {
                        JsonObject summary = obj.getAsJsonObject("summary");
                        totalFindings = summary.has("totalFindings") ?
                            summary.get("totalFindings").getAsInt() : 0;
                        errors = summary.has("errors") ? summary.get("errors").getAsLong() : 0;
                        warnings = summary.has("warnings") ? summary.get("warnings").getAsLong() : 0;
                    }
                    String runId = runDir.getFileName().toString();
                    runs.add(new AuditRunInfo(runId, timestamp, runDir,
                        totalFindings, errors, warnings));
                } catch (Exception e) {
                    PackMaster.LOGGER.debug("Skipping unreadable audit run: {}", runDir, e);
                }
            }
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to scan audit runs in {}", auditDir, e);
        }

        runs.sort(Comparator.comparing(AuditRunInfo::runId));
        return runs;
    }
}
