package com.packmaster.common.lag;

import com.packmaster.PackMaster;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;

/**
 * Singleton managing the TickTimeCollector and the active LagSession.
 * Only one session may be active at a time.
 */
public final class LagSessionManager {

    private static LagSessionManager instance;

    private final TickTimeCollector collector;
    @Nullable
    private LagSession activeSession;
    @Nullable
    private SessionCallback sessionCallback;
    private boolean enabled;

    private LagSessionManager(int ringBufferSize) {
        this.collector = new TickTimeCollector(ringBufferSize);
        this.enabled = true;
    }

    public static void initialize(int ringBufferSize) {
        instance = new LagSessionManager(ringBufferSize);
        PackMaster.LOGGER.info("Lag diagnostics initialized (ring buffer: {} ticks)", ringBufferSize);
    }

    public static void shutdown() {
        if (instance != null) {
            instance.enabled = false;
            instance.activeSession = null;
            instance.sessionCallback = null;
            instance = null;
            PackMaster.LOGGER.info("Lag diagnostics shut down");
        }
    }

    @Nullable
    public static LagSessionManager getInstance() {
        return instance;
    }

    public TickTimeCollector getCollector() {
        return collector;
    }

    public void onServerTickStart() {
        if (!enabled) return;
        collector.onTickStart();
    }

    public void onServerTickEnd(MinecraftServer server) {
        if (!enabled) return;
        collector.onTickEnd();

        if (activeSession != null && !activeSession.isFinished()) {
            boolean justFinished = activeSession.onTick(collector, server);
            if (justFinished && sessionCallback != null) {
                try {
                    sessionCallback.onSessionFinished(activeSession, server);
                } catch (Exception e) {
                    PackMaster.LOGGER.error("Error in session callback", e);
                }
                activeSession = null;
                sessionCallback = null;
            }
        }
    }

    /**
     * Start a new session. Returns false if one is already active.
     */
    public boolean startSession(LagSession session, @Nullable SessionCallback callback) {
        if (activeSession != null && !activeSession.isFinished()) {
            return false;
        }
        this.activeSession = session;
        this.sessionCallback = callback;
        return true;
    }

    /**
     * Cancel the active session. Returns the cancelled session, or null if none was active.
     */
    @Nullable
    public LagSession cancelSession(MinecraftServer server) {
        if (activeSession == null || activeSession.isFinished()) {
            return null;
        }
        activeSession.cancel(collector, server);
        LagSession cancelled = activeSession;
        activeSession = null;
        sessionCallback = null;
        return cancelled;
    }

    public boolean hasActiveSession() {
        return activeSession != null && !activeSession.isFinished();
    }

    @Nullable
    public LagSession getActiveSession() {
        return activeSession;
    }

    @FunctionalInterface
    public interface SessionCallback {
        void onSessionFinished(LagSession session, MinecraftServer server);
    }
}
