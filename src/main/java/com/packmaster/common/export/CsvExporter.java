package com.packmaster.common.export;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.packmaster.PackMaster;
import com.packmaster.common.io.AtomicFileWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Exports dataset index entries to CSV format.
 */
public class CsvExporter {

    /**
     * Export a dataset's index.json entries to CSV.
     *
     * @param datasetDir  The dataset output directory containing index.json
     * @param outputPath  Where to write the CSV file
     * @param delimiter   "," for CSV, "\t" for TSV
     */
    public static int export(Path datasetDir, Path outputPath, String delimiter) throws IOException {
        Path indexPath = datasetDir.resolve("index.json");
        if (!Files.exists(indexPath)) {
            throw new IOException("No index.json found in " + datasetDir);
        }

        String content = Files.readString(indexPath);
        JsonObject index = JsonParser.parseString(content).getAsJsonObject();

        if (!index.has("entries") || !index.get("entries").isJsonArray()) {
            throw new IOException("index.json has no entries array");
        }

        var entries = index.getAsJsonArray("entries");
        if (entries.isEmpty()) {
            AtomicFileWriter.write(outputPath, "# No entries\n");
            return 0;
        }

        // Collect all column names from all entries
        LinkedHashSet<String> columns = new LinkedHashSet<>();
        for (var entry : entries) {
            if (entry.isJsonObject()) {
                columns.addAll(entry.getAsJsonObject().keySet());
            }
        }

        // Write header (escape delimiter / quote / newline in column names too)
        StringBuilder sb = new StringBuilder();
        List<String> escapedCols = new ArrayList<>(columns.size());
        for (String col : columns) {
            escapedCols.add(csvEscape(col, delimiter));
        }
        sb.append(String.join(delimiter, escapedCols)).append("\n");

        // Write rows
        for (var entry : entries) {
            if (!entry.isJsonObject()) continue;
            JsonObject obj = entry.getAsJsonObject();
            List<String> values = new ArrayList<>();
            for (String col : columns) {
                JsonElement val = obj.get(col);
                if (val == null || val.isJsonNull()) {
                    values.add("");
                } else if (val.isJsonPrimitive()) {
                    values.add(csvEscape(val.getAsString(), delimiter));
                } else {
                    // Complex value - serialize as JSON string
                    values.add("\"" + val.toString().replace("\"", "\"\"") + "\"");
                }
            }
            sb.append(String.join(delimiter, values)).append("\n");
        }

        AtomicFileWriter.write(outputPath, sb.toString());
        return entries.size();
    }

    private static String csvEscape(String s, String delimiter) {
        if (s == null) return "";
        if (s.contains(delimiter) || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
