package com.packmaster.common.audit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.StableJson;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class AuditReport {

    private static final DateTimeFormatter ISO_FMT = DateTimeFormatter.ISO_INSTANT;
    private static final DateTimeFormatter DISPLAY_FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'");
    private static final DateTimeFormatter RUN_ID_FORMAT =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneOffset.UTC);

    public record WriteResult(Path reportDir, String runId) {}

    /**
     * Writes audit report to a timestamped subdirectory under {outputDir}/audit/{runId}/.
     */
    public static WriteResult write(AuditResult result, Path outputDir) throws IOException {
        String runId = RUN_ID_FORMAT.format(result.getTimestamp());
        Path reportDir = outputDir.resolve("audit").resolve(runId);
        writeJson(result, reportDir.resolve("audit-report.json"));
        writeMarkdown(result, reportDir.resolve("audit-report.md"));
        return new WriteResult(reportDir, runId);
    }

    /**
     * Writes audit report into an existing dump run directory at {runDir}/audit/.
     */
    public static Path writeIntoDumpRun(AuditResult result, Path runDir) throws IOException {
        Path auditDir = runDir.resolve("audit");
        writeJson(result, auditDir.resolve("audit-report.json"));
        writeMarkdown(result, auditDir.resolve("audit-report.md"));
        return auditDir;
    }

    private static void writeJson(AuditResult result, Path path) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", 2);
        root.addProperty("timestamp",
            ISO_FMT.format(result.getTimestamp().atOffset(ZoneOffset.UTC)));
        root.addProperty("modVersion", result.getModVersion());

        JsonObject summary = new JsonObject();
        summary.addProperty("totalFindings", result.getFindings().size());
        summary.addProperty("errors", result.totalErrors());
        summary.addProperty("warnings", result.totalWarnings());
        summary.addProperty("info", result.totalInfos());
        root.add("summary", summary);

        JsonObject categories = new JsonObject();
        for (Map.Entry<String, List<AuditFinding>> entry : result.byCategory().entrySet()) {
            JsonObject cat = new JsonObject();
            JsonArray findingArray = new JsonArray();
            for (AuditFinding f : entry.getValue()) {
                JsonObject fo = new JsonObject();
                fo.addProperty("severity", f.getSeverity().name());
                fo.addProperty("message", f.getMessage());
                fo.add("context", f.getStructuredContext().toJson());
                findingArray.add(fo);
            }
            cat.add("findings", findingArray);
            categories.add(entry.getKey(), cat);
        }
        root.add("categories", categories);

        AtomicFileWriter.write(path, StableJson.toStableJson(root, true));
    }

    private static void writeMarkdown(AuditResult result, Path path) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# Pack Master Audit Report\n\n");
        sb.append("**Generated**: ").append(
            DISPLAY_FMT.format(result.getTimestamp().atOffset(ZoneOffset.UTC))
        ).append("  \n");
        sb.append("**Version**: ").append(result.getModVersion()).append("\n\n");

        sb.append("## Summary\n\n");
        sb.append("| Severity | Count |\n");
        sb.append("|----------|------:|\n");
        sb.append("| Errors   | ").append(result.totalErrors()).append(" |\n");
        sb.append("| Warnings | ").append(result.totalWarnings()).append(" |\n");
        sb.append("| Info     | ").append(result.totalInfos()).append(" |\n");
        sb.append("| **Total** | **").append(result.getFindings().size()).append("** |\n\n");
        sb.append("---\n\n");

        for (Map.Entry<String, List<AuditFinding>> entry : result.byCategory().entrySet()) {
            String category = entry.getKey();
            List<AuditFinding> findings = entry.getValue();

            sb.append("## ").append(category).append("\n\n");

            List<AuditFinding> issues = findings.stream()
                .filter(f -> f.getSeverity() != AuditFinding.Severity.INFO)
                .toList();
            List<AuditFinding> infos = findings.stream()
                .filter(f -> f.getSeverity() == AuditFinding.Severity.INFO)
                .toList();

            if (issues.isEmpty()) {
                sb.append("No issues found.\n\n");
            } else {
                sb.append("| Severity | Message | Context |\n");
                sb.append("|----------|---------|----------|\n");
                for (AuditFinding f : issues) {
                    sb.append("| ").append(f.getSeverity().name())
                        .append(" | ").append(esc(f.getMessage()))
                        .append(" | ").append(esc(f.getContext()))
                        .append(" |\n");
                }
                sb.append("\n");
            }

            for (AuditFinding f : infos) {
                sb.append("*").append(f.getMessage()).append("*\n\n");
            }
        }

        sb.append("---\n*Report generated by Pack Master v")
            .append(result.getModVersion()).append("*\n");

        AtomicFileWriter.write(path, sb.toString());
    }

    private static String esc(String text) {
        if (text == null) return "";
        return text.replace("|", "\\|").replace("\n", " ");
    }
}
