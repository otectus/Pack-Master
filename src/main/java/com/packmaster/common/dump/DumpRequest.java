package com.packmaster.common.dump;

import java.nio.file.Path;
import java.util.*;

/**
 * Describes what dataset(s) to dump, with filters and options.
 */
public class DumpRequest {
    private final Set<String> datasets;
    private final DumpFilter filter;
    private final Path outputRoot;
    private final boolean dryRun;
    private final boolean dumpAll;
    private String runTimestamp;

    private DumpRequest(Builder builder) {
        this.datasets = Collections.unmodifiableSet(new LinkedHashSet<>(builder.datasets));
        this.filter = builder.filter;
        this.outputRoot = builder.outputRoot;
        this.dryRun = builder.dryRun;
        this.dumpAll = builder.dumpAll;
    }

    public Set<String> getDatasets() { return datasets; }
    public DumpFilter getFilter() { return filter; }
    public Path getOutputRoot() { return outputRoot; }
    public boolean isDryRun() { return dryRun; }
    public boolean isDumpAll() { return dumpAll; }
    public String getRunTimestamp() { return runTimestamp; }
    public void setRunTimestamp(String runTimestamp) { this.runTimestamp = runTimestamp; }

    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private final Set<String> datasets = new LinkedHashSet<>();
        private DumpFilter filter = new DumpFilter();
        private Path outputRoot;
        private boolean dryRun = false;
        private boolean dumpAll = false;

        public Builder dataset(String dataset) { this.datasets.add(dataset); return this; }
        public Builder datasets(Collection<String> ds) { this.datasets.addAll(ds); return this; }
        public Builder filter(DumpFilter filter) { this.filter = filter; return this; }
        public Builder outputRoot(Path root) { this.outputRoot = root; return this; }
        public Builder dryRun(boolean dryRun) { this.dryRun = dryRun; return this; }
        public Builder dumpAll(boolean all) { this.dumpAll = all; return this; }

        public DumpRequest build() { return new DumpRequest(this); }
    }
}
