package com.packmaster.forge.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.packmaster.PackMaster;
import com.packmaster.common.audit.*;
import com.packmaster.common.config.PackMasterConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class AuditCommands {

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("audit")
            .then(Commands.literal("run")
                .executes(ctx -> runAudit(ctx, List.of(), false))
                .then(Commands.literal("--dry-run")
                    .executes(ctx -> runAudit(ctx, List.of(), true)))
                .then(Commands.argument("auditor_ids", StringArgumentType.greedyString())
                    .suggests(AuditCommands::suggestAuditors)
                    .executes(ctx -> runAudit(ctx,
                        parseAuditorIds(StringArgumentType.getString(ctx, "auditor_ids")), false))))
            .then(Commands.literal("list")
                .executes(AuditCommands::listAuditors))
            .then(Commands.literal("diff")
                .executes(AuditCommands::diffLatest)
                .then(Commands.argument("runA", StringArgumentType.word())
                    .suggests(AuditCommands::suggestAuditRuns)
                    .then(Commands.argument("runB", StringArgumentType.word())
                        .suggests(AuditCommands::suggestAuditRuns)
                        .executes(AuditCommands::diffRuns))));
    }

    private static int runAudit(CommandContext<CommandSourceStack> ctx, List<String> requestedIds, boolean dryRun) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        source.sendSuccess(() -> Component.literal("[Pack Master] Starting pack audit"
                + (dryRun ? " (dry run — report not written)" : "") + "...")
            .withStyle(ChatFormatting.GREEN), true);

        CompletableFuture.runAsync(() -> {
            try {
                List<Auditor> auditors = resolveAuditors(requestedIds);

                if (auditors.isEmpty()) {
                    server.execute(() -> source.sendFailure(
                        Component.literal("[Pack Master] No valid auditors to run.")));
                    return;
                }

                String version = getModVersion();
                AuditEngine engine = new AuditEngine(version, auditors);
                Path gameDir = FMLPaths.GAMEDIR.get();
                AuditResult result = engine.runAll(gameDir);

                AuditReport.WriteResult writeResult = null;
                if (!dryRun) {
                    Path outputRoot = gameDir.resolve(PackMasterConfig.OUTPUT_ROOT.get());
                    writeResult = AuditReport.write(result, outputRoot);
                }
                final AuditReport.WriteResult finalWrite = writeResult;

                server.execute(() -> {
                    source.sendSuccess(() -> Component.literal(
                        "[Pack Master] Audit complete: " + result.totalErrors() + " errors, "
                            + result.totalWarnings() + " warnings, " + result.totalInfos() + " info"
                            + (dryRun ? " (dry run)" : ""))
                        .withStyle(result.totalErrors() > 0 ? ChatFormatting.RED : ChatFormatting.GREEN), true);
                    if (finalWrite != null) {
                        source.sendSuccess(() -> Component.literal(
                            "[Pack Master] Reports written to: " + finalWrite.reportDir().toAbsolutePath())
                            .withStyle(ChatFormatting.GRAY), false);
                    }
                });
            } catch (Exception e) {
                PackMaster.LOGGER.error("Audit failed", e);
                server.execute(() -> source.sendFailure(
                    Component.literal("[Pack Master] Audit failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int listAuditors(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        @SuppressWarnings("unchecked")
        List<String> enabledIds = new ArrayList<>((List<String>) (List<?>)
            PackMasterConfig.ENABLED_AUDITORS.get());

        source.sendSuccess(() -> Component.literal("=== Pack Master Auditors ===")
            .withStyle(ChatFormatting.GOLD), false);

        for (Auditor auditor : AuditorRegistry.getAll()) {
            boolean enabled = enabledIds.contains(auditor.getId());
            String prefix = enabled ? " [ON]  " : " [OFF] ";
            ChatFormatting color = enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY;
            boolean isPost = auditor.isPostProcessor();

            source.sendSuccess(() -> Component.literal(prefix + auditor.getId())
                .withStyle(color)
                .append(Component.literal(" - " + auditor.getDisplayName()
                    + (isPost ? " (post-processor)" : ""))
                    .withStyle(ChatFormatting.WHITE)), false);
        }

        return 1;
    }

    private static int diffLatest(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        source.sendSuccess(() -> Component.literal("[Pack Master] Comparing latest two audit runs...")
            .withStyle(ChatFormatting.AQUA), false);

        CompletableFuture.runAsync(() -> {
            try {
                Path outputRoot = FMLPaths.GAMEDIR.get()
                    .resolve(PackMasterConfig.OUTPUT_ROOT.get());
                List<AuditRunDiscovery.AuditRunInfo> runs = AuditRunDiscovery.findRuns(outputRoot);

                if (runs.size() < 2) {
                    server.execute(() -> source.sendFailure(Component.literal(
                        "[Pack Master] Need at least 2 audit runs to compare. Found: " + runs.size())));
                    return;
                }

                AuditRunDiscovery.AuditRunInfo runA = runs.get(runs.size() - 2);
                AuditRunDiscovery.AuditRunInfo runB = runs.get(runs.size() - 1);

                AuditDiffResult result = AuditDiffEngine.compare(runA.path(), runB.path());
                Path diffDir = outputRoot.resolve("audit");
                AuditDiffWriter.write(result, diffDir);

                server.execute(() -> sendDiffSummary(source, result));
            } catch (Exception e) {
                PackMaster.LOGGER.error("Audit diff failed", e);
                server.execute(() -> source.sendFailure(
                    Component.literal("[Pack Master] Audit diff failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    private static int diffRuns(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        String runIdA = StringArgumentType.getString(ctx, "runA");
        String runIdB = StringArgumentType.getString(ctx, "runB");

        source.sendSuccess(() -> Component.literal(
            "[Pack Master] Comparing audit runs: " + runIdA + " vs " + runIdB + "...")
            .withStyle(ChatFormatting.AQUA), false);

        CompletableFuture.runAsync(() -> {
            try {
                Path outputRoot = FMLPaths.GAMEDIR.get()
                    .resolve(PackMasterConfig.OUTPUT_ROOT.get());
                List<AuditRunDiscovery.AuditRunInfo> runs = AuditRunDiscovery.findRuns(outputRoot);

                AuditRunDiscovery.AuditRunInfo foundA = null;
                AuditRunDiscovery.AuditRunInfo foundB = null;
                for (AuditRunDiscovery.AuditRunInfo run : runs) {
                    if (run.runId().equals(runIdA)) foundA = run;
                    if (run.runId().equals(runIdB)) foundB = run;
                }

                if (foundA == null || foundB == null) {
                    String missing = foundA == null ? runIdA : runIdB;
                    server.execute(() -> source.sendFailure(Component.literal(
                        "[Pack Master] Audit run not found: " + missing)));
                    return;
                }

                AuditDiffResult result = AuditDiffEngine.compare(foundA.path(), foundB.path());
                Path diffDir = outputRoot.resolve("audit");
                AuditDiffWriter.write(result, diffDir);

                server.execute(() -> sendDiffSummary(source, result));
            } catch (Exception e) {
                PackMaster.LOGGER.error("Audit diff failed", e);
                server.execute(() -> source.sendFailure(
                    Component.literal("[Pack Master] Audit diff failed: " + e.getMessage())));
            }
        });

        return 1;
    }

    // --- Helpers ---

    public static List<Auditor> resolveAuditors(List<String> requestedIds) {
        List<Auditor> auditors;
        if (requestedIds.isEmpty()) {
            @SuppressWarnings("unchecked")
            List<String> enabledIds = new ArrayList<>((List<String>) (List<?>)
                PackMasterConfig.ENABLED_AUDITORS.get());
            auditors = AuditorRegistry.resolve(enabledIds);
        } else {
            auditors = AuditorRegistry.resolve(requestedIds);
        }

        // Always include post-processors when standard auditors are present
        boolean hasStandard = auditors.stream().anyMatch(a -> !a.isPostProcessor());
        if (hasStandard) {
            for (Auditor pp : AuditorRegistry.getPostProcessors()) {
                if (!auditors.contains(pp)) {
                    auditors.add(pp);
                }
            }
        }
        return auditors;
    }

    public static String getModVersion() {
        return ModList.get().getModContainerById(PackMaster.MOD_ID)
            .map(c -> c.getModInfo().getVersion().toString())
            .orElse("unknown");
    }

    private static List<String> parseAuditorIds(String input) {
        return Arrays.stream(input.split("\\s+"))
            .filter(s -> !s.isBlank())
            .toList();
    }

    private static void sendDiffSummary(CommandSourceStack source, AuditDiffResult result) {
        source.sendSuccess(() -> Component.literal(
            "[Pack Master] Audit diff (" + result.getRunIdA() + " vs " + result.getRunIdB() + "):")
            .withStyle(ChatFormatting.GOLD), true);
        source.sendSuccess(() -> Component.literal(
            "  Fixed: " + result.fixedCount())
            .withStyle(ChatFormatting.GREEN), false);
        source.sendSuccess(() -> Component.literal(
            "  Introduced: " + result.introducedCount())
            .withStyle(result.introducedCount() > 0 ? ChatFormatting.RED : ChatFormatting.GREEN), false);
        source.sendSuccess(() -> Component.literal(
            "  Persisting: " + result.persistingCount())
            .withStyle(result.persistingCount() > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN), false);
    }

    private static CompletableFuture<Suggestions> suggestAuditors(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(AuditorRegistry.getIds(), builder);
    }

    private static CompletableFuture<Suggestions> suggestAuditRuns(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        Path outputRoot = FMLPaths.GAMEDIR.get()
            .resolve(PackMasterConfig.OUTPUT_ROOT.get());
        List<AuditRunDiscovery.AuditRunInfo> runs = AuditRunDiscovery.findRuns(outputRoot);
        return SharedSuggestionProvider.suggest(
            runs.stream().map(AuditRunDiscovery.AuditRunInfo::runId).toList(), builder);
    }
}
