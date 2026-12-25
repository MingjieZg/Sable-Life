package dev.sablelife.ownership;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** Flood only the core side. An edge reached from the core is never a release witness.
 * Sable treats face and edge neighbours as connected, but not corner-only contact. */
final class PartCutSearch {
    private static final int PER_TICK = 256;
    private static final int MAX_VISITED = 262144;
    private static final int MAX_CHANGES = 8192;
    private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
    private final LongOpenHashSet seen = new LongOpenHashSet();
    // Include later losses in the old graph. New blocks can only veto a release.
    private final LongOpenHashSet lost = new LongOpenHashSet();
    final UUID root;
    private boolean inconclusive;
    private long lastTick = Long.MIN_VALUE;

    PartCutSearch(UUID root) { this.root = root; }

    void lost(long position) {
        if (lost.size() >= MAX_CHANGES) inconclusive = true;
        else lost.add(position);
    }

    void cutAgain(long position) {
        // Only another explicit release cut may remove a bridge from the comparison.
        lost.remove(position);
    }

    void restart() {
        seen.clear();
        queue.clear();
    }

    boolean reached(long position) { return inconclusive || seen.contains(position); }

    boolean complete(BodyOwnership ownership, UUID owner, BlockPos core, long now) {
        if (inconclusive) return true;
        if (lastTick == now) return false;
        lastTick = now;
        if (seen.isEmpty()) {
            seen.add(core.asLong());
            queue.enqueue(core.asLong());
        }
        var probe = new BlockPos.MutableBlockPos();
        for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) {
            long pos = queue.dequeueLong();
            int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) {
                    int distance = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    if (distance == 0 || distance == 3) continue;
                    probe.set(x + dx, y + dy, z + dz);
                    long key = probe.asLong();
                    if (seen.contains(key) || (!owner.equals(ownership.owner(probe)) && !lost.contains(key))) continue;
                    if (seen.size() >= MAX_VISITED) {
                        inconclusive = true;
                        return true;
                    }
                    seen.add(key);
                    queue.enqueue(key);
                }
        }
        return queue.isEmpty();
    }

    // A reload starts the bounded flood again, retaining the pre-damage bridges.
    void save(CompoundTag tag) {
        tag.putUUID("CutRoot", root);
        tag.putLongArray("CutLosses", lost.toLongArray());
        if (inconclusive) tag.putBoolean("CutUncertain", true);
    }

    static PartCutSearch load(CompoundTag tag) {
        var search = new PartCutSearch(tag.getUUID("CutRoot"));
        long[] losses = tag.getLongArray("CutLosses");
        search.inconclusive = tag.getBoolean("CutUncertain") || losses.length > MAX_CHANGES;
        if (!search.inconclusive) for (long loss : losses) search.lost.add(loss);
        return search;
    }
}
