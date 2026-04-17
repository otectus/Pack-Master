package com.packmaster.common.dump;

import java.nio.file.Path;
import java.util.*;

/**
 * Result of a dump operation.
 */
public class DumpResult {
    private final String dataset;
    private final int totalEntries;
    private final int writtenFiles;
    private final int errors;
    private final long durationMs;
    private final Path outputPath;
    private final List<DumpError> errorList;

    public DumpResult(String dataset, int totalEntries, int writtenFiles,
                      int errors, long durationMs, Path outputPath, List<DumpError> errorList) {
        this.dataset = dataset;
        this.totalEntries = totalEntries;
        this.writtenFiles = writtenFiles;
        this.errors = errors;
        this.durationMs = durationMs;
        this.outputPath = outputPath;
        this.errorList = Collections.unmodifiableList(errorList);
    }

    public String getDataset() { return dataset; }
    public int getTotalEntries() { return totalEntries; }
    public int getWrittenFiles() { return writtenFiles; }
    public int getErrors() { return errors; }
    public long getDurationMs() { return durationMs; }
    public Path getOutputPath() { return outputPath; }
    public List<DumpError> getErrorList() { return errorList; }

    public static class DumpError {
        private final String entryId;
        private final String message;
        private final String exceptionType;

        public DumpError(String entryId, String message, String exceptionType) {
            this.entryId = entryId;
            this.message = message;
            this.exceptionType = exceptionType;
        }

        public String getEntryId() { return entryId; }
        public String getMessage() { return message; }
        public String getExceptionType() { return exceptionType; }
    }
}
