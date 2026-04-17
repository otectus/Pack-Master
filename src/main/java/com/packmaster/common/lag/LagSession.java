package com.packmaster.common.lag;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages a timed lag diagnostic session (REPORT or WATCH).
 * Driven by the tick event handler via LagSessionManager.
 */
public class LagSession {

    public enum Type { REPORT, WATCH }

    private final Type type;
    private final int totalTicks;
    private final int topN;
    private final int maxTypes;
    private final boolean writeJson;
    @Nullable
    private final ResourceLocation dimensionFilter;

    // WATCH-specific
    private final long spikeThresholdNanos;

    // State
    private int ticksElapsed;
    private boolean finished;
    private final long startTimeMillis;

    // REPORT results
    @Nullable
    private TickTimeCollector.TickStats tickStats;
    @Nullable
    private WorldSnapshotter.WorldSnapshot endSnapshot;

    // WATCH results
    private final List<WatchSpike> spikes = new ArrayList<>();

    public LagSession(Type type, int durationSeconds, int topN, int maxTypes,
                      boolean writeJson, @Nullable ResourceLocation dimensionFilter,
                      int spikeThresholdMs) {
        this.type = type;
        this.totalTicks = durationSeconds * 20;
        this.topN = topN;
        this.maxTypes = maxTypes;
        this.writeJson = writeJson;
        this.dimensionFilter = dimensionFilter;
        this.spikeThresholdNanos = spikeThresholdMs * 1_000_000L;
        this.ticksElapsed = 0;
        this.finished = false;
        this.startTimeMillis = System.currentTimeMillis();
    }

    /**
     * Called each tick after the tick collector records the tick.
     * Returns true if the session just finished.
     */
    public boolean onTick(TickTimeCollector collector, MinecraftServer server) {
        if (finished) return false;

        ticksElapsed++;

        if (type == Type.WATCH) {
            long lastTickNanos = collector.getLastTickNanos();
            if (lastTickNanos > spikeThresholdNanos) {
                double mspt = lastTickNanos / 1_000_000.0;
                WorldSnapshotter.WorldSnapshot snapshot =
                        WorldSnapshotter.capture(server, topN, maxTypes, dimensionFilter);
                spikes.add(new WatchSpike(ticksElapsed, mspt, snapshot));
            }
        }

        if (ticksElapsed >= totalTicks) {
            finish(collector, server);
            return true;
        }

        return false;
    }

    /**
     * Finish the session early (cancel or natural end).
     */
    public void finish(TickTimeCollector collector, MinecraftServer server) {
        if (finished) return;
        finished = true;

        int elapsedSeconds = Math.max(1, ticksElapsed / 20);
        this.tickStats = collector.snapshotWindow(elapsedSeconds);

        if (type == Type.REPORT) {
            this.endSnapshot = WorldSnapshotter.capture(server, topN, maxTypes, dimensionFilter);
        }
    }

    public void cancel(TickTimeCollector collector, MinecraftServer server) {
        finish(collector, server);
    }

    public Type getType() { return type; }
    public boolean isFinished() { return finished; }
    public boolean isWriteJson() { return writeJson; }
    public int getTicksElapsed() { return ticksElapsed; }
    public int getTotalTicks() { return totalTicks; }
    public int getTopN() { return topN; }
    public int getMaxTypes() { return maxTypes; }
    public long getStartTimeMillis() { return startTimeMillis; }
    @Nullable public ResourceLocation getDimensionFilter() { return dimensionFilter; }
    @Nullable public TickTimeCollector.TickStats getTickStats() { return tickStats; }
    @Nullable public WorldSnapshotter.WorldSnapshot getEndSnapshot() { return endSnapshot; }
    public List<WatchSpike> getSpikes() { return spikes; }
    public double getSpikeThresholdMs() { return spikeThresholdNanos / 1_000_000.0; }

    public int getDurationSeconds() {
        return totalTicks / 20;
    }

    public static class WatchSpike {
        public final int tickNumber;
        public final double mspt;
        public final WorldSnapshotter.WorldSnapshot snapshot;

        public WatchSpike(int tickNumber, double mspt, WorldSnapshotter.WorldSnapshot snapshot) {
            this.tickNumber = tickNumber;
            this.mspt = mspt;
            this.snapshot = snapshot;
        }
    }
}
