package com.packmaster.common.diff;

import java.util.List;
import java.util.Map;

/**
 * The result of comparing two dump runs.
 */
public class DiffReport {

    private final String runIdA;
    private final String runIdB;
    private final String timestampA;
    private final String timestampB;
    private final List<String> added;
    private final List<String> removed;
    private final List<EntryDiff> changed;
    private final Map<String, DatasetSummary> datasetSummaries;
    private final int unchangedCount;

    public DiffReport(String runIdA, String runIdB, String timestampA, String timestampB,
                      List<String> added, List<String> removed, List<EntryDiff> changed,
                      Map<String, DatasetSummary> datasetSummaries, int unchangedCount) {
        this.runIdA = runIdA;
        this.runIdB = runIdB;
        this.timestampA = timestampA;
        this.timestampB = timestampB;
        this.added = added;
        this.removed = removed;
        this.changed = changed;
        this.datasetSummaries = datasetSummaries;
        this.unchangedCount = unchangedCount;
    }

    public String getRunIdA() { return runIdA; }
    public String getRunIdB() { return runIdB; }
    public String getTimestampA() { return timestampA; }
    public String getTimestampB() { return timestampB; }
    public List<String> getAdded() { return added; }
    public List<String> getRemoved() { return removed; }
    public List<EntryDiff> getChanged() { return changed; }
    public Map<String, DatasetSummary> getDatasetSummaries() { return datasetSummaries; }
    public int getUnchangedCount() { return unchangedCount; }

    public int getTotalChanges() {
        return added.size() + removed.size() + changed.size();
    }

    /**
     * Per-dataset change summary.
     */
    public record DatasetSummary(int added, int removed, int changed) {}
}
