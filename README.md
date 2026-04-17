# Pack Master

A Minecraft Forge mod for 1.20.1 that dumps, analyzes, compares, audits, and exports game data. Designed as a swiss army knife for modpack developers.

Pack Master extracts every item, block, entity, recipe, loot table, advancement, biome, and more from your modpack into organized, query-friendly JSON. Then it lets you search across datasets, compare dump runs to track changes, analyze recipe chains and mod contributions, audit pack-authored config files for stale references, and export to CSV or scripting formats.

## Features

### Data Dumping (27 Datasets)
Dump any or all game data to structured JSON with a single command. Output is deterministic (sorted keys), atomic (crash-safe writes with `fsync` before rename), and organized by mod namespace, category, type, and more. Dumpers that touch non-thread-safe server state (recipes, loot tables, advancements, tags, biomes, worldgen) run on the server main thread; the rest run in a parallel pool.

### Comparison & Diff
Compare two dump runs to see what changed when you update a mod. Field-level diffs show exactly which properties changed on each item/block/entity.

### Analysis & Queries
Built-in queries answer common modpack development questions:
- "What recipes produce this item?"
- "Which items have no recipe?"
- "What mods contribute the most content?"
- "Which enchantments conflict?"
- "What tags does this item belong to?"

### Search
Search across all items, blocks, and entities by name or ID with glob and regex support.

### Export
Export dataset indexes to CSV/TSV for spreadsheet analysis, generate markdown summary reports, or create starter KubeJS/CraftTweaker scripts for orphan items and duplicate recipes.

### HTTP API
Optional REST API for external tool integration. Localhost-only by default with bearer token authentication.

### Lag Diagnostics
Built-in server tick profiling, chunk scanning, and lag spike monitoring (requires dev mode).

### Pack Auditing
Built-in auditors cross-check pack-authored config files and mod metadata against live game state:
- `mod_versions` — flags mods with missing or placeholder version metadata (general-purpose)
- `skill_gates`, `treasure_bags`, `armor_sets`, `item_tags`, `tooltip_sync`, `legacy_content` — pack-specific auditors that self-declare applicability and are automatically skipped on packs that don't use those config files

`/pm audit run --dry-run` runs every auditor without writing a report. `/pm audit diff` compares the last two audit runs. Cached indexes invalidate on `/reload` so analysis, search, and audit results stay accurate after datapack changes.

---

## Installation

1. Install [Minecraft Forge](https://files.minecraftforge.net/) for 1.20.1 (47.3.0+)
2. Place `packmaster-1.0.1.jar` in your `mods/` folder
3. Start the server or singleplayer world
4. Use `/pm` or `/packmaster` commands (requires OP level 2)

---

## Commands

All commands require operator permission level 2. `/pm` is a shorthand alias for `/packmaster`.

### Dumping

| Command | Description |
|---------|-------------|
| `/pm dump all` | Dump all datasets |
| `/pm dump all --dry-run` | Count entries without writing files |
| `/pm dump <dataset>` | Dump a single dataset |
| `/pm dump <dataset> --filter namespace=minecraft` | Dump with filters |
| `/pm dump <dataset> --id minecraft:diamond_sword` | Dump a single entry |
| `/pm dump <dataset> --output path/to/dir` | Custom output directory |
| `/pm list datasets` | List all available datasets |
| `/pm describe <dataset>` | Show dataset description and filters |

### Comparison

| Command | Description |
|---------|-------------|
| `/pm diff latest` | Compare the two most recent dump runs |
| `/pm diff latest --dataset registries/items` | Compare a specific dataset |
| `/pm diff <runA> <runB>` | Compare two specific runs by ID |
| `/pm diff <runA> <runB> --namespace minecraft` | Filter diff by namespace |
| `/pm runs list` | List all available dump runs |

### Analysis

| Command | Description |
|---------|-------------|
| `/pm analyze recipes-for <item_id>` | Find recipes that produce an item |
| `/pm analyze recipes-using <item_id>` | Find recipes that use an item as ingredient |
| `/pm analyze orphan-items` | Items with no recipe producing them |
| `/pm analyze orphan-items --namespace modid` | Filter by mod namespace |
| `/pm analyze orphan-entities` | Summonable entities without spawn eggs |
| `/pm analyze mod-stats` | Content contribution per mod |
| `/pm analyze mod-stats --sort items` | Sort by items/blocks/entities/recipes/total |
| `/pm analyze duplicate-recipes` | Items with multiple recipes |
| `/pm analyze enchantment-conflicts` | Incompatible enchantment pairs |
| `/pm analyze tag-membership <id> <type>` | Tags for an item/block/entity |

### Search

| Command | Description |
|---------|-------------|
| `/pm search diamond` | Search all datasets for "diamond" |
| `/pm search "minecraft:*sword"` | Glob pattern search |
| `/pm search --regex "diamond\|emerald"` | Regex search |

### Export

| Command | Description |
|---------|-------------|
| `/pm export csv <dataset>` | Export dataset index to CSV |
| `/pm export tsv <dataset>` | Export dataset index to TSV |
| `/pm export summary` | Generate markdown summary report |
| `/pm export scripts --format kubejs --query orphan-items` | Generate KubeJS script |
| `/pm export scripts --format crafttweaker --query duplicate-recipes` | Generate CraftTweaker script |

### Audit

| Command | Description |
|---------|-------------|
| `/pm audit run` | Run all enabled auditors |
| `/pm audit run <id> [<id> ...]` | Run specific auditors |
| `/pm audit run --dry-run` | Run auditors but skip writing the report |
| `/pm audit list` | Show auditor registry with enabled/disabled status |
| `/pm audit diff` | Compare the last two audit reports |
| `/pm audit diff <runA> <runB>` | Compare two specific audit runs |

---

## Datasets

### Registries (5)
| Dataset | Description |
|---------|-------------|
| `registries/items` | All items with display name, stack size, durability, rarity, attribute modifiers, tier info, armor stats. Categorized (weapon, armor, tool, food, etc.) |
| `registries/blocks` | All blocks with hardness, blast resistance, light emission, state properties. Categorized (ore, stone, wood, plant, etc.) |
| `registries/entities` | All entity types with default attributes, loot table, dimensions, tracking range, tags. Categorized (hostile, passive, water, etc.) |
| `mobs` | Mob-specific subset with spawn egg mapping, boss detection, tags |
| `registries/fluids` | All fluids with temperature, density, viscosity, bucket item, block |

### Tags (3)
| Dataset | Description |
|---------|-------------|
| `tags/items` | All item tags with member lists |
| `tags/blocks` | All block tags with member lists |
| `tags/entities` | All entity type tags with member lists |

### Recipes & Loot (2)
| Dataset | Description |
|---------|-------------|
| `recipes` | All recipes with result item, ingredients, shaped patterns, cooking time, smithing details. Organized by type, mod, and output item |
| `loot_tables` | All loot tables with full pool/entry/condition/function data. Organized by namespace and path |

### Enchantments & Effects (3)
| Dataset | Description |
|---------|-------------|
| `enchantments` | All enchantments with levels, rarity, incompatibilities. Categorized by type |
| `mob_effects` | All status effects with attribute modifiers, color, category |
| `attributes` | All entity attributes with default/min/max values |

### World (3)
| Dataset | Description |
|---------|-------------|
| `biomes` | All biomes with climate, visual effects (colors, particles, sounds), mob spawn tables, raw codec data |
| `dimensions` | All dimensions with type properties (height, skylight, etc.) |
| `advancements` | All advancements with criteria triggers/conditions, rewards (XP, loot, recipes), display icons, requirements |

### Worldgen (3)
| Dataset | Description |
|---------|-------------|
| `worldgen/configured_features` | Configured features (codec-serialized) |
| `worldgen/placed_features` | Placed features (codec-serialized) |
| `worldgen/structures` | Structures (codec-serialized) |

### Other (7)
| Dataset | Description |
|---------|-------------|
| `sounds` | All sound events with inferred categories, subtitle keys. Categorized (entity, block, music, etc.) |
| `villager_trades` | Trades by profession and level with costs, results, XP |
| `spawn_eggs` | Spawn egg to entity type mapping |
| `game_rules` | All game rules with current values |
| `brewing_recipes` | Vanilla potion mixes and container mixes |
| `creative_tabs` | Creative mode tabs with item lists |
| `data_packs` | Loaded data packs with order and metadata |

### Data-Driven Registries (5)
| Dataset | Description |
|---------|-------------|
| `damage_types` | All damage types (1.20+ data-driven) |
| `trim_patterns` | Armor trim patterns with templates |
| `trim_materials` | Armor trim materials with ingredients |
| `painting_variants` | Painting variants with dimensions |
| `chat_types` | Chat type decoration/narration/style (1.20+ data-driven) |

---

## Output Structure

```
packmaster_dumps/
  <pack_id>/                        # Hash of modlist + versions
    <run_id>/                       # Timestamp-based run ID
      manifest.json                 # Pack metadata, timing, dataset results
      index.json                    # Top-level summary with dataset pointers
      checksums.json                # SHA-256 hashes for all files (for diffing)
      modlist.json                  # Complete installed mod list
      README.txt                    # Human-readable explanation
      datasets/
        registries/items/
          by_mod/<namespace>/<path>.json
          categorized/<category>/<namespace>/<path>.json
          index.json
        recipes/
          by_type/<type>/<namespace>/<path>.json
          by_mod/<namespace>/<path>.json
          by_output/<item_ns>/<item_path>/<recipe>.json
          index.json
        ...
    diff_<runA>_vs_<runB>.json      # Diff reports
    summary.md                      # Markdown summary (from /pm export summary)
```

---

## Configuration

All settings are in `packmaster.toml` (generated in your config directory on first run).

### General
| Setting | Default | Description |
|---------|---------|-------------|
| `output_root` | `packmaster_dumps` | Output directory relative to game dir |
| `pretty_json` | `true` | Pretty-print JSON output |
| `include_indexes` | `true` | Generate per-dataset index.json |
| `include_checksums` | `true` | Generate checksums.json for diffing |
| `max_parallelism` | CPU/2 | Max threads for parallel dumps (1-64). Dumpers marked main-thread-only always run sequentially on the server thread regardless of this setting |
| `dump_on_world_load` | `false` | Auto-dump when world loads |

### Audit
| Setting | Default | Description |
|---------|---------|-------------|
| `audit_on_world_load` | `false` | Auto-run audit when world loads |
| `enabled_auditors` | `[skill_gates, treasure_bags, armor_sets, item_tags, tooltip_sync, legacy_content, mod_versions]` | Auditors to run (remove entries to disable individually) |
| `include_audit_in_dumps` | `true` | Attach audit report to `/pm dump all` output |

### HTTP API
| Setting | Default | Description |
|---------|---------|-------------|
| `allow_http_api` | `false` | Enable REST API |
| `localhost_only` | `true` | Restrict to localhost connections |
| `token_required` | `true` | Require bearer token auth |

When the HTTP API is enabled, a random auth token is generated and logged on server start.

### HTTP API Endpoints

| Endpoint | Method | Description |
|----------|--------|-------------|
| `/api/v1/status` | GET | Server status and mod info |
| `/api/v1/datasets` | GET | List all datasets |
| `/api/v1/runs` | GET | List dump runs |
| `/api/v1/search?q=<query>` | GET | Search across datasets |

---

## Filter Syntax

Filters can be applied to dump commands using `--filter`:

```
/pm dump registries/items --filter namespace=minecraft
/pm dump registries/items --filter category=weapon
/pm dump registries/items --filter path_contains=diamond
/pm dump registries/items --filter namespace=minecraft,category=tool
```

Supported filter keys vary by dataset (use `/pm describe <dataset>` to check).

---

## Requirements

- Minecraft 1.20.1
- Forge 47.3.0+
- Java 17
- Server-side (works in singleplayer and dedicated servers)

## License

MIT
