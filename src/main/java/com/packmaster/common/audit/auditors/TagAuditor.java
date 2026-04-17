package com.packmaster.common.audit.auditors;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.packmaster.common.audit.AuditContext;
import com.packmaster.common.audit.AuditFinding;
import com.packmaster.common.audit.AuditFinding.Severity;
import com.packmaster.common.audit.Auditor;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class TagAuditor implements Auditor {

    private static final String ID = "item_tags";
    private static final String DISPLAY = "KubeJS Item Tags";
    private static final String TAG_DIR = "kubejs/data/kubejs/tags/items";
    private static final Gson GSON = new Gson();

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }

    @Override
    public boolean isApplicable(AuditContext context) {
        return Files.isDirectory(context.getGameDir().resolve(TAG_DIR));
    }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        List<AuditFinding> findings = new ArrayList<>();
        Path dir = context.getGameDir().resolve(TAG_DIR);

        if (!Files.isDirectory(dir)) {
            findings.add(new AuditFinding(Severity.INFO, ID,
                "KubeJS tags directory not found, skipping", TAG_DIR));
            return findings;
        }

        int fileCount = 0, invalidItems = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.json")) {
            for (Path file : stream) {
                fileCount++;
                String fileName = file.getFileName().toString();
                try {
                    TagFile tag = GSON.fromJson(Files.readString(file), TagFile.class);
                    if (tag.values == null) continue;
                    for (String value : tag.values) {
                        if (value == null || value.isBlank() || value.startsWith("#")) continue;
                        if (!context.isValidItem(value)) {
                            findings.add(new AuditFinding(Severity.ERROR, ID,
                                "Tag '" + fileName + "' references unregistered item '" + value + "'",
                                TAG_DIR + "/" + fileName));
                            invalidItems++;
                        }
                    }
                } catch (JsonSyntaxException | IOException e) {
                    findings.add(new AuditFinding(Severity.ERROR, ID,
                        "Failed to process " + fileName + ": " + e.getMessage(), TAG_DIR));
                }
            }
        } catch (IOException e) {
            findings.add(new AuditFinding(Severity.ERROR, ID,
                "Failed to scan directory: " + e.getMessage(), TAG_DIR));
        }

        findings.add(new AuditFinding(Severity.INFO, ID,
            "Audited " + fileCount + " tag files, " + invalidItems + " invalid items", TAG_DIR));
        return findings;
    }

    private static class TagFile { boolean replace; List<String> values; }
}
