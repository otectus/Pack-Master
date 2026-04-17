package com.packmaster.common.audit;

import com.packmaster.PackMaster;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class AuditEngine {

    private final String modVersion;
    private final List<Auditor> auditors;

    public AuditEngine(String modVersion, List<Auditor> auditors) {
        this.modVersion = modVersion;
        this.auditors = List.copyOf(auditors);
    }

    public AuditResult runAll(Path gameDir) {
        AuditContext context = new AuditContext(gameDir);
        List<AuditFinding> allFindings = new ArrayList<>();

        // Run standard auditors
        for (Auditor auditor : auditors) {
            if (auditor.isPostProcessor()) continue;
            if (!auditor.isApplicable(context)) {
                PackMaster.LOGGER.info("[Audit] Skipping (not applicable): {}", auditor.getDisplayName());
                allFindings.add(new AuditFinding(
                    AuditFinding.Severity.INFO,
                    auditor.getId(),
                    "Auditor skipped — prerequisites not present",
                    "isApplicable=false"
                ));
                continue;
            }
            PackMaster.LOGGER.info("[Audit] Running: {}", auditor.getDisplayName());
            try {
                List<AuditFinding> findings = auditor.audit(context);
                allFindings.addAll(findings);
                PackMaster.LOGGER.info("[Audit] {} completed: {} finding(s)",
                    auditor.getDisplayName(), findings.size());
            } catch (Exception e) {
                PackMaster.LOGGER.error("[Audit] {} failed with exception", auditor.getDisplayName(), e);
                allFindings.add(new AuditFinding(
                    AuditFinding.Severity.ERROR,
                    auditor.getId(),
                    "Auditor threw an unhandled exception: " + e.getMessage(),
                    e.getClass().getName()
                ));
            }
        }

        // Run post-processors over accumulated findings via the SPI (no hard-coded instanceof).
        for (Auditor postProcessor : auditors) {
            if (!postProcessor.isPostProcessor()) continue;
            if (!postProcessor.isApplicable(context)) {
                PackMaster.LOGGER.info("[Audit] Skipping post-processor (not applicable): {}", postProcessor.getDisplayName());
                continue;
            }
            PackMaster.LOGGER.info("[Audit] Running post-processor: {}", postProcessor.getDisplayName());
            try {
                List<AuditFinding> extra = postProcessor.postProcess(allFindings, context);
                if (extra != null && !extra.isEmpty()) allFindings.addAll(extra);
            } catch (Exception e) {
                PackMaster.LOGGER.error("[Audit] Post-processor '{}' failed",
                    postProcessor.getId(), e);
            }
        }

        AuditResult result = new AuditResult(modVersion, allFindings);
        PackMaster.LOGGER.info("[Audit] Complete: {} errors, {} warnings, {} info",
            result.totalErrors(), result.totalWarnings(), result.totalInfos());
        return result;
    }
}
