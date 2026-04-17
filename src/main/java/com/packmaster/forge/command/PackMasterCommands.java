package com.packmaster.forge.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.packmaster.PackMaster;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.dump.*;
import com.packmaster.common.util.PathSanitizer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public class PackMasterCommands {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("packmaster")
                .requires(source -> source.hasPermission(2));

        // /packmaster dump all [--dry-run]
        root.then(Commands.literal("dump")
                .then(Commands.literal("all")
                        .executes(ctx -> dumpAll(ctx, false))
                        .then(Commands.literal("--dry-run")
                                .executes(ctx -> dumpAll(ctx, true)))
                )
                // /packmaster dump <dataset> [--dry-run] [--filter key=value] [--id resource_location] [--output path]
                .then(Commands.argument("dataset", StringArgumentType.word())
                        .suggests(PackMasterCommands::suggestDatasets)
                        .executes(ctx -> dumpDataset(ctx, false))
                        .then(Commands.literal("--dry-run")
                                .executes(ctx -> dumpDataset(ctx, true)))
                        .then(Commands.literal("--filter")
                                .then(Commands.argument("filter_expr", StringArgumentType.greedyString())
                                        .executes(ctx -> dumpDatasetFiltered(ctx, false))))
                        .then(Commands.literal("--id")
                                .then(Commands.argument("resource_id", StringArgumentType.string())
                                        .executes(ctx -> dumpDatasetById(ctx))))
                        .then(Commands.literal("--output")
                                .then(Commands.argument("output_path", StringArgumentType.string())
                                        .executes(ctx -> dumpDatasetWithOutput(ctx))))
                )
        );

        // /packmaster list datasets
        root.then(Commands.literal("list")
                .then(Commands.literal("datasets")
                        .executes(PackMasterCommands::listDatasets))
        );

        // /packmaster describe <dataset>
        root.then(Commands.literal("describe")
                .then(Commands.argument("dataset", StringArgumentType.word())
                        .suggests(PackMasterCommands::suggestDatasets)
                        .executes(PackMasterCommands::describeDataset))
        );

        // Diff & runs subtree
        root.then(DiffCommands.build());
        root.then(DiffCommands.buildRunsList());

        // Analysis & search subtree
        root.then(AnalyzeCommands.buildAnalyze());
        root.then(AnalyzeCommands.buildSearch());

        // Export subtree
        root.then(ExportCommands.build());

        // Lag diagnostics subtree
        root.then(LagCommands.build());

        // Audit subtree
        root.then(AuditCommands.build());

        var registeredRoot = dispatcher.register(root);

        // /pm alias
        dispatcher.register(Commands.literal("pm")
                .requires(source -> source.hasPermission(2))
                .redirect(registeredRoot));
    }

    private static CompletableFuture<Suggestions> suggestDatasets(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(DatasetRegistry.getDatasetIds(), builder);
    }

    private static int dumpAll(CommandContext<CommandSourceStack> ctx, boolean dryRun) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        source.sendSuccess(() -> Component.literal("[Pack Master] Starting full dump" +
                (dryRun ? " (dry run)" : "") + "...").withStyle(ChatFormatting.GREEN), true);

        // Run async to avoid blocking server thread
        CompletableFuture.runAsync(() -> {
            try {
                DumpRequest request = DumpRequest.builder()
                        .dumpAll(true)
                        .dryRun(dryRun)
                        .build();

                Path gameDir = server.getServerDirectory().toPath();
                DumpRunner.DumpRunResult result = DumpRunner.execute(request, server, gameDir);
                sendResult(source, result);
            } catch (Exception e) {
                PackMaster.LOGGER.error("Dump failed", e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Dump failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int dumpDataset(CommandContext<CommandSourceStack> ctx, boolean dryRun) {
        String datasetId = StringArgumentType.getString(ctx, "dataset");
        return executeDump(ctx, datasetId, new DumpFilter(), dryRun, null);
    }

    private static int dumpDatasetFiltered(CommandContext<CommandSourceStack> ctx, boolean dryRun) {
        String datasetId = StringArgumentType.getString(ctx, "dataset");
        String filterExpr = StringArgumentType.getString(ctx, "filter_expr");

        DumpFilter filter = parseFilterExpression(filterExpr);
        return executeDump(ctx, datasetId, filter, dryRun, null);
    }

    private static int dumpDatasetById(CommandContext<CommandSourceStack> ctx) {
        String datasetId = StringArgumentType.getString(ctx, "dataset");
        String resourceId = StringArgumentType.getString(ctx, "resource_id");

        DumpFilter filter = new DumpFilter()
                .withSpecificId(new ResourceLocation(resourceId));
        return executeDump(ctx, datasetId, filter, false, null);
    }

    private static int dumpDatasetWithOutput(CommandContext<CommandSourceStack> ctx) {
        String datasetId = StringArgumentType.getString(ctx, "dataset");
        String outputPath = StringArgumentType.getString(ctx, "output_path");

        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        Path gameDir = server.getServerDirectory().toPath();
        Path output;
        try {
            output = PathSanitizer.assertWithinRoot(gameDir, Path.of(outputPath));
        } catch (Exception e) {
            source.sendFailure(Component.literal(
                    "[Pack Master] Refused --output path (must stay inside the server directory): " + outputPath));
            return 0;
        }
        return executeDump(ctx, datasetId, new DumpFilter(), false, output);
    }

    private static int executeDump(CommandContext<CommandSourceStack> ctx, String datasetId,
                                    DumpFilter filter, boolean dryRun, Path outputOverride) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        if (!DatasetRegistry.exists(datasetId)) {
            source.sendFailure(Component.literal("[Pack Master] Unknown dataset: " + datasetId +
                    ". Use '/packmaster list datasets' to see available datasets."));
            return 0;
        }

        DatasetDumper dumper = DatasetRegistry.get(datasetId).get();
        if (dumper.requiresWorldContext() && server.overworld() == null) {
            source.sendFailure(Component.literal("[Pack Master] Dataset '" + datasetId +
                    "' requires a loaded world. Please wait for the world to finish loading."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("[Pack Master] Dumping '" + datasetId + "'" +
                (dryRun ? " (dry run)" : "") +
                (!filter.isEmpty() ? " with filters: " + filter : "") + "...")
                .withStyle(ChatFormatting.GREEN), true);

        CompletableFuture.runAsync(() -> {
            try {
                DumpRequest.Builder builder = DumpRequest.builder()
                        .dataset(datasetId)
                        .filter(filter)
                        .dryRun(dryRun);

                if (outputOverride != null) {
                    builder.outputRoot(outputOverride);
                }

                Path gameDir = server.getServerDirectory().toPath();
                DumpRunner.DumpRunResult result = DumpRunner.execute(builder.build(), server, gameDir);
                sendResult(source, result);
            } catch (Exception e) {
                PackMaster.LOGGER.error("Dump failed for {}", datasetId, e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Dump failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int listDatasets(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.literal("[Pack Master] Available datasets:")
                .withStyle(ChatFormatting.GOLD), false);

        for (DatasetDumper dumper : DatasetRegistry.getAll()) {
            String worldTag = dumper.requiresWorldContext() ? " [world-context]" : " [static]";
            source.sendSuccess(() -> Component.literal("  - " + dumper.getDatasetId() + worldTag)
                    .withStyle(ChatFormatting.YELLOW), false);
        }

        source.sendSuccess(() -> Component.literal("Total: " + DatasetRegistry.getDatasetIds().size() + " datasets")
                .withStyle(ChatFormatting.GRAY), false);

        return 1;
    }

    private static int describeDataset(CommandContext<CommandSourceStack> ctx) {
        String datasetId = StringArgumentType.getString(ctx, "dataset");
        CommandSourceStack source = ctx.getSource();

        Optional<DatasetDumper> opt = DatasetRegistry.get(datasetId);
        if (opt.isEmpty()) {
            source.sendFailure(Component.literal("[Pack Master] Unknown dataset: " + datasetId));
            return 0;
        }

        DatasetDumper dumper = opt.get();
        source.sendSuccess(() -> Component.literal("[Pack Master] Dataset: " + dumper.getDatasetId())
                .withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal("  Description: " + dumper.getDescription())
                .withStyle(ChatFormatting.WHITE), false);
        source.sendSuccess(() -> Component.literal("  Requires world: " + dumper.requiresWorldContext())
                .withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("  Supported filters: " +
                        String.join(", ", dumper.getSupportedFilters()))
                .withStyle(ChatFormatting.GRAY), false);

        return 1;
    }

    private static DumpFilter parseFilterExpression(String expr) {
        DumpFilter filter = new DumpFilter();
        // Parse "key=value key=value" or "key=value,key=value"
        String[] parts = expr.split("[,\\s]+");
        for (String part : parts) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) continue;
            String key = kv[0].trim().toLowerCase();
            String value = kv[1].trim();

            switch (key) {
                case "namespace" -> filter.withNamespace(value);
                case "path_contains" -> filter.withPathContains(value);
                case "category" -> filter.withCategory(value);
                default -> filter.withExtra(key, value);
            }
        }
        return filter;
    }

    private static void sendResult(CommandSourceStack source, DumpRunner.DumpRunResult result) {
        MinecraftServer server = source.getServer();
        server.execute(() -> {
            if (result.isDryRun()) {
                source.sendSuccess(() -> Component.literal(
                        "[Pack Master] Dry run complete: " + result.getTotalEntries() +
                                " entries across " + result.getResults().size() + " datasets")
                        .withStyle(ChatFormatting.AQUA), true);
            } else {
                MutableComponent msg = Component.literal(
                        "[Pack Master] Dump complete! " + result.getTotalEntries() +
                                " entries, " + result.getTotalFiles() + " files written in " +
                                result.getTotalDurationMs() + "ms")
                        .withStyle(ChatFormatting.GREEN);
                source.sendSuccess(() -> msg, true);

                // Show path — clickable to open in the OS file browser; shift-click copies.
                String path = result.getOutputPath().toString();
                source.sendSuccess(() -> Component.literal("  Output: " + path)
                        .withStyle(style -> style.withColor(ChatFormatting.GRAY)
                                .withHoverEvent(new net.minecraft.network.chat.HoverEvent(
                                        net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                                        Component.literal("Click to open in file browser")))
                                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, path))
                                .withInsertion(path)), false);
            }

            if (result.getTotalErrors() > 0) {
                source.sendSuccess(() -> Component.literal(
                        "  Errors: " + result.getTotalErrors() + " (check errors.json)")
                        .withStyle(ChatFormatting.RED), false);
            }

            if (!result.getSkippedDatasets().isEmpty()) {
                source.sendSuccess(() -> Component.literal(
                        "  Skipped (no world): " + String.join(", ", result.getSkippedDatasets()))
                        .withStyle(ChatFormatting.YELLOW), false);
            }
        });
    }
}
