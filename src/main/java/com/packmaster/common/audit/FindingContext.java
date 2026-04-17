package com.packmaster.common.audit;

import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Structured context for an audit finding. Enables programmatic consumption
 * of finding details (file path, item ID, expected/actual values) beyond
 * a plain text description.
 */
public class FindingContext {

    private final String raw;
    private final String filePath;
    private final Integer lineNumber;
    private final String itemId;
    private final String expected;
    private final String actual;
    private final Map<String, String> extra;

    private FindingContext(Builder builder) {
        this.raw = builder.raw;
        this.filePath = builder.filePath;
        this.lineNumber = builder.lineNumber;
        this.itemId = builder.itemId;
        this.expected = builder.expected;
        this.actual = builder.actual;
        this.extra = builder.extra.isEmpty()
            ? Collections.emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<>(builder.extra));
    }

    /** Wraps a plain string for backward compatibility. */
    public static FindingContext of(String raw) {
        return new Builder().raw(raw).build();
    }

    /** Shortcut for a finding tied to a specific file. */
    public static FindingContext file(String filePath) {
        return new Builder().raw(filePath).filePath(filePath).build();
    }

    /** Shortcut for a finding tied to a file and item. */
    public static FindingContext item(String filePath, String itemId) {
        return new Builder().raw(filePath).filePath(filePath).itemId(itemId).build();
    }

    public static Builder builder() { return new Builder(); }

    public String getRaw() { return raw; }
    public String getFilePath() { return filePath; }
    public Integer getLineNumber() { return lineNumber; }
    public String getItemId() { return itemId; }
    public String getExpected() { return expected; }
    public String getActual() { return actual; }
    public Map<String, String> getExtra() { return extra; }

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("raw", raw != null ? raw : "");
        if (filePath != null) obj.addProperty("file_path", filePath);
        if (lineNumber != null) obj.addProperty("line_number", lineNumber);
        if (itemId != null) obj.addProperty("item_id", itemId);
        if (expected != null) obj.addProperty("expected", expected);
        if (actual != null) obj.addProperty("actual", actual);
        if (!extra.isEmpty()) {
            JsonObject extraObj = new JsonObject();
            extra.forEach(extraObj::addProperty);
            obj.add("extra", extraObj);
        }
        return obj;
    }

    public static class Builder {
        private String raw;
        private String filePath;
        private Integer lineNumber;
        private String itemId;
        private String expected;
        private String actual;
        private final Map<String, String> extra = new LinkedHashMap<>();

        public Builder raw(String raw) { this.raw = raw; return this; }
        public Builder filePath(String filePath) { this.filePath = filePath; return this; }
        public Builder lineNumber(int lineNumber) { this.lineNumber = lineNumber; return this; }
        public Builder itemId(String itemId) { this.itemId = itemId; return this; }
        public Builder expected(String expected) { this.expected = expected; return this; }
        public Builder actual(String actual) { this.actual = actual; return this; }
        public Builder extra(String key, String value) { this.extra.put(key, value); return this; }

        public FindingContext build() {
            return new FindingContext(this);
        }
    }
}
