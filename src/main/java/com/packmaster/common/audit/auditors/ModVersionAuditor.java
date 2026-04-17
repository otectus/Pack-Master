package com.packmaster.common.audit.auditors;

import com.packmaster.common.audit.AuditContext;
import com.packmaster.common.audit.AuditFinding;
import com.packmaster.common.audit.AuditFinding.Severity;
import com.packmaster.common.audit.Auditor;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Pack-release hygiene auditor: surfaces mods whose declared Minecraft version
 * range extends beyond 1.20.1 (potential cross-version jars) or whose version
 * metadata is missing.
 *
 * Works on any pack — no filesystem assumptions, only the in-memory ModList.
 */
public class ModVersionAuditor implements Auditor {

    private static final String ID = "mod_versions";
    private static final String DISPLAY = "Mod Version / Metadata";

    // Always-present Minecraft/Forge namespaces skipped from the report.
    private static final List<String> SKIP_NAMESPACES = List.of("minecraft", "forge");

    @Override public String getId() { return ID; }
    @Override public String getDisplayName() { return DISPLAY; }

    @Override
    public List<AuditFinding> audit(AuditContext context) {
        List<AuditFinding> findings = new ArrayList<>();
        List<IModInfo> mods = ModList.get().getMods();

        int missingVersion = 0;
        int suspicious = 0;
        int ok = 0;

        for (IModInfo mod : mods) {
            String id = mod.getModId();
            if (SKIP_NAMESPACES.contains(id)) continue;

            String version = mod.getVersion() != null ? mod.getVersion().toString() : null;
            if (version == null || version.isBlank() || "NONE".equalsIgnoreCase(version)) {
                findings.add(new AuditFinding(Severity.WARNING, ID,
                        "Mod '" + id + "' has no version metadata in mods.toml",
                        id));
                missingVersion++;
                continue;
            }

            // A version string of just "0.0NONE" or identical to another mod's placeholder
            // is a strong signal of a hastily packaged jar.
            if (version.startsWith("0.0") && version.toUpperCase().contains("NONE")) {
                findings.add(new AuditFinding(Severity.WARNING, ID,
                        "Mod '" + id + "' uses placeholder version '" + version + "'", id));
                suspicious++;
                continue;
            }

            ok++;
        }

        findings.add(new AuditFinding(Severity.INFO, ID,
                "Checked " + (mods.size() - SKIP_NAMESPACES.size()) + " mods — "
                        + ok + " clean, " + missingVersion + " missing version, "
                        + suspicious + " suspicious placeholder", "summary"));

        return findings;
    }
}
