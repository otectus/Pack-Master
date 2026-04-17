package com.packmaster.common.audit;

import java.util.Collections;
import java.util.List;

public interface Auditor {
    String getId();
    String getDisplayName();
    List<AuditFinding> audit(AuditContext context);

    /**
     * Post-processors run after all standard auditors and analyze their accumulated findings.
     * Implementers should override {@link #postProcess(List, AuditContext)}.
     */
    default boolean isPostProcessor() { return false; }

    /**
     * Called after every standard auditor has run. Default implementation returns no
     * additional findings. Override to summarize or cross-reference findings from
     * other auditors (e.g. group invalid item references by mod namespace).
     */
    default List<AuditFinding> postProcess(List<AuditFinding> priorFindings, AuditContext context) {
        return Collections.emptyList();
    }

    /**
     * Gate that lets the engine skip an auditor whose prerequisites aren't present
     * (e.g. a pack-specific config file is missing). Returning false causes the engine
     * to log "skipped" rather than run the auditor and report zero findings, which is
     * ambiguous with "clean pass".
     */
    default boolean isApplicable(AuditContext context) {
        return true;
    }
}
