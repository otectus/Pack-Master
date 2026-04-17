package com.packmaster.forge.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.packmaster.PackMaster;
import com.packmaster.common.analysis.GameDataIndex;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.diff.RunDiscovery;
import com.packmaster.common.dump.DatasetRegistry;
import com.packmaster.common.dump.PackIdGenerator;
import com.packmaster.common.export.CsvExporter;
import com.packmaster.common.export.MarkdownReporter;
import com.packmaster.common.export.ScriptGenerator;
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
 * Export commands for CSV, markdown, and script generation.
 *
 * /pm export csv <dataset>
 * /pm export tsv <dataset>
 * /pm export summary
 * /pm export scripts --format kubejs|crafttweaker --query orphan-items|duplicate-recipes
 */
public class ExportCommands {

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("export")
                .then(Commands.literal("csv")
                        .then(Commands.argument("dataset", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        DatasetRegistry.getDatasetIds(), b))
                                .executes(ctx -> exportCsv(ctx, ","))))
                .then(Commands.literal("tsv")
                        .then(Commands.argument("dataset", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        DatasetRegistry.getDatasetIds(), b))
                                .executes(ctx -> exportCsv(ctx, "\t"))))
                .then(Commands.literal("summary")
                        .executes(ExportCommands::exportSummary))
                .then(Commands.literal("scripts")
                        .then(Commands.literal("--format")
                                .then(Commands.argument("script_format", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                List.of("kubejs", "crafttweaker"), b))
                                        .then(Commands.literal("--query")
                                                .then(Commands.argument("query_type", StringArgumentType.word())
                                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                                List.of("orphan-items", "duplicate-recipes"), b))
                                                        .executes(ExportCommands::exportScripts))))));
    }

    private static int exportCsv(CommandContext<CommandSourceStack> ctx, String delimiter) {
        String datasetId = StringArgumentType.getString(ctx, "dataset");
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            try {
                Path outputRoot = getOutputRoot(server);
                String packId = PackIdGenerator.generate();
                List<RunDiscovery.RunInfo> runs = RunDiscovery.findRuns(outputRoot, packId);

                if (runs.isEmpty()) {
                    server.execute(() -> source.sendFailure(Component.literal(
                            "[Pack Master] No dump runs found. Run '/pm dump all' first.")));
                    return;
                }

                RunDiscovery.RunInfo latestRun = runs.get(runs.size() - 1);
                Path datasetDir = latestRun.path().resolve("datasets").resolve(datasetId);
                String ext = delimiter.equals(",") ? ".csv" : ".tsv";
                Path csvPath = outputRoot.resolve(packId).resolve(datasetId.replace('/', '_') + ext);

                int count = CsvExporter.export(datasetDir, csvPath, delimiter);
                String path = csvPath.toString();

                server.execute(() -> {
                    source.sendSuccess(() -> Component.literal(
                            "[Pack Master] Exported " + count + " entries to " + ext.substring(1).toUpperCase())
                            .withStyle(ChatFormatting.GREEN), false);
                    source.sendSuccess(() -> Component.literal("  " + path)
                            .withStyle(style -> style.withColor(ChatFormatting.GRAY)
                                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, path))), false);
                });
            } catch (Exception e) {
                PackMaster.LOGGER.error("CSV export failed", e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Export failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int exportSummary(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            try {
                Path outputRoot = getOutputRoot(server);
                String packId = PackIdGenerator.generate();
                Path summaryPath = outputRoot.resolve(packId).resolve("summary.md");

                MarkdownReporter.generate(server, summaryPath);
                String path = summaryPath.toString();

                server.execute(() -> {
                    source.sendSuccess(() -> Component.literal("[Pack Master] Summary report generated")
                            .withStyle(ChatFormatting.GREEN), false);
                    source.sendSuccess(() -> Component.literal("  " + path)
                            .withStyle(style -> style.withColor(ChatFormatting.GRAY)
                                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, path))), false);
                });
            } catch (Exception e) {
                PackMaster.LOGGER.error("Summary export failed", e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Export failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int exportScripts(CommandContext<CommandSourceStack> ctx) {
        String formatStr = StringArgumentType.getString(ctx, "script_format");
        String queryType = StringArgumentType.getString(ctx, "query_type");
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        ScriptGenerator.Format format = formatStr.equalsIgnoreCase("kubejs")
                ? ScriptGenerator.Format.KUBEJS : ScriptGenerator.Format.CRAFTTWEAKER;

        CompletableFuture.runAsync(() -> {
            try {
                GameDataIndex index = GameDataIndex.get(server);
                Path outputRoot = getOutputRoot(server);
                String packId = PackIdGenerator.generate();
                String ext = format == ScriptGenerator.Format.KUBEJS ? ".js" : ".zs";
                Path scriptPath = outputRoot.resolve(packId).resolve(queryType + ext);

                switch (queryType) {
                    case "orphan-items" ->
                            ScriptGenerator.generateOrphanItemsScript(index, scriptPath, format, null);
                    case "duplicate-recipes" ->
                            ScriptGenerator.generateDuplicateRecipesScript(index, scriptPath, format, null);
                    default -> {
                        server.execute(() -> source.sendFailure(Component.literal(
                                "[Pack Master] Unknown query: " + queryType)));
                        return;
                    }
                }

                String path = scriptPath.toString();
                server.execute(() -> {
                    source.sendSuccess(() -> Component.literal("[Pack Master] Script generated")
                            .withStyle(ChatFormatting.GREEN), false);
                    source.sendSuccess(() -> Component.literal("  " + path)
                            .withStyle(style -> style.withColor(ChatFormatting.GRAY)
                                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, path))), false);
                });
            } catch (Exception e) {
                PackMaster.LOGGER.error("Script generation failed", e);
                server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] Script generation failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static Path getOutputRoot(MinecraftServer server) {
        return server.getServerDirectory().toPath()
                .resolve(PackMasterConfig.OUTPUT_ROOT.get());
    }
}
