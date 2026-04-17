package com.packmaster.common.audit;

import java.util.List;

/**
 * Result of comparing two audit runs. Classifies findings as fixed, introduced, or persisting.
 */
public class AuditDiffResult {

    private final String runIdA;
    private final String runIdB;
    private final String timestampA;
    private final String timestampB;
    private final List<AuditDiffEngine.FindingKey> fixed;
    private final List<AuditDiffEngine.FindingKey> introduced;
    private final List<AuditDiffEngine.FindingKey> persisting;

    public AuditDiffResult(String runIdA, String runIdB,
                           String timestampA, String timestampB,
                           List<AuditDiffEngine.FindingKey> fixed,
                           List<AuditDiffEngine.FindingKey> introduced,
                           List<AuditDiffEngine.FindingKey> persisting) {
        this.runIdA = runIdA;
        this.runIdB = runIdB;
        this.timestampA = timestampA;
        this.timestampB = timestampB;
        this.fixed = List.copyOf(fixed);
        this.introduced = List.copyOf(introduced);
        this.persisting = List.copyOf(persisting);
    }

    public String getRunIdA() { return runIdA; }
    public String getRunIdB() { return runIdB; }
    public String getTimestampA() { return timestampA; }
    public String getTimestampB() { return timestampB; }
    public List<AuditDiffEngine.FindingKey> getFixed() { return fixed; }
    public List<AuditDiffEngine.FindingKey> getIntroduced() { return introduced; }
    public List<AuditDiffEngine.FindingKey> getPersisting() { return persisting; }

    public int fixedCount() { return fixed.size(); }
    public int introducedCount() { return introduced.size(); }
    public int persistingCount() { return persisting.size(); }
}
