package com.packmaster.forge.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.packmaster.PackMaster;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.diff.*;
import com.packmaster.common.dump.DatasetRegistry;
import com.packmaster.common.dump.PackIdGenerator;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Commands for comparing dump runs and listing available runs.
 *
 * /packmaster diff latest [--dataset <id>]
 * /packmaster diff <run_a> <run_b> [--dataset <id>] [--namespace <ns>]
 * /packmaster runs list
 */
public class DiffCommands {

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("diff")
                // /packmaster diff latest [--dataset <id>]
                .then(Commands.literal("latest")
                        .executes(ctx -> diffLatest(ctx, null, null))
                        .then(Commands.literal("--dataset")
                                .then(Commands.argument("dataset_filter", StringArgumentType.word())
                                        .suggests(DiffCommands::suggestDatasets)
                                        .executes(ctx -> diffLatest(ctx,
                                                StringArgumentType.getString(ctx, "dataset_filter"), null))))
                )
                // /packmaster diff <run_a> <run_b> [--dataset <id>] [--namespace <ns>]
                .then(Commands.argument("run_a", StringArgumentType.word())
                        .suggests(DiffCommands::suggestRuns)
                        .then(Commands.argument("run_b", StringArgumentType.word())
                                .suggests(DiffCommands::suggestRuns)
                                .executes(ctx -> diffRuns(ctx, null, null))
                                .then(Commands.literal("--dataset")
                                        .then(Commands.argument("dataset_filter", StringArgumentType.word())
                                                .suggests(DiffCommands::suggestDatasets)
                                                .executes(ctx -> diffRuns(ctx,
                                                        StringArgumentType.getString(ctx, "dataset_filter"), null))))
                                .then(Commands.literal("--namespace")
                                        .then(Commands.argument("ns_filter", StringArgumentType.word())
                                                .executes(ctx -> diffRuns(ctx, null,
                                                        StringArgumentType.getString(ctx, "ns_filter")))))
                        )
                );
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildRunsList() {
        return Commands.literal("runs")
                .then(Commands.literal("list")
                        .executes(DiffCommands::listRuns));
    }

    private static int diffLatest(CommandContext<CommandSourceStack> ctx,
                                   String datasetFilter, String namespaceFilter) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        source.sendSuccess(() -> Component.literal("[Pack Master] Comparing latest two runs...")
                .withStyle(ChatFormatting.AQUA), false);

        CompletableFuture.runAsync(() -> {
            try {
                Path outputRoot = getOutputRoot(server);
                String packId = getCurrentPackId(server);

                List<RunDiscovery.RunInfo> runs = RunDiscovery.findRuns(outputRoot, packId);
                if (runs.size() < 2) {
                    server.execute(() -> source.sendFailure(Component.literal(
                            "[Pack Master] Need at least 2 dump runs to compare. Found: " + runs.size())));
                    return;
                }

                RunDiscovery.RunInfo runA = runs.get(runs.size() - 2);
                RunDiscovery.RunInfo runB = runs.get(runs.size() - 1);

                DiffReport report = DiffEngine.compare(runA.path(), runB.path(), datasetFilter, namespaceFilter);
                sendDiffResult(source, server, report, outputRoot, packId);
            } catch (Exception e) {
                PackMaster.LOGGER.error("Diff failed", e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Diff failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int diffRuns(CommandContext<CommandSourceStack> ctx,
                                 String datasetFilter, String namespaceFilter) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        String runIdA = StringArgumentType.getString(ctx, "run_a");
        String runIdB = StringArgumentType.getString(ctx, "run_b");

        // Override filters from args if present
        String ds = datasetFilter;
        String ns = namespaceFilter;
        try {
            if (ds == null) ds = StringArgumentType.getString(ctx, "dataset_filter");
        } catch (Exception ignored) {}
        try {
            if (ns == null) ns = StringArgumentType.getString(ctx, "ns_filter");
        } catch (Exception ignored) {}

        final String finalDs = ds;
        final String finalNs = ns;

        source.sendSuccess(() -> Component.literal("[Pack Master] Comparing runs: " + runIdA + " vs " + runIdB + "...")
                .withStyle(ChatFormatting.AQUA), false);

        CompletableFuture.runAsync(() -> {
            try {
                Path outputRoot = getOutputRoot(server);
                String packId = getCurrentPackId(server);

                List<RunDiscovery.RunInfo> runs = RunDiscovery.findRuns(outputRoot, packId);
                RunDiscovery.RunInfo runA = runs.stream().filter(r -> r.runId().equals(runIdA)).findFirst().orElse(null);
                RunDiscovery.RunInfo runB = runs.stream().filter(r -> r.runId().equals(runIdB)).findFirst().orElse(null);

                if (runA == null || runB == null) {
                    server.execute(() -> source.sendFailure(Component.literal(
                            "[Pack Master] Could not find one or both runs. Use '/packmaster runs list'.")));
                    return;
                }

                DiffReport report = DiffEngine.compare(runA.path(), runB.path(), finalDs, finalNs);
                sendDiffResult(source, server, report, outputRoot, packId);
            } catch (Exception e) {
                PackMaster.LOGGER.error("Diff failed", e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Diff failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int listRuns(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        Path outputRoot = getOutputRoot(server);
        String packId = getCurrentPackId(server);
        List<RunDiscovery.RunInfo> runs = RunDiscovery.findRuns(outputRoot, packId);

        if (runs.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[Pack Master] No dump runs found for pack " + packId)
                    .withStyle(ChatFormatting.YELLOW), false);
            return 1;
        }

        final int PAGE_SIZE = 30;
        int total = runs.size();
        int shown = Math.min(total, PAGE_SIZE);
        int skipped = total - shown;
        // Show the most recent first (RunDiscovery sorts ascending).
        List<RunDiscovery.RunInfo> recent = runs.subList(total - shown, total);

        source.sendSuccess(() -> Component.literal("[Pack Master] Dump runs for pack " + packId
                + " (" + total + " total" + (skipped > 0 ? ", showing latest " + shown : "") + "):")
                .withStyle(ChatFormatting.GOLD), false);

        for (int i = recent.size() - 1; i >= 0; i--) {
            RunDiscovery.RunInfo run = recent.get(i);
            source.sendSuccess(() -> Component.literal(
                    "  " + run.runId() + " | " + run.timestamp() +
                            " | " + run.datasetCount() + " datasets, " + run.totalEntries() + " entries")
                    .withStyle(ChatFormatting.GRAY), false);
        }
        if (skipped > 0) {
            source.sendSuccess(() -> Component.literal("  ... " + skipped + " older run(s) not shown")
                    .withStyle(ChatFormatting.DARK_GRAY), false);
        }

        return 1;
    }

    private static void sendDiffResult(CommandSourceStack source, MinecraftServer server,
                                        DiffReport report, Path outputRoot, String packId) {
        // Write report file
        try {
            Path reportPath = outputRoot.resolve(packId).resolve("diff_" +
                    report.getRunIdA() + "_vs_" + report.getRunIdB() + ".json");
            DiffWriter.write(report, reportPath, PackMasterConfig.PRETTY_JSON.get());

            server.execute(() -> {
                source.sendSuccess(() -> Component.literal(
                        "[Pack Master] Diff complete: " +
                                report.getAdded().size() + " added, " +
                                report.getRemoved().size() + " removed, " +
                                report.getChanged().size() + " changed, " +
                                report.getUnchangedCount() + " unchanged")
                        .withStyle(ChatFormatting.GREEN), true);

                // Per-dataset summary
                if (!report.getDatasetSummaries().isEmpty()) {
                    for (var entry : report.getDatasetSummaries().entrySet()) {
                        var ds = entry.getValue();
                        source.sendSuccess(() -> Component.literal(
                                "  " + entry.getKey() + ": +" + ds.added() + " -" + ds.removed() + " ~" + ds.changed())
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                }

                // Report path
                String path = reportPath.toString();
                source.sendSuccess(() -> Component.literal("  Report: " + path)
                        .withStyle(style -> style.withColor(ChatFormatting.GRAY)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, path))), false);
            });
        } catch (Exception e) {
            PackMaster.LOGGER.error("Failed to write diff report", e);
            server.execute(() -> source.sendFailure(
                    Component.literal("[Pack Master] Diff completed but failed to write report: " + e.getMessage())));
        }
    }

    private static Path getOutputRoot(MinecraftServer server) {
        return server.getServerDirectory().toPath()
                .resolve(PackMasterConfig.OUTPUT_ROOT.get());
    }

    private static String getCurrentPackId(MinecraftServer server) {
        return PackIdGenerator.generate();
    }

    private static CompletableFuture<Suggestions> suggestRuns(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        MinecraftServer server = ctx.getSource().getServer();
        Path outputRoot = getOutputRoot(server);
        String packId = getCurrentPackId(server);
        List<RunDiscovery.RunInfo> runs = RunDiscovery.findRuns(outputRoot, packId);
        return SharedSuggestionProvider.suggest(
                runs.stream().map(RunDiscovery.RunInfo::runId).toList(), builder);
    }

    private static CompletableFuture<Suggestions> suggestDatasets(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(DatasetRegistry.getDatasetIds(), builder);
    }
}
