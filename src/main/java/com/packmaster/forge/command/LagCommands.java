package com.packmaster.forge.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.packmaster.PackMaster;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.lag.*;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Brigadier subtree for /packmaster lag commands.
 */
public class LagCommands {

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("lag")
                .requires(LagCommands::hasPermission)
                .then(Commands.literal("report")
                        .executes(ctx -> lagReport(ctx, ""))
                        .then(Commands.argument("options", StringArgumentType.greedyString())
                                .executes(ctx -> lagReport(ctx,
                                        StringArgumentType.getString(ctx, "options")))))
                .then(Commands.literal("scan")
                        .then(Commands.literal("chunks")
                                .executes(ctx -> lagScanChunks(ctx, ""))
                                .then(Commands.argument("options", StringArgumentType.greedyString())
                                        .executes(ctx -> lagScanChunks(ctx,
                                                StringArgumentType.getString(ctx, "options"))))))
                .then(Commands.literal("watch")
                        .executes(ctx -> lagWatch(ctx, ""))
                        .then(Commands.argument("options", StringArgumentType.greedyString())
                                .executes(ctx -> lagWatch(ctx,
                                        StringArgumentType.getString(ctx, "options")))))
                .then(Commands.literal("cancel")
                        .executes(LagCommands::lagCancel));
    }

    private static boolean hasPermission(CommandSourceStack source) {
        return PackMasterConfig.DEV_MODE.get()
                && PackMasterConfig.ALLOW_LAG_COMMANDS.get()
                && source.hasPermission(PackMasterConfig.REQUIRE_OP_LEVEL.get());
    }

    // ---- Command Handlers ----

    private static int lagReport(CommandContext<CommandSourceStack> ctx, String optionsStr) {
        CommandSourceStack source = ctx.getSource();
        LagSessionManager mgr = LagSessionManager.getInstance();
        if (mgr == null) {
            source.sendFailure(Component.literal("[Pack Master] Lag diagnostics not initialized."));
            return 0;
        }
        if (mgr.hasActiveSession()) {
            source.sendFailure(Component.literal("[Pack Master] A lag session is already active. Use '/packmaster lag cancel' to stop it."));
            return 0;
        }

        ParsedOptions opts = parseOptions(optionsStr);
        int duration = clamp(opts.getInt("duration",
                PackMasterConfig.LAG_REPORT_DEFAULT_DURATION_SECONDS.get()),
                1, PackMasterConfig.LAG_REPORT_MAX_DURATION_SECONDS.get());
        int topN = clamp(opts.getInt("top",
                PackMasterConfig.LAG_REPORT_DEFAULT_TOP_N.get()),
                1, PackMasterConfig.LAG_REPORT_MAX_TOP_N.get());
        boolean json = opts.hasFlag("json");
        ResourceLocation dimFilter = opts.getDimension("dimension");
        int maxTypes = PackMasterConfig.LAG_SNAPSHOT_MAX_TYPES.get();

        String commandArgs = "lag report " + optionsStr;

        LagSession session = new LagSession(
                LagSession.Type.REPORT, duration, topN, maxTypes,
                json, dimFilter, 0);

        boolean started = mgr.startSession(session, (finished, server) -> {
            server.execute(() -> sendReportSummary(source, finished));
            if (finished.isWriteJson()) {
                String args = commandArgs.trim();
                CompletableFuture.runAsync(() ->
                        LagDiagnosticsOutput.writeReport(finished, server, args));
            }
        });

        if (!started) {
            source.sendFailure(Component.literal("[Pack Master] Failed to start session."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal(
                "[Pack Master] Lag report started (" + duration + "s). Collecting tick data...")
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int lagScanChunks(CommandContext<CommandSourceStack> ctx, String optionsStr) {
        CommandSourceStack source = ctx.getSource();
        LagSessionManager mgr = LagSessionManager.getInstance();
        if (mgr == null) {
            source.sendFailure(Component.literal("[Pack Master] Lag diagnostics not initialized."));
            return 0;
        }

        ParsedOptions opts = parseOptions(optionsStr);
        int radius = clamp(opts.getInt("radius",
                PackMasterConfig.LAG_CHUNK_SCAN_DEFAULT_RADIUS.get()),
                1, PackMasterConfig.LAG_CHUNK_SCAN_MAX_RADIUS.get());
        int topN = clamp(opts.getInt("top",
                PackMasterConfig.LAG_REPORT_DEFAULT_TOP_N.get()),
                1, PackMasterConfig.LAG_REPORT_MAX_TOP_N.get());
        boolean json = opts.hasFlag("json");
        int maxTypes = PackMasterConfig.LAG_SNAPSHOT_MAX_TYPES.get();

        // Determine scan center from the executing player's position
        ServerPlayer player = source.getPlayer();
        ServerLevel level;
        int centerChunkX, centerChunkZ;

        if (player != null) {
            level = player.serverLevel();
            centerChunkX = player.blockPosition().getX() >> 4;
            centerChunkZ = player.blockPosition().getZ() >> 4;
        } else {
            // Console: use overworld spawn
            MinecraftServer server = source.getServer();
            level = server.overworld();
            centerChunkX = level.getSharedSpawnPos().getX() >> 4;
            centerChunkZ = level.getSharedSpawnPos().getZ() >> 4;
        }

        String commandArgs = ("lag scan chunks " + optionsStr).trim();
        ServerLevel scanLevel = level;

        ChunkScanner.ScanResult result = ChunkScanner.scan(
                scanLevel, centerChunkX, centerChunkZ, radius, topN, maxTypes);

        sendScanSummary(source, result);

        if (json) {
            MinecraftServer server = source.getServer();
            CompletableFuture.runAsync(() ->
                    LagDiagnosticsOutput.writeScanChunks(result, server, commandArgs));
        }

        return 1;
    }

    private static int lagWatch(CommandContext<CommandSourceStack> ctx, String optionsStr) {
        CommandSourceStack source = ctx.getSource();
        LagSessionManager mgr = LagSessionManager.getInstance();
        if (mgr == null) {
            source.sendFailure(Component.literal("[Pack Master] Lag diagnostics not initialized."));
            return 0;
        }
        if (mgr.hasActiveSession()) {
            source.sendFailure(Component.literal("[Pack Master] A lag session is already active. Use '/packmaster lag cancel' to stop it."));
            return 0;
        }

        ParsedOptions opts = parseOptions(optionsStr);
        int duration = clamp(opts.getInt("duration",
                PackMasterConfig.LAG_WATCH_DEFAULT_DURATION_SECONDS.get()),
                1, PackMasterConfig.LAG_WATCH_MAX_DURATION_SECONDS.get());
        int thresholdMs = clamp(opts.getInt("threshold-ms",
                PackMasterConfig.LAG_WATCH_DEFAULT_THRESHOLD_MS.get()),
                PackMasterConfig.LAG_WATCH_MIN_THRESHOLD_MS.get(), 1000);
        int topN = clamp(opts.getInt("top",
                PackMasterConfig.LAG_REPORT_DEFAULT_TOP_N.get()),
                1, PackMasterConfig.LAG_REPORT_MAX_TOP_N.get());
        boolean json = opts.hasFlag("json");
        ResourceLocation dimFilter = opts.getDimension("dimension");
        int maxTypes = PackMasterConfig.LAG_SNAPSHOT_MAX_TYPES.get();

        String commandArgs = "lag watch " + optionsStr;

        LagSession session = new LagSession(
                LagSession.Type.WATCH, duration, topN, maxTypes,
                json, dimFilter, thresholdMs);

        boolean started = mgr.startSession(session, (finished, server) -> {
            server.execute(() -> sendWatchSummary(source, finished));
            if (finished.isWriteJson()) {
                String args = commandArgs.trim();
                CompletableFuture.runAsync(() ->
                        LagDiagnosticsOutput.writeWatch(finished, server, args));
            }
        });

        if (!started) {
            source.sendFailure(Component.literal("[Pack Master] Failed to start session."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal(
                "[Pack Master] Lag watch started (" + duration + "s, threshold: " + thresholdMs + "ms). Monitoring for spikes...")
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int lagCancel(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        LagSessionManager mgr = LagSessionManager.getInstance();
        if (mgr == null) {
            source.sendFailure(Component.literal("[Pack Master] Lag diagnostics not initialized."));
            return 0;
        }

        MinecraftServer server = source.getServer();
        LagSession cancelled = mgr.cancelSession(server);
        if (cancelled == null) {
            source.sendFailure(Component.literal("[Pack Master] No active lag session to cancel."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal(
                "[Pack Master] Lag session cancelled after " + (cancelled.getTicksElapsed() / 20) + "s.")
                .withStyle(ChatFormatting.YELLOW), true);
        return 1;
    }

    // ---- Chat Summary Formatters ----

    private static void sendReportSummary(CommandSourceStack source, LagSession session) {
        source.sendSuccess(() -> Component.literal("[Pack Master] Lag Report Complete")
                .withStyle(ChatFormatting.GOLD), true);

        TickTimeCollector.TickStats stats = session.getTickStats();
        if (stats != null) {
            source.sendSuccess(() -> Component.literal(String.format(
                    "  Ticks: %d | Avg: %.1fms | P95: %.1fms | Max: %.1fms",
                    stats.sampleTicks, stats.avgMspt, stats.p95Mspt, stats.maxMspt))
                    .withStyle(ChatFormatting.WHITE), false);

            if (stats.behindTicks > 0) {
                source.sendSuccess(() -> Component.literal(String.format(
                        "  Behind: %d ticks (%.1fms debt)",
                        stats.behindTicks, stats.timeDebtMs))
                        .withStyle(ChatFormatting.RED), false);
            }
        }

        WorldSnapshotter.WorldSnapshot snapshot = session.getEndSnapshot();
        if (snapshot != null) {
            for (WorldSnapshotter.LevelSnapshot level : snapshot.levels) {
                source.sendSuccess(() -> Component.literal(String.format(
                        "  %s: %d chunks, %d entities, %d BEs, %d players",
                        level.dimension, level.loadedChunks, level.totalEntities,
                        level.totalBlockEntities, level.playerCount))
                        .withStyle(ChatFormatting.GRAY), false);
            }
        }

        if (session.isWriteJson()) {
            source.sendSuccess(() -> Component.literal("  JSON output queued.")
                    .withStyle(ChatFormatting.AQUA), false);
        }
    }

    private static void sendScanSummary(CommandSourceStack source, ChunkScanner.ScanResult result) {
        source.sendSuccess(() -> Component.literal(String.format(
                "[Pack Master] Chunk Scan: %d/%d loaded in radius %d around [%d, %d]",
                result.loadedChunksScanned, result.totalChunksInRange,
                result.radius, result.centerX, result.centerZ))
                .withStyle(ChatFormatting.GOLD), true);

        int rank = 1;
        for (ChunkScanner.ChunkScore cs : result.topChunks) {
            final int r = rank++;
            source.sendSuccess(() -> Component.literal(String.format(
                    "  #%d [%d, %d] score=%d (E:%d BE:%d)",
                    r, cs.chunkX, cs.chunkZ, cs.score, cs.entityCount, cs.blockEntityCount))
                    .withStyle(ChatFormatting.WHITE), false);
        }

        if (result.topChunks.isEmpty()) {
            source.sendSuccess(() -> Component.literal("  No loaded chunks with entities/BEs found.")
                    .withStyle(ChatFormatting.GRAY), false);
        }
    }

    private static void sendWatchSummary(CommandSourceStack source, LagSession session) {
        source.sendSuccess(() -> Component.literal(String.format(
                "[Pack Master] Lag Watch Complete (%ds, threshold: %.0fms)",
                session.getDurationSeconds(), session.getSpikeThresholdMs()))
                .withStyle(ChatFormatting.GOLD), true);

        TickTimeCollector.TickStats stats = session.getTickStats();
        if (stats != null) {
            source.sendSuccess(() -> Component.literal(String.format(
                    "  Ticks: %d | Avg: %.1fms | P95: %.1fms | Max: %.1fms",
                    stats.sampleTicks, stats.avgMspt, stats.p95Mspt, stats.maxMspt))
                    .withStyle(ChatFormatting.WHITE), false);
        }

        int spikeCount = session.getSpikes().size();
        if (spikeCount > 0) {
            source.sendSuccess(() -> Component.literal(String.format(
                    "  Spikes detected: %d", spikeCount))
                    .withStyle(ChatFormatting.RED), false);
            // Show top 5 worst spikes
            session.getSpikes().stream()
                    .sorted((a, b) -> Double.compare(b.mspt, a.mspt))
                    .limit(5)
                    .forEach(spike -> source.sendSuccess(() -> Component.literal(String.format(
                            "    tick %d: %.1fms", spike.tickNumber, spike.mspt))
                            .withStyle(ChatFormatting.YELLOW), false));
        } else {
            source.sendSuccess(() -> Component.literal("  No spikes detected.")
                    .withStyle(ChatFormatting.GREEN), false);
        }

        if (session.isWriteJson()) {
            source.sendSuccess(() -> Component.literal("  JSON output queued.")
                    .withStyle(ChatFormatting.AQUA), false);
        }
    }

    // ---- Option Parsing ----

    private static ParsedOptions parseOptions(String input) {
        ParsedOptions opts = new ParsedOptions();
        if (input == null || input.isBlank()) return opts;

        String[] tokens = input.trim().split("\\s+");
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.startsWith("--")) {
                String key = token.substring(2);
                // Check if next token is a value (not another flag)
                if (i + 1 < tokens.length && !tokens[i + 1].startsWith("--")) {
                    opts.values.put(key, tokens[i + 1]);
                    i++; // skip value
                } else {
                    opts.flags.put(key, true);
                }
            }
        }
        return opts;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static class ParsedOptions {
        final Map<String, String> values = new HashMap<>();
        final Map<String, Boolean> flags = new HashMap<>();

        int getInt(String key, int defaultValue) {
            String val = values.get(key);
            if (val == null) return defaultValue;
            try {
                return Integer.parseInt(val);
            } catch (NumberFormatException e) {
                return defaultValue;
            }
        }

        boolean hasFlag(String key) {
            return flags.containsKey(key) || values.containsKey(key);
        }

        @Nullable
        ResourceLocation getDimension(String key) {
            String val = values.get(key);
            if (val == null) return null;
            return ResourceLocation.tryParse(val);
        }
    }
}
