package dev.sablelife.client;

import dev.sablelife.module.WingtipTrailPacket;
import dev.sablelife.module.WingtipTrailSyncPacket;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

/** A short, world-frozen history. Removing the emitter does not move or remove its old segments. */
public final class WingtipTrailState {
    public static final int MAX_PER_EMITTER = WingtipTrailPacket.MAX_LIFE_TICKS;
    public static final int MAX_SEGMENTS = 2 * MAX_PER_EMITTER;

    public record Segment(WingtipTrailPacket packet, long born, WingtipTrailSyncPacket synchronizedSample) {
        public Segment(WingtipTrailPacket packet, long born) { this(packet, born, null); }
    }

    private final LinkedHashMap<UUID, ArrayDeque<Segment>> trails = new LinkedHashMap<>();
    private int size;

    public void accept(WingtipTrailPacket packet, long now) {
        if (!packet.valid()) return;
        accept(new Segment(packet, now));
    }

    void freeze(WingtipTrailSyncPacket packet, long now) {
        accept(new Segment(packet.segment(), now, packet));
    }

    private void accept(Segment segment) {
        var emitter = segment.packet().module();
        var trail = trails.get(emitter);
        if (trail != null && trail.size() == MAX_PER_EMITTER) {
            trail.removeFirst();
            size--;
        }
        if (size == MAX_SEGMENTS) removeOldest();
        trails.computeIfAbsent(emitter, ignored -> new ArrayDeque<>()).addLast(segment);
        size++;
    }

    private void removeOldest() {
        UUID oldest = null;
        long time = Long.MAX_VALUE;
        for (var entry : trails.entrySet()) {
            long born = entry.getValue().getFirst().born();
            if (oldest == null || born < time) {
                oldest = entry.getKey();
                time = born;
            }
        }
        var trail = trails.get(oldest);
        trail.removeFirst();
        size--;
        if (trail.isEmpty()) trails.remove(oldest);
    }

    public void tick(long now) {
        var iterator = trails.values().iterator();
        while (iterator.hasNext()) {
            var trail = iterator.next();
            int before = trail.size();
            trail.removeIf(segment -> now < segment.born() || now - segment.born() >= segment.packet().life());
            size -= before - trail.size();
            if (trail.isEmpty()) iterator.remove();
        }
    }

    public int size() {
        return size;
    }

    Iterable<ArrayDeque<Segment>> trails() {
        return trails.values();
    }

    boolean hasTrail(UUID emitter) { return trails.containsKey(emitter); }

    public void clear() {
        trails.clear();
        size = 0;
    }

    public static double remaining(double age, int life) {
        return Math.clamp(1 - age / life, 0, 1);
    }
}
