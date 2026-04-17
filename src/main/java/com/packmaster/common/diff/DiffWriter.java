package com.packmaster.common.diff;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.StableJson;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Writes a DiffReport to a structured JSON file.
 */
public final class DiffWriter {

    private DiffWriter() {}

    public static void write(DiffReport report, Path outputPath, boolean pretty) throws IOException {
        JsonObject json = new JsonObject();

        // Run metadata
        JsonObject runA = new JsonObject();
        runA.addProperty("run_id", report.getRunIdA());
        runA.addProperty("timestamp", report.getTimestampA());
        json.add("run_a", runA);

        JsonObject runB = new JsonObject();
        runB.addProperty("run_id", report.getRunIdB());
        runB.addProperty("timestamp", report.getTimestampB());
        json.add("run_b", runB);

        // Summary
        JsonObject summary = new JsonObject();
        summary.addProperty("added", report.getAdded().size());
        summary.addProperty("removed", report.getRemoved().size());
        summary.addProperty("changed", report.getChanged().size());
        summary.addProperty("unchanged", report.getUnchangedCount());
        json.add("summary", summary);

        // Per-dataset breakdown
        JsonObject datasets = new JsonObject();
        for (var entry : report.getDatasetSummaries().entrySet()) {
            JsonObject ds = new JsonObject();
            ds.addProperty("added", entry.getValue().added());
            ds.addProperty("removed", entry.getValue().removed());
            ds.addProperty("changed", entry.getValue().changed());
            datasets.add(entry.getKey(), ds);
        }
        json.add("datasets", datasets);

        // Added entries
        JsonArray addedArr = new JsonArray();
        report.getAdded().forEach(addedArr::add);
        json.add("added", addedArr);

        // Removed entries
        JsonArray removedArr = new JsonArray();
        report.getRemoved().forEach(removedArr::add);
        json.add("removed", removedArr);

        // Changed entries with field-level diffs
        JsonArray changedArr = new JsonArray();
        for (EntryDiff diff : report.getChanged()) {
            JsonObject diffObj = new JsonObject();
            diffObj.addProperty("id", diff.resourceId());
            diffObj.addProperty("dataset", diff.dataset());
            diffObj.addProperty("file_path", diff.filePath());

            JsonArray fieldsArr = new JsonArray();
            for (EntryDiff.FieldChange fc : diff.changes()) {
                JsonObject fcObj = new JsonObject();
                fcObj.addProperty("path", fc.fieldPath());
                fcObj.addProperty("old", fc.oldValue());
                fcObj.addProperty("new", fc.newValue());
                fieldsArr.add(fcObj);
            }
            diffObj.add("fields", fieldsArr);
            changedArr.add(diffObj);
        }
        json.add("changed", changedArr);

        AtomicFileWriter.write(outputPath, StableJson.toStableJson(json, pretty));
    }
}
