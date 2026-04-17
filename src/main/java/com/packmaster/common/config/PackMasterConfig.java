package com.packmaster.common.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

public class PackMasterConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.ConfigValue<String> OUTPUT_ROOT;
    public static final ForgeConfigSpec.BooleanValue PRETTY_JSON;
    public static final ForgeConfigSpec.BooleanValue INCLUDE_INDEXES;
    public static final ForgeConfigSpec.BooleanValue INCLUDE_CHECKSUMS;
    public static final ForgeConfigSpec.IntValue MAX_PARALLELISM;
    public static final ForgeConfigSpec.BooleanValue DUMP_ON_WORLD_LOAD;
    public static final ForgeConfigSpec.BooleanValue LOCALHOST_ONLY;
    public static final ForgeConfigSpec.BooleanValue ALLOW_HTTP_API;
    public static final ForgeConfigSpec.BooleanValue TOKEN_REQUIRED;

    // Lag diagnostics
    public static final ForgeConfigSpec.BooleanValue DEV_MODE;
    public static final ForgeConfigSpec.BooleanValue ALLOW_LAG_COMMANDS;
    public static final ForgeConfigSpec.IntValue REQUIRE_OP_LEVEL;
    public static final ForgeConfigSpec.IntValue LAG_REPORT_DEFAULT_DURATION_SECONDS;
    public static final ForgeConfigSpec.IntValue LAG_REPORT_MAX_DURATION_SECONDS;
    public static final ForgeConfigSpec.IntValue LAG_REPORT_DEFAULT_TOP_N;
    public static final ForgeConfigSpec.IntValue LAG_REPORT_MAX_TOP_N;
    public static final ForgeConfigSpec.IntValue LAG_CHUNK_SCAN_DEFAULT_RADIUS;
    public static final ForgeConfigSpec.IntValue LAG_CHUNK_SCAN_MAX_RADIUS;
    public static final ForgeConfigSpec.IntValue LAG_WATCH_DEFAULT_DURATION_SECONDS;
    public static final ForgeConfigSpec.IntValue LAG_WATCH_MAX_DURATION_SECONDS;
    public static final ForgeConfigSpec.IntValue LAG_WATCH_DEFAULT_THRESHOLD_MS;
    public static final ForgeConfigSpec.IntValue LAG_WATCH_MIN_THRESHOLD_MS;
    public static final ForgeConfigSpec.IntValue LAG_RING_BUFFER_SIZE_TICKS;
    public static final ForgeConfigSpec.IntValue LAG_SNAPSHOT_MAX_TYPES;

    // Audit system
    public static final ForgeConfigSpec.BooleanValue AUDIT_ON_WORLD_LOAD;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ENABLED_AUDITORS;
    public static final ForgeConfigSpec.BooleanValue INCLUDE_AUDIT_IN_DUMPS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Pack Master Configuration").push("general");

        OUTPUT_ROOT = builder
                .comment("Root directory for dump output, relative to game directory")
                .define("output_root", "packmaster_dumps");

        PRETTY_JSON = builder
                .comment("Pretty-print JSON output")
                .define("pretty_json", true);

        INCLUDE_INDEXES = builder
                .comment("Generate index.json files for each dataset")
                .define("include_indexes", true);

        INCLUDE_CHECKSUMS = builder
                .comment("Generate checksums.json for quick diffing")
                .define("include_checksums", true);

        MAX_PARALLELISM = builder
                .comment("Maximum threads for parallel dump operations")
                .defineInRange("max_parallelism",
                        Math.max(1, Runtime.getRuntime().availableProcessors() / 2),
                        1, 64);

        DUMP_ON_WORLD_LOAD = builder
                .comment("Automatically dump all data when a world loads")
                .define("dump_on_world_load", false);

        builder.pop();

        builder.comment("Security settings for HTTP API (Phase 3)").push("security");

        LOCALHOST_ONLY = builder
                .comment("Only allow HTTP connections from localhost")
                .define("localhost_only", true);

        ALLOW_HTTP_API = builder
                .comment("Enable HTTP API for serving dumps")
                .define("allow_http_api", false);

        TOKEN_REQUIRED = builder
                .comment("Require authentication token for HTTP API")
                .define("token_required", true);

        builder.pop();

        builder.comment("Lag diagnostics settings (requires dev_mode + allow_lag_commands)").push("lag_diagnostics");

        DEV_MODE = builder
                .comment("Enable developer mode (required for lag diagnostics)")
                .define("dev_mode", false);

        ALLOW_LAG_COMMANDS = builder
                .comment("Allow lag diagnostic commands (requires dev_mode)")
                .define("allow_lag_commands", false);

        REQUIRE_OP_LEVEL = builder
                .comment("Minimum operator permission level for lag commands")
                .defineInRange("require_op_level", 2, 0, 4);

        LAG_REPORT_DEFAULT_DURATION_SECONDS = builder
                .comment("Default duration in seconds for lag report")
                .defineInRange("lag_report_default_duration_seconds", 10, 1, 300);

        LAG_REPORT_MAX_DURATION_SECONDS = builder
                .comment("Maximum allowed duration in seconds for lag report")
                .defineInRange("lag_report_max_duration_seconds", 60, 1, 600);

        LAG_REPORT_DEFAULT_TOP_N = builder
                .comment("Default top-N entity/BE types shown in lag report")
                .defineInRange("lag_report_default_top_n", 10, 1, 200);

        LAG_REPORT_MAX_TOP_N = builder
                .comment("Maximum allowed top-N for lag report")
                .defineInRange("lag_report_max_top_n", 50, 1, 500);

        LAG_CHUNK_SCAN_DEFAULT_RADIUS = builder
                .comment("Default chunk scan radius")
                .defineInRange("lag_chunk_scan_default_radius", 6, 1, 32);

        LAG_CHUNK_SCAN_MAX_RADIUS = builder
                .comment("Maximum allowed chunk scan radius")
                .defineInRange("lag_chunk_scan_max_radius", 12, 1, 64);

        LAG_WATCH_DEFAULT_DURATION_SECONDS = builder
                .comment("Default duration in seconds for lag watch")
                .defineInRange("lag_watch_default_duration_seconds", 30, 1, 600);

        LAG_WATCH_MAX_DURATION_SECONDS = builder
                .comment("Maximum allowed duration in seconds for lag watch")
                .defineInRange("lag_watch_max_duration_seconds", 300, 1, 1200);

        LAG_WATCH_DEFAULT_THRESHOLD_MS = builder
                .comment("Default spike threshold in milliseconds for lag watch")
                .defineInRange("lag_watch_default_threshold_ms", 50, 1, 1000);

        LAG_WATCH_MIN_THRESHOLD_MS = builder
                .comment("Minimum allowed spike threshold in milliseconds")
                .defineInRange("lag_watch_min_threshold_ms", 5, 1, 100);

        LAG_RING_BUFFER_SIZE_TICKS = builder
                .comment("Size of the tick-time ring buffer in ticks")
                .defineInRange("lag_ring_buffer_size_ticks", 1200, 100, 12000);

        LAG_SNAPSHOT_MAX_TYPES = builder
                .comment("Maximum number of entity/BE types tracked in snapshots")
                .defineInRange("lag_snapshot_max_types", 200, 10, 1000);

        builder.pop();

        builder.comment("Audit system settings").push("audit");

        AUDIT_ON_WORLD_LOAD = builder
                .comment("Automatically run full audit when a world loads")
                .define("audit_on_world_load", false);

        ENABLED_AUDITORS = builder
                .comment("List of auditor IDs to run (remove an entry to disable that auditor)")
                .defineListAllowEmpty(
                    List.of("enabled_auditors"),
                    () -> List.of("skill_gates", "treasure_bags", "armor_sets",
                                  "item_tags", "tooltip_sync", "legacy_content", "mod_versions"),
                    obj -> obj instanceof String s && !s.isBlank()
                );

        INCLUDE_AUDIT_IN_DUMPS = builder
                .comment("Include audit report in dump output alongside manifest.json")
                .define("include_audit_in_dumps", true);

        builder.pop();

        SPEC = builder.build();
    }
}
