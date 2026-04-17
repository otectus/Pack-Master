package com.packmaster.common.lag;

import java.util.Arrays;

/**
 * Ring buffer recording per-tick durations in nanoseconds.
 * All methods must be called from the server thread only.
 */
public class TickTimeCollector {

    private final long[] durations;
    private final int capacity;
    private int writeIndex;
    private int totalTicks;
    private long tickStartNanos;

    public TickTimeCollector(int capacity) {
        this.capacity = capacity;
        this.durations = new long[capacity];
        this.writeIndex = 0;
        this.totalTicks = 0;
    }

    public void onTickStart() {
        tickStartNanos = System.nanoTime();
    }

    public void onTickEnd() {
        long duration = System.nanoTime() - tickStartNanos;
        durations[writeIndex] = duration;
        writeIndex = (writeIndex + 1) % capacity;
        totalTicks++;
    }

    /**
     * Returns the duration of the most recent tick in nanoseconds, or -1 if no ticks recorded.
     */
    public long getLastTickNanos() {
        if (totalTicks == 0) return -1;
        int idx = (writeIndex - 1 + capacity) % capacity;
        return durations[idx];
    }

    /**
     * Snapshot the last N seconds of tick data (at 20 TPS).
     */
    public TickStats snapshotWindow(int durationSeconds) {
        int requestedTicks = durationSeconds * 20;
        int available = Math.min(totalTicks, capacity);
        int count = Math.min(requestedTicks, available);
        if (count == 0) {
            return new TickStats(0, 0, 0, 0, 0, 0);
        }

        long[] window = new long[count];
        for (int i = 0; i < count; i++) {
            int idx = (writeIndex - count + i + capacity) % capacity;
            window[i] = durations[idx];
        }

        return computeStats(window);
    }

    /**
     * Snapshot the last N ticks.
     */
    public TickStats snapshotTicks(int tickCount) {
        int available = Math.min(totalTicks, capacity);
        int count = Math.min(tickCount, available);
        if (count == 0) {
            return new TickStats(0, 0, 0, 0, 0, 0);
        }

        long[] window = new long[count];
        for (int i = 0; i < count; i++) {
            int idx = (writeIndex - count + i + capacity) % capacity;
            window[i] = durations[idx];
        }

        return computeStats(window);
    }

    public int getTotalTicks() {
        return totalTicks;
    }

    private static TickStats computeStats(long[] window) {
        int count = window.length;
        long sum = 0;
        long max = 0;
        int behindTicks = 0;
        long timeDebtNanos = 0;
        long fiftyMsNanos = 50_000_000L;

        for (long ns : window) {
            sum += ns;
            if (ns > max) max = ns;
            if (ns > fiftyMsNanos) {
                behindTicks++;
                timeDebtNanos += (ns - fiftyMsNanos);
            }
        }

        double avgMs = (sum / (double) count) / 1_000_000.0;
        double maxMs = max / 1_000_000.0;
        double timeDebtMs = timeDebtNanos / 1_000_000.0;

        // P95
        long[] sorted = window.clone();
        Arrays.sort(sorted);
        int p95Index = (int) Math.ceil(count * 0.95) - 1;
        if (p95Index < 0) p95Index = 0;
        double p95Ms = sorted[p95Index] / 1_000_000.0;

        return new TickStats(count, avgMs, p95Ms, maxMs, behindTicks, timeDebtMs);
    }

    public static class TickStats {
        public final int sampleTicks;
        public final double avgMspt;
        public final double p95Mspt;
        public final double maxMspt;
        public final int behindTicks;
        public final double timeDebtMs;

        public TickStats(int sampleTicks, double avgMspt, double p95Mspt, double maxMspt,
                         int behindTicks, double timeDebtMs) {
            this.sampleTicks = sampleTicks;
            this.avgMspt = avgMspt;
            this.p95Mspt = p95Mspt;
            this.maxMspt = maxMspt;
            this.behindTicks = behindTicks;
            this.timeDebtMs = timeDebtMs;
        }
    }
}
