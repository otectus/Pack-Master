# Pack Master Development Plan

Current version: 1.0.0
88 Java source files, 11,033 lines of code
Minecraft 1.20.1 / Forge 47.3.0 / Java 17

---

## Current State

Pack Master v1.0.0 ships with:
- 26 dataset dumpers covering the full Minecraft registry surface
- Diff engine with field-level comparison
- Analysis queries (recipe lookup, orphan detection, mod stats, conflicts, tag membership)
- Cross-dataset search (literal, glob, regex)
- Export system (CSV, TSV, Markdown, KubeJS/CraftTweaker script generation)
- HTTP REST API (4 endpoints, localhost-only, token auth)
- Lag diagnostics (tick profiling, chunk scanning, spike monitoring)
- Pack audit engine with 6 auditors (skill gates, treasure bags, armor sets, item tags, tooltip sync, legacy content)
- Full command tree under `/pm` with tab-completion

---

## v1.1 — Audit System Hardening

The audit engine was recently added and needs configuration integration, selective execution, and richer output before it is release-ready.

### Audit config section in PackMasterConfig

Add a new `audit` section to `packmaster.toml`:

```
[audit]
  audit_on_world_load = false        # Run full audit automatically on world load
  enabled_auditors = [               # Auditors to run (remove entry to disable)
    "skill_gates",
    "treasure_bags",
    "armor_sets",
    "item_tags",
    "tooltip_sync",
    "legacy_content"
  ]
```

**Files:** `PackMasterConfig.java`, `AuditCommands.java`

### Selective auditor execution via command

Extend `/pm audit run` to accept an optional auditor ID:

```
/pm audit run                      # Run all enabled auditors
/pm audit run skill_gates          # Run only the skill gate auditor
/pm audit run armor_sets item_tags # Run multiple specific auditors
```

**Files:** `AuditCommands.java`

### Audit report diff

Compare two audit reports to show what changed between runs. Track whether issues were fixed, introduced, or persist.

```
/pm audit diff                     # Compare latest two audit reports
/pm audit diff <runA> <runB>       # Compare specific audit runs
```

**Files:** new `AuditDiffEngine.java`, `AuditCommands.java`

### Audit report in dump output

When `/pm dump all` runs, optionally attach the audit report to the dump output alongside `manifest.json`, `checksums.json`, etc.

Add config option: `include_audit_in_dumps = true`

**Files:** `DumpRunner.java`, `PackMasterConfig.java`

### Structured audit finding context

Enrich `AuditFinding` with optional structured context (file path, line number, item ID, expected vs actual values) instead of a single `String context` field. This enables programmatic consumption of findings.

**Files:** `AuditFinding.java`, all auditors

---

## v1.2 — Progression Validation

The Runecraft pack maintains progression gates across RunicSkills, KubeJS recipes, KubeJS loot modifiers, and KubeJS tooltips. These are currently hand-maintained in parallel. Pack Master should validate their consistency.

### Recipe gate auditor

New auditor that reads `kubejs/server_scripts/recipe_gating.js` and validates:
- Every item ID in shaped/shapeless recipe definitions exists in `ForgeRegistries.ITEMS`
- Every removed recipe ID (`event.remove({ id: '...' })`) matches an actual registered recipe
- Cross-references gated items with the progression tier data (if a progression registry exists)

Uses regex extraction from JS, same pattern as `TooltipSyncAuditor`.

**Files:** new `RecipeGateAuditor.java`

### Loot exclusion auditor

New auditor that reads `kubejs/server_scripts/loot_modifiers.js` and validates:
- Every structure loot table ID in `genericStructures` and `overworldStructures` arrays is valid
- Every item ID in `apexItems` and other removal lists exists in `ForgeRegistries.ITEMS`
- Flags structures that were removed from vanilla or renamed by mods

**Files:** new `LootExclusionAuditor.java`

### Progression chain auditor

New auditor that cross-references all progression sources to verify the chain is internally consistent:
- Every item in `tooltips.js` tier labels (T2/T3/T4) should appear in the loot exclusion lists if it's T3+
- Every item gated in `recipe_gating.js` should have a tooltip tier label
- Every skill-locked item in `lockItems.json5` that also appears in `tooltips.js` should have matching requirements (extends `TooltipSyncAuditor`)

**Files:** new `ProgressionChainAuditor.java`

---

## v1.3 — Config Sanitization

Validate pack-authored config files from other mods before they cause silent failures at world load.

### Structure config validator

Read and validate:
- `config/structureessentials.json` — dimension whitelist/blacklist entries, structure IDs
- `config/respawningstructures.json` — dimension blacklist, respawnable structure list

Check all dimension and structure IDs against the live server registries. Report entries that reference dimensions or structures that don't exist.

Initial mode: dry-run only (report, never modify).

```
/pm audit run structure_configs
```

**Files:** new `StructureConfigAuditor.java`

### Race config validator

Read and validate Runic Races data:
- Origin JSON files: verify each `powers[]` reference points to an existing power JSON
- Power JSON files: verify effect IDs and attribute IDs are registered
- Icon items: verify item IDs in origin display config exist in `ForgeRegistries.ITEMS`

```
/pm audit run race_configs
```

**Files:** new `RaceConfigAuditor.java`

### General config file scanner

Scan all JSON and TOML files under `config/` for item ID references and validate them against `ForgeRegistries.ITEMS`. This catches stale references from mod updates across any config file without needing a dedicated auditor per mod.

Uses heuristic detection: any string matching the `namespace:path` pattern found in a config file is checked.

```
/pm audit run config_scanner
```

**Files:** new `ConfigScannerAuditor.java`

---

## v1.4 — Version & Compatibility Audit

Surface cross-version mods, stale metadata, and missing expected dependencies in a single report usable as a pack release checklist.

### Mod version audit

Scan all mod jars in the `mods/` directory:
- Read each `META-INF/mods.toml` to extract modId, version, loaderVersion, and Minecraft version dependency
- Flag mods declaring compatibility outside `[1.20.1,1.21)` (cross-version risk)
- Flag mods with `loaderVersion` requirements that don't match the installed Forge version
- Report mods with no `mods.toml` (likely coremod or library jars)

```
/pm audit run mod_versions
```

Output: `packmaster_dumps/audit/version-audit.json` and `version-audit.md`

**Files:** new `ModVersionAuditor.java`

### Expected companion checker

Define a list of expected companion mods for the pack. When any are missing, flag them with their purpose.

Configuration in `packmaster.toml`:

```
[audit]
  expected_companions = [
    "runicskills:Skill-gated item locks",
    "kubejs:Recipe gating and tooltip integration",
    "ars_nouveau:Archmage spell book progression",
    "irons_spellbooks:Legendary spell book progression",
    "apotheosis:Material tier chain",
    "iceandfire:Dragonsteel progression"
  ]
```

At audit time, check `ModList` for each and report missing companions.

**Files:** new `CompanionAuditor.java`, `PackMasterConfig.java`

### Pack release checklist export

Combine all audit results (content validation, version audit, companion check) into a single markdown checklist suitable for review before publishing a pack update.

```
/pm export checklist
```

Output: `packmaster_dumps/release-checklist.md`

**Files:** new `ChecklistExporter.java`, `ExportCommands.java`

---

## v1.5 — Progression Registry

Single source of truth for item gate metadata. Eliminates the most dangerous duplication in pack maintenance: the same gate requirements maintained in parallel across RunicSkills, KubeJS tooltips, KubeJS loot modifiers, and KubeJS tags.

### Progression registry file

A JSON registry (`progression-registry.json`) in the game directory that is the canonical definition of all item progression data:

```json
{
  "schemaVersion": 1,
  "groups": {
    "shulker_boxes": {
      "items": ["minecraft:shulker_box", "minecraft:white_shulker_box", ...],
      "skills": [{"skill": "Magic", "level": 12}],
      "tier": null,
      "lootExclusion": null
    }
  },
  "entries": [
    {
      "item": "minecraft:anvil",
      "skills": [{"skill": "Building", "level": 5}],
      "tier": null,
      "lootExclusion": null
    },
    {
      "item": "iceandfire:dragonsteel_fire_ingot",
      "skills": [],
      "tier": "T4",
      "lootExclusion": {"flag": "apex"}
    }
  ],
  "lootExclusionSets": {
    "apex": ["minecraft:chests/simple_dungeon", ...],
    "netherite_reduction": ["minecraft:chests/simple_dungeon", ...]
  }
}
```

### Registry loader and validator

Load the registry at startup or on command. Validate all item IDs, skill names, level ranges. Cross-reference against the live game state.

```
/pm progression validate           # Validate the registry
/pm progression stats              # Show entry counts, tier distribution
```

**Files:** new `progression/` package: `ProgressionRegistry.java`, `ProgressionEntry.java`, `SkillRequirement.java`, `ProgressionGroup.java`, `LootExclusionSet.java`, `ProgressionValidator.java`

### Export generators

Generate pack-consumable output from the registry:

```
/pm progression export lockitems   # Generate runicskills.lockItems.json5
/pm progression export tooltips    # Generate kubejs-tooltip-data.json
/pm progression export loot        # Generate kubejs-loot-exclusions.json
/pm progression export all         # Generate all outputs
```

KubeJS scripts are simplified to read from these generated JSON files instead of maintaining inline lists. KubeJS remains the execution boundary — Pack Master generates the data, KubeJS consumes it.

**Files:** new `ProgressionExporter.java`, new `ProgressionCommands.java`

### Migration helper

One-time command to bootstrap `progression-registry.json` from existing pack files:

```
/pm progression import             # Extract from lockItems + tooltips + loot_modifiers
```

Reads `runicskills.lockItems.json5`, `tooltips.js`, and `loot_modifiers.js`, merges all entries into a single registry, and writes the initial file. Manual review expected before adoption.

**Files:** new `ProgressionImporter.java`

---

## v1.6 — Enhanced Diff & Reporting

### Semantic diff for progression changes

When comparing dump runs, detect progression-relevant changes: new items added to a mod, recipes removed, loot tables modified. Flag changes that might break progression gates.

```
/pm diff latest --progression      # Show only progression-impacting changes
```

**Files:** `DiffEngine.java`, `DiffCommands.java`

### HTML report export

Generate a self-contained HTML report (single file, no external dependencies) with:
- Sortable/filterable tables for audit findings
- Collapsible sections per auditor
- Color-coded severity indicators
- Summary dashboard with charts (inline SVG)

```
/pm export html                    # Generate HTML report
```

**Files:** new `HtmlReporter.java`, `ExportCommands.java`

### Scheduled audit runs

Auto-run audits on a configurable schedule (e.g., every N minutes of server uptime or on every world save). Write results to disk without chat spam.

```
[audit]
  auto_run_interval_minutes = 0    # 0 = disabled, >0 = run every N minutes
```

**Files:** `ServerLifecycleHandler.java` or `TickEventHandler.java`, `PackMasterConfig.java`

---

## v2.0 — API & Integration

### Extended HTTP API

New endpoints for programmatic access to audit and analysis data:

```
GET /api/v1/audit/latest           # Latest audit report as JSON
GET /api/v1/audit/findings?severity=ERROR  # Filtered findings
GET /api/v1/analyze/orphans        # Orphan items as JSON
GET /api/v1/analyze/mod-stats      # Mod statistics as JSON
GET /api/v1/progression/validate   # Progression validation results
POST /api/v1/dump                  # Trigger a dump run
```

**Files:** `PackMasterHttpServer.java`

### Webhook notifications

Send audit results to external services (Discord webhook, HTTP endpoint) when errors are detected.

```
[notifications]
  webhook_url = ""                 # Discord or generic webhook URL
  notify_on_errors = true          # Send notification when audit finds errors
  notify_on_dump = false           # Send notification after dump completes
```

**Files:** new `WebhookNotifier.java`, `PackMasterConfig.java`

### MCP tool server

Expose Pack Master's analysis and audit capabilities as an MCP (Model Context Protocol) tool server, allowing AI assistants to query game data, run audits, and inspect progression directly.

Tools to expose:
- `search_items` — cross-dataset item search
- `get_recipe` — recipe lookup by item
- `run_audit` — trigger audit and return findings
- `get_mod_stats` — mod content statistics
- `validate_progression` — progression registry validation

**Files:** new `mcp/` package

---

## Future Considerations

These are not scheduled but may become relevant as the pack ecosystem evolves.

### Multi-version support

Abstract the Forge-specific registry access behind an interface to support NeoForge or future Minecraft versions. The `common/` vs `forge/` package split already supports this.

### GUI overlay

In-game overlay showing audit status, active warnings, and quick access to reports. Would require client-side rendering code.

### Datapack validation

Validate custom datapacks in the `datapacks/` directory: check that all referenced item IDs, loot tables, and advancement IDs are valid. Extends the audit framework to cover datapack content.

### Performance benchmarking

Track dump execution times across runs to detect performance regressions in the mod or the pack. Store timing data in manifests (already present) and add trend analysis.

---

## Priority Order

| Priority | Version | Scope | Effort |
|----------|---------|-------|--------|
| 1 | v1.1 | Audit config, selective execution, audit diff | Small |
| 2 | v1.2 | Recipe gate, loot exclusion, progression chain auditors | Medium |
| 3 | v1.3 | Structure, race, and general config sanitization | Medium |
| 4 | v1.4 | Mod version audit, companion checker, release checklist | Medium |
| 5 | v1.5 | Progression registry, export generators, migration helper | Large |
| 6 | v1.6 | Semantic diff, HTML reports, scheduled audits | Medium |
| 7 | v2.0 | Extended API, webhooks, MCP tool server | Large |
