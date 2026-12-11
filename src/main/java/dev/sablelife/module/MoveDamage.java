package dev.sablelife.module;

import java.util.NavigableMap;
import java.util.TreeMap;

/** One damage history per active Move Set. Entries share it and can look back by different intervals. */
final class MoveDamage {
    private final int historyTicks;
    private final NavigableMap<Long, Double> totalsByTick = new TreeMap<>();
    private double total;
    private double expired;

    MoveDamage(int historyTicks) {
        this.historyTicks = historyTicks;
    }

    int historyTicks() { return historyTicks; }

    void record(long now, double loss) {
        total += loss;
        if (historyTicks == 0) return;
        while (!totalsByTick.isEmpty() && totalsByTick.firstKey() <= now - historyTicks) {
            expired = totalsByTick.pollFirstEntry().getValue();
        }
        totalsByTick.put(now, total);
    }

    double progress(long now, int window) {
        if (window == 0) return total;
        var older = totalsByTick.floorEntry(now - window);
        return Math.max(0, total - (older == null ? expired : older.getValue()));
    }
}
