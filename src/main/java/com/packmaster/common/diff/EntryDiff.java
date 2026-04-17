package com.packmaster.common.diff;

import java.util.List;

/**
 * Represents a single entry that changed between two dump runs.
 */
public record EntryDiff(
        String resourceId,
        String dataset,
        String filePath,
        List<FieldChange> changes
) {
    /**
     * A single field-level change.
     */
    public record FieldChange(
            String fieldPath,
            String oldValue,
            String newValue
    ) {}
}
