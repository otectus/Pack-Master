package com.packmaster.common.audit;

public class AuditFinding {

    public enum Severity { ERROR, WARNING, INFO }

    private final Severity severity;
    private final String category;
    private final String message;
    private final FindingContext structuredContext;

    /** Backward-compatible constructor wrapping a plain string context. */
    public AuditFinding(Severity severity, String category, String message, String context) {
        this(severity, category, message, FindingContext.of(context));
    }

    /** Constructor with structured context for richer programmatic access. */
    public AuditFinding(Severity severity, String category, String message, FindingContext context) {
        this.severity = severity;
        this.category = category;
        this.message = message;
        this.structuredContext = context;
    }

    public Severity getSeverity() { return severity; }
    public String getCategory() { return category; }
    public String getMessage() { return message; }
    public String getContext() { return structuredContext.getRaw(); }
    public FindingContext getStructuredContext() { return structuredContext; }
}
