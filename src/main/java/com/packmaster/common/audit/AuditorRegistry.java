package com.packmaster.common.audit;

import com.packmaster.PackMaster;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Central registry of all available auditors.
 * Thread-safe: registrations occur at server start, reads happen during audit runs.
 */
public final class AuditorRegistry {

    private static final Map<String, Auditor> AUDITORS = new ConcurrentHashMap<>();

    private AuditorRegistry() {}

    public static void register(Auditor auditor) {
        AUDITORS.put(auditor.getId(), auditor);
    }

    public static Optional<Auditor> get(String id) {
        return Optional.ofNullable(AUDITORS.get(id));
    }

    public static Collection<Auditor> getAll() {
        return Collections.unmodifiableCollection(AUDITORS.values());
    }

    public static Set<String> getIds() {
        return Collections.unmodifiableSet(AUDITORS.keySet());
    }

    public static boolean exists(String id) {
        return AUDITORS.containsKey(id);
    }

    public static List<Auditor> getStandardAuditors() {
        return AUDITORS.values().stream()
            .filter(a -> !a.isPostProcessor())
            .collect(Collectors.toList());
    }

    public static List<Auditor> getPostProcessors() {
        return AUDITORS.values().stream()
            .filter(Auditor::isPostProcessor)
            .collect(Collectors.toList());
    }

    /**
     * Resolves a list of auditor IDs to Auditor instances.
     * Logs warnings for unknown IDs and skips them.
     */
    public static List<Auditor> resolve(List<String> ids) {
        List<Auditor> resolved = new ArrayList<>();
        for (String id : ids) {
            Optional<Auditor> opt = get(id);
            if (opt.isPresent()) {
                resolved.add(opt.get());
            } else {
                PackMaster.LOGGER.warn("Requested auditor '{}' not found in registry, skipping", id);
            }
        }
        return resolved;
    }
}
