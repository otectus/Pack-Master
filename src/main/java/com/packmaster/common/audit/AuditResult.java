package com.packmaster.common.audit;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class AuditResult {

    private final Instant timestamp;
    private final String modVersion;
    private final List<AuditFinding> findings;

    public AuditResult(String modVersion, List<AuditFinding> findings) {
        this.timestamp = Instant.now();
        this.modVersion = modVersion;
        this.findings = List.copyOf(findings);
    }

    public Instant getTimestamp() { return timestamp; }
    public String getModVersion() { return modVersion; }
    public List<AuditFinding> getFindings() { return findings; }

    public long totalErrors() {
        return findings.stream().filter(f -> f.getSeverity() == AuditFinding.Severity.ERROR).count();
    }

    public long totalWarnings() {
        return findings.stream().filter(f -> f.getSeverity() == AuditFinding.Severity.WARNING).count();
    }

    public long totalInfos() {
        return findings.stream().filter(f -> f.getSeverity() == AuditFinding.Severity.INFO).count();
    }

    public Map<String, List<AuditFinding>> byCategory() {
        return findings.stream().collect(Collectors.groupingBy(AuditFinding::getCategory));
    }
}
