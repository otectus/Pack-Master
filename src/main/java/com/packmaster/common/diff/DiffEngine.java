package com.packmaster.common.diff;

import com.google.gson.*;
import com.packmaster.PackMaster;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Compares two dump runs using checksums for fast detection and
 * JSON field-level comparison for changed entries.
 */
public final class DiffEngine {

    private DiffEngine() {}

    /**
     * Compare two dump runs and produce a DiffReport.
     *
     * @param runA       Path to the older run directory
     * @param runB       Path to the newer run directory
     * @param datasetFilter Optional dataset ID filter (null for all)
     * @param namespaceFilter Optional namespace filter (null for all)
     */
    public static DiffReport compare(Path runA, Path runB, String datasetFilter, String namespaceFilter) {
        // Load checksums
        Map<String, String> checksumsA = loadChecksums(runA);
        Map<String, String> checksumsB = loadChecksums(runB);

        // Load manifests for metadata
        String runIdA = loadManifestField(runA, "run_id");
        String runIdB = loadManifestField(runB, "run_id");
        String timestampA = loadManifestField(runA, "timestamp");
        String timestampB = loadManifestField(runB, "timestamp");

        // Filter to dataset files only (inside datasets/ directory)
        Map<String, String> filteredA = filterDatasetFiles(checksumsA, datasetFilter, namespaceFilter);
        Map<String, String> filteredB = filterDatasetFiles(checksumsB, datasetFilter, namespaceFilter);

        // Compute sets
        Set<String> allKeys = new LinkedHashSet<>();
        allKeys.addAll(filteredA.keySet());
        allKeys.addAll(filteredB.keySet());

        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<String> potentiallyChanged = new ArrayList<>();
        int unchangedCount = 0;

        for (String key : allKeys) {
            boolean inA = filteredA.containsKey(key);
            boolean inB = filteredB.containsKey(key);

            if (inA && !inB) {
                removed.add(key);
            } else if (!inA && inB) {
                added.add(key);
            } else {
                // Both present
                if (filteredA.get(key).equals(filteredB.get(key))) {
                    unchangedCount++;
                } else {
                    potentiallyChanged.add(key);
                }
            }
        }

        // For changed files, compute field-level diffs
        List<EntryDiff> changed = new ArrayList<>();
        for (String key : potentiallyChanged) {
            try {
                EntryDiff diff = computeFieldDiff(runA, runB, key);
                if (diff != null && !diff.changes().isEmpty()) {
                    changed.add(diff);
                }
            } catch (Exception e) {
                // If we can't parse, just record it as changed with no details
                changed.add(new EntryDiff(extractResourceId(key), extractDataset(key), key, List.of(
                        new EntryDiff.FieldChange("_parse_error", "", e.getMessage())
                )));
            }
        }

        Collections.sort(added);
        Collections.sort(removed);

        // Per-dataset summaries
        Map<String, DiffReport.DatasetSummary> datasetSummaries = computeDatasetSummaries(added, removed, changed);

        return new DiffReport(runIdA, runIdB, timestampA, timestampB,
                added, removed, changed, datasetSummaries, unchangedCount);
    }

    private static Map<String, String> loadChecksums(Path runDir) {
        Path checksumFile = runDir.resolve("checksums.json");
        if (!Files.exists(checksumFile)) return Collections.emptyMap();

        try {
            String content = Files.readString(checksumFile);
            JsonObject obj = JsonParser.parseString(content).getAsJsonObject();
            Map<String, String> result = new LinkedHashMap<>();
            for (var entry : obj.entrySet()) {
                result.put(entry.getKey(), entry.getValue().getAsString());
            }
            return result;
        } catch (Exception e) {
            PackMaster.LOGGER.error("Failed to load checksums from {}", checksumFile, e);
            return Collections.emptyMap();
        }
    }

    private static String loadManifestField(Path runDir, String field) {
        Path manifestFile = runDir.resolve("manifest.json");
        try {
            String content = Files.readString(manifestFile);
            JsonObject obj = JsonParser.parseString(content).getAsJsonObject();
            return obj.has(field) ? obj.get(field).getAsString() : runDir.getFileName().toString();
        } catch (Exception e) {
            return runDir.getFileName().toString();
        }
    }

    /**
     * Filter checksum entries to only include dataset JSON files.
     * Exclude index.json, errors.json, manifest.json, etc.
     */
    private static Map<String, String> filterDatasetFiles(Map<String, String> checksums,
                                                           String datasetFilter, String namespaceFilter) {
        Map<String, String> filtered = new LinkedHashMap<>();
        for (var entry : checksums.entrySet()) {
            String path = entry.getKey();
            // Must be inside datasets/
            if (!path.startsWith("datasets/")) continue;
            // Skip index and error files
            String filename = path.substring(path.lastIndexOf('/') + 1);
            if (filename.equals("index.json") || filename.equals("errors.json")) continue;

            // Dataset filter
            if (datasetFilter != null) {
                String expectedPrefix = "datasets/" + datasetFilter + "/";
                if (!path.startsWith(expectedPrefix)) continue;
            }

            // Namespace filter (look for namespace in path)
            if (namespaceFilter != null && !path.contains("/" + namespaceFilter + "/")) continue;

            filtered.put(path, entry.getValue());
        }
        return filtered;
    }

    private static EntryDiff computeFieldDiff(Path runA, Path runB, String relativePath) throws IOException {
        Path fileA = runA.resolve(relativePath);
        Path fileB = runB.resolve(relativePath);

        if (!Files.exists(fileA) || !Files.exists(fileB)) return null;

        JsonObject jsonA = JsonParser.parseString(Files.readString(fileA)).getAsJsonObject();
        JsonObject jsonB = JsonParser.parseString(Files.readString(fileB)).getAsJsonObject();

        List<EntryDiff.FieldChange> changes = new ArrayList<>();
        compareJsonObjects(jsonA, jsonB, "", changes);

        // Filter out packmaster_meta changes (timestamp always differs)
        changes.removeIf(c -> c.fieldPath().startsWith("packmaster_meta."));

        String resourceId = extractResourceId(relativePath);
        String dataset = extractDataset(relativePath);
        return new EntryDiff(resourceId, dataset, relativePath, changes);
    }

    private static void compareJsonObjects(JsonObject a, JsonObject b, String prefix,
                                           List<EntryDiff.FieldChange> changes) {
        Set<String> allKeys = new LinkedHashSet<>();
        allKeys.addAll(a.keySet());
        allKeys.addAll(b.keySet());

        for (String key : allKeys) {
            String fieldPath = prefix.isEmpty() ? key : prefix + "." + key;
            JsonElement valA = a.get(key);
            JsonElement valB = b.get(key);

            if (valA == null) {
                changes.add(new EntryDiff.FieldChange(fieldPath, "<absent>", elementToString(valB)));
            } else if (valB == null) {
                changes.add(new EntryDiff.FieldChange(fieldPath, elementToString(valA), "<absent>"));
            } else if (valA.isJsonObject() && valB.isJsonObject()) {
                compareJsonObjects(valA.getAsJsonObject(), valB.getAsJsonObject(), fieldPath, changes);
            } else if (valA.isJsonArray() && valB.isJsonArray()) {
                compareJsonArrays(valA.getAsJsonArray(), valB.getAsJsonArray(), fieldPath, changes);
            } else if (!valA.equals(valB)) {
                changes.add(new EntryDiff.FieldChange(fieldPath, elementToString(valA), elementToString(valB)));
            }
        }
    }

    private static void compareJsonArrays(JsonArray a, JsonArray b, String prefix,
                                          List<EntryDiff.FieldChange> changes) {
        if (a.size() != b.size()) {
            changes.add(new EntryDiff.FieldChange(prefix + ".length", String.valueOf(a.size()), String.valueOf(b.size())));
        }
        int maxLen = Math.max(a.size(), b.size());
        for (int i = 0; i < maxLen; i++) {
            String fieldPath = prefix + "[" + i + "]";
            if (i >= a.size()) {
                changes.add(new EntryDiff.FieldChange(fieldPath, "<absent>", elementToString(b.get(i))));
            } else if (i >= b.size()) {
                changes.add(new EntryDiff.FieldChange(fieldPath, elementToString(a.get(i)), "<absent>"));
            } else {
                JsonElement valA = a.get(i);
                JsonElement valB = b.get(i);
                if (valA.isJsonObject() && valB.isJsonObject()) {
                    compareJsonObjects(valA.getAsJsonObject(), valB.getAsJsonObject(), fieldPath, changes);
                } else if (valA.isJsonArray() && valB.isJsonArray()) {
                    compareJsonArrays(valA.getAsJsonArray(), valB.getAsJsonArray(), fieldPath, changes);
                } else if (!valA.equals(valB)) {
                    changes.add(new EntryDiff.FieldChange(fieldPath, elementToString(valA), elementToString(valB)));
                }
            }
        }
    }

    private static String elementToString(JsonElement element) {
        if (element == null) return "<null>";
        if (element.isJsonPrimitive()) return element.getAsString();
        return element.toString();
    }

    private static String extractResourceId(String path) {
        // datasets/registries/items/by_mod/minecraft/diamond_sword.json -> minecraft:diamond_sword
        String[] parts = path.split("/");
        if (parts.length >= 2) {
            String filename = parts[parts.length - 1].replace(".json", "");
            String namespace = parts[parts.length - 2];
            return namespace + ":" + filename;
        }
        return path;
    }

    private static String extractDataset(String path) {
        // datasets/registries/items/by_mod/... -> registries/items
        if (path.startsWith("datasets/")) {
            String afterDatasets = path.substring("datasets/".length());
            // Find the organizational directory (by_mod, categorized, by_type, etc.)
            String[] parts = afterDatasets.split("/");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].equals("by_mod") || parts[i].equals("categorized")
                        || parts[i].equals("by_type") || parts[i].equals("by_output")
                        || parts[i].equals("by_namespace") || parts[i].equals("by_path")
                        || parts[i].equals("by_profession") || parts[i].equals("uncategorized")) {
                    return String.join("/", Arrays.copyOfRange(parts, 0, i));
                }
            }
            // Fallback: use first two parts
            if (parts.length >= 2) return parts[0] + "/" + parts[1];
            if (parts.length >= 1) return parts[0];
        }
        return "unknown";
    }

    private static Map<String, DiffReport.DatasetSummary> computeDatasetSummaries(
            List<String> added, List<String> removed, List<EntryDiff> changed) {
        Map<String, int[]> counts = new LinkedHashMap<>(); // [added, removed, changed]

        for (String path : added) {
            String ds = extractDataset(path);
            counts.computeIfAbsent(ds, k -> new int[3])[0]++;
        }
        for (String path : removed) {
            String ds = extractDataset(path);
            counts.computeIfAbsent(ds, k -> new int[3])[1]++;
        }
        for (EntryDiff diff : changed) {
            String ds = diff.dataset();
            counts.computeIfAbsent(ds, k -> new int[3])[2]++;
        }

        Map<String, DiffReport.DatasetSummary> result = new LinkedHashMap<>();
        counts.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> result.put(e.getKey(), new DiffReport.DatasetSummary(e.getValue()[0], e.getValue()[1], e.getValue()[2])));
        return result;
    }
}
