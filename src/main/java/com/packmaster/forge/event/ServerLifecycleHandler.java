package com.packmaster.forge.event;

import com.packmaster.PackMaster;
import com.packmaster.common.analysis.GameDataIndex;
import com.packmaster.common.audit.*;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.http.PackMasterHttpServer;
import com.packmaster.common.dump.DumpRequest;
import com.packmaster.common.dump.DumpRunner;
import com.packmaster.common.lag.LagSessionManager;
import com.packmaster.forge.AuditorRegistration;
import com.packmaster.forge.DumperRegistration;
import com.packmaster.forge.command.AuditCommands;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

public class ServerLifecycleHandler {

    private static boolean dumpersRegistered = false;
    private static boolean auditorsRegistered = false;

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        if (!dumpersRegistered) {
            DumperRegistration.registerAll();
            dumpersRegistered = true;
            PackMaster.LOGGER.info("Registered all dataset dumpers");
        }
        if (!auditorsRegistered) {
            AuditorRegistration.registerAll();
            auditorsRegistered = true;
            PackMaster.LOGGER.info("Registered all auditors");
        }
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        // Fresh server instance means any cached game-data index is stale.
        GameDataIndex.invalidate();

        // Integrated-server re-entry (leave world → open another) would otherwise
        // orphan the prior LagSessionManager. Shutdown before re-init.
        if (LagSessionManager.getInstance() != null) {
            LagSessionManager.shutdown();
        }
        LagSessionManager.initialize(PackMasterConfig.LAG_RING_BUFFER_SIZE_TICKS.get());

        // Start HTTP API if enabled
        PackMasterHttpServer.start(event.getServer(), 9847);

        MinecraftServer server = event.getServer();

        CompletableFuture<Void> dumpFuture;
        if (PackMasterConfig.DUMP_ON_WORLD_LOAD.get()) {
            PackMaster.LOGGER.info("dump_on_world_load is enabled, starting automatic dump...");

            dumpFuture = CompletableFuture.runAsync(() -> {
                try {
                    DumpRequest request = DumpRequest.builder()
                            .dumpAll(true)
                            .build();
                    Path gameDir = server.getServerDirectory().toPath();
                    DumpRunner.DumpRunResult result = DumpRunner.execute(request, server, gameDir);
                    PackMaster.LOGGER.info("Auto-dump complete: {} entries, {} files in {}ms",
                            result.getTotalEntries(), result.getTotalFiles(), result.getTotalDurationMs());
                } catch (Exception e) {
                    PackMaster.LOGGER.error("Auto-dump failed", e);
                }
            });
        } else {
            dumpFuture = CompletableFuture.completedFuture(null);
        }

        if (PackMasterConfig.AUDIT_ON_WORLD_LOAD.get()) {
            PackMaster.LOGGER.info("audit_on_world_load is enabled, scheduling automatic audit...");

            dumpFuture.thenRunAsync(() -> {
                try {
                    java.util.List<Auditor> auditors = AuditCommands.resolveAuditors(java.util.List.of());
                    if (auditors.isEmpty()) return;
                    String version = AuditCommands.getModVersion();
                    AuditEngine engine = new AuditEngine(version, auditors);
                    Path gameDir = server.getServerDirectory().toPath();
                    AuditResult result = engine.runAll(gameDir);
                    Path outputRoot = gameDir.resolve(PackMasterConfig.OUTPUT_ROOT.get());
                    AuditReport.write(result, outputRoot);
                    PackMaster.LOGGER.info("Auto-audit complete: {} errors, {} warnings, {} info",
                        result.totalErrors(), result.totalWarnings(), result.totalInfos());
                } catch (Exception e) {
                    PackMaster.LOGGER.error("Auto-audit failed", e);
                }
            });
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        PackMasterHttpServer.stop();
        LagSessionManager.shutdown();
        GameDataIndex.invalidate();
    }
}
