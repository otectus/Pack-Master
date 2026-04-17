package com.packmaster.common.dump;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central registry of all available dataset dumpers.
 * Thread-safe: registrations may occur from mod init while reads happen during dumps.
 */
public final class DatasetRegistry {

    private static final Map<String, DatasetDumper> DUMPERS = new ConcurrentHashMap<>();

    private DatasetRegistry() {}

    public static void register(DatasetDumper dumper) {
        DUMPERS.put(dumper.getDatasetId(), dumper);
    }

    public static Optional<DatasetDumper> get(String datasetId) {
        return Optional.ofNullable(DUMPERS.get(datasetId));
    }

    public static Collection<DatasetDumper> getAll() {
        return Collections.unmodifiableCollection(DUMPERS.values());
    }

    public static Set<String> getDatasetIds() {
        return Collections.unmodifiableSet(DUMPERS.keySet());
    }

    public static boolean exists(String datasetId) {
        return DUMPERS.containsKey(datasetId);
    }
}
