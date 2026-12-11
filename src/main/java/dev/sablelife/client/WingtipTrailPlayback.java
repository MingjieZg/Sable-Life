package dev.sablelife.client;

import dev.sablelife.module.WingtipTrailPacket;
import dev.sablelife.module.WingtipTrailSyncPacket;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/** Holds snapshots ahead of the rendered body. Only completed segments enter the fading history. */
final class WingtipTrailPlayback {
    // Sable allows a 100-tick interpolation delay and may run up to twice that far behind during catch-up.
    static final int MAX_WAIT_TICKS = 204;
    static final int MAX_PENDING = 2 * MAX_WAIT_TICKS;

    private record Pending(WingtipTrailSyncPacket packet, long received) {}

    private final LinkedHashMap<UUID, ArrayDeque<Pending>> pending = new LinkedHashMap<>();
    private int size;

    void accept(WingtipTrailSyncPacket packet, long now) {
        if (!packet.valid()) return;
        var id = packet.segment().module();
        var trail = pending.get(id);
        if (trail != null) {
            if (packet.startFrame() < trail.getLast().packet().endFrame()) return;
            if (trail.size() == MAX_WAIT_TICKS) {
                trail.removeFirst();
                size--;
            }
        }
        if (size == MAX_PENDING) dropOldest();
        pending.computeIfAbsent(id, ignored -> new ArrayDeque<>()).addLast(new Pending(packet, now));
        size++;
    }

    void advance(WingtipTrailState history, ToDoubleFunction<WingtipTrailSyncPacket> visibleFrame, long now) {
        var trails = pending.values().iterator();
        while (trails.hasNext()) {
            var trail = trails.next();
            while (!trail.isEmpty()) {
                var first = trail.getFirst();
                if (now >= first.received() && now - first.received() <= MAX_WAIT_TICKS) {
                    if (!(first.packet().endFrame() <= visibleFrame.applyAsDouble(first.packet()))) break;
                    history.freeze(first.packet(), now);
                }
                trail.removeFirst();
                size--;
            }
            if (trail.isEmpty()) trails.remove();
        }
    }

    WingtipTrailSyncPacket first(UUID emitter) {
        var trail = pending.get(emitter);
        return trail == null ? null : trail.getFirst().packet();
    }

    Iterable<UUID> emitters() { return pending.keySet(); }

    int size() { return size; }

    void stop(UUID emitter) {
        var trail = pending.remove(emitter);
        if (trail != null) size -= trail.size();
    }

    void clear() {
        pending.clear();
        size = 0;
    }

    private void dropOldest() {
        var oldest = pending.entrySet().stream()
                .min(java.util.Comparator.comparingLong(entry -> entry.getValue().getFirst().received())).orElseThrow();
        oldest.getValue().removeFirst();
        if (oldest.getValue().isEmpty()) pending.remove(oldest.getKey());
        size--;
    }

    static WingtipTrailState.Segment liveHead(WingtipTrailSyncPacket packet, Vec3 visibleTip, double visibleFrame, long now) {
        if (!Double.isFinite(visibleFrame) || visibleFrame < packet.startFrame() || visibleFrame >= packet.endFrame()
                || visibleTip == null) return null;
        var frozen = packet.segment();
        // If Sable lacks a recent pose, the marked point can still be behind this segment.
        if (visibleTip.subtract(frozen.start()).dot(frozen.end().subtract(frozen.start())) < 0) return null;
        var clipped = new WingtipTrailPacket(frozen.dimension(), frozen.module(), frozen.start(), visibleTip,
                frozen.width(), frozen.life(), frozen.opacity(), frozen.range(), frozen.rgb());
        return clipped.valid() ? new WingtipTrailState.Segment(clipped, now, packet) : null;
    }
}
