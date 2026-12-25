package dev.sablelife.ownership;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;

import java.util.*;

/**
 * A native joint exposes its child before removal. A cut through solid blocks
 * instead creates new plots. Only a transfer of an actual cut neighbour can
 * nominate such a plot, never the mere appearance of a disconnected body.
 */
final class PartCutTargets {
    private static final int WINDOW = 20;
    // At Sable's default heatmap rate dense plots can take thousands of ticks.
    // Only proven block edges wait this long. A transferred body or joint never does.
    private static final int MAX_SPLIT_WAIT = 36000;
    private PartCutSearch search;
    private static final int MAX_BODIES = 256, MAX_EDGES = 3072;
    private record Edge(UUID body, long until) {}
    private final Map<Long, Edge> edges = new LinkedHashMap<>();
    private final Map<UUID, Long> targets = new LinkedHashMap<>();
    private Cut inFlight;
    private static final class Cut {
        final Map<Long, Edge> edges = new HashMap<>();
        final Map<UUID, Long> bodies = new HashMap<>();
    }

    boolean contains(UUID id) { return targets.containsKey(id); }
    boolean cancel(UUID id) { return targets.remove(id) != null; }
    boolean hasTargets() { return !targets.isEmpty(); }
    boolean empty() { return targets.isEmpty() && edges.isEmpty(); }
    void clear() { edges.clear(); targets.clear(); search = null; }
    void released(Set<UUID> ids) {
        targets.keySet().removeAll(ids);
        edges.values().removeIf(e -> ids.contains(e.body()));
    }

    boolean expire(long now) {
        boolean changed = targets.values().removeIf(due -> due < now || due - now > WINDOW);
        return edges.values().removeIf(edge -> edge.until() < now || edge.until() - now > MAX_SPLIT_WAIT) || changed;
    }

    boolean cut(ServerLevel level, HeartBlockEntity heart, SubLevel body, Iterable<BlockPos> positions) {
        var ownership = BodyOwnership.get(level);
        var root = Sable.HELPER.getContaining(level, heart.getBlockPos());
        if (root == null || root.isRemoved() || body.isRemoved()) return false;
        var chain = Set.copyOf(SubLevelHelper.getConnectedChain(root));
        if (!chain.contains(body)) return false;

        boolean removed = false;
        var owner = heart.creatureId();
        long until = level.getGameTime() + WINDOW;
        long splitDeadline = body == root ? level.getGameTime() + Math.min(MAX_SPLIT_WAIT,
                100L + ownership.cleanupPositions(owner,false).size() / 6L) : until;
        for (var pos : positions) {
            if (!owner.equals(ownership.owner(pos)) || ownership.part(pos) != null) continue;
            var cut = new Cut();
            if (level.getBlockEntity(pos) instanceof BlockEntitySubLevelActor actor) {
                try {
                    var dependencies = actor.sable$getConnectionDependencies();
                    if (dependencies != null) for (var other : dependencies) {
                        if (other == null || other.isRemoved() || other == body || !chain.contains(other)) continue;
                        // Only nominate the joint's dependency. The mount may itself be
                        // another limb and break for a different reason a few ticks later.
                        if (other != root) cut.bodies.put(other.getUniqueId(), until);
                        else if (body != root) cut.bodies.put(body.getUniqueId(), until);
                    }
                } catch (RuntimeException | LinkageError failure) {
                    cut.bodies.clear();
                    LogUtils.getLogger().warn("Could not inspect Part Break joint at {}", pos, failure);
                }
            }
            for (var direction : Direction.values()) {
                var neighbor = pos.relative(direction);
                if (owner.equals(ownership.owner(neighbor)) && ownership.part(neighbor) == null
                        && Sable.HELPER.getContaining(level, neighbor) == body)
                    cut.edges.put(neighbor.asLong(), new Edge(body.getUniqueId(), splitDeadline));
            }
            inFlight = cut;
            try {
                if (!ownership.breakMarkedBlock(level, pos, owner, body)) continue;
            } finally {
                inFlight = null;
            }
            removed = true;
            if (search != null) search.cutAgain(pos.asLong());
            edges.remove(pos.asLong());
            cut.edges.forEach((key,edge) -> { if (edges.size() < MAX_EDGES) edges.put(key,edge); });
            cut.bodies.forEach((id,due) -> { if (targets.size() < MAX_BODIES) targets.put(id,due); });
        }
        if (removed) {
            if (body == root && !edges.isEmpty()) {
                if (search == null) search = new PartCutSearch(root.getUniqueId());
                else search.restart();
                advance(heart, level);
            }
            heart.setChanged();
        }
        return removed;
    }

    void advance(HeartBlockEntity heart, ServerLevel level) {
        if (search == null) return;
        var ownership = BodyOwnership.get(level);
        var owner = heart.creatureId();
        var root = Sable.HELPER.getContaining(level,heart.getBlockPos());
        boolean sameRoot = root != null && !root.isRemoved() && search.root.equals(root.getUniqueId())
                && owner.equals(ownership.owner(heart.getBlockPos()));
        if (sameRoot && !edges.isEmpty() && !search.complete(ownership,owner,heart.getBlockPos(),level.getGameTime())) {
            ownership.watchCut(owner,search);
            return;
        }
        edges.entrySet().removeIf(entry -> entry.getValue().body().equals(search.root)
                && (!sameRoot || search.reached(entry.getKey())));
        ownership.watchCut(owner,null);
        search = null;
        heart.setChanged();
    }

    void coreTransferred(HeartBlockEntity heart, ServerLevel level, BlockPos old, Map<BlockPos,UUID> moving) {
        if (edges.isEmpty() || search != null || !heart.creatureId().equals(moving.get(old))) return;
        var original = Sable.HELPER.getContaining(level,old);
        var current = Sable.HELPER.getContaining(level,heart.getBlockPos());
        if (original == null || original.isRemoved() || current == null || original == current) return;
        var ownership = BodyOwnership.get(level);
        for (var it = edges.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var edge = entry.getValue();
            if (!original.getUniqueId().equals(edge.body())) continue;
            var pos = BlockPos.of(entry.getKey());
            if (moving.containsKey(pos)) continue;
            it.remove();
            heart.setChanged();
            if (edge.until() < level.getGameTime() || !level.hasChunkAt(pos)
                    || !heart.creatureId().equals(ownership.owner(pos)) || ownership.part(pos) != null
                    || Sable.HELPER.getContaining(level,pos) != original || level.getBlockState(pos).isAir()) continue;
            if (targets.size() < MAX_BODIES) targets.put(edge.body(), level.getGameTime() + WINDOW);
        }
    }

    void transferred(HeartBlockEntity heart,ServerLevel level,Map<BlockPos, UUID> moving,
                     SubLevelAssemblyHelper.AssemblyTransform transform) {
        if (edges.isEmpty() && inFlight == null) return;
        // Never promote an unverified edge if an external assembly moves it mid-search.
        if (search != null) {
            for (var it = edges.entrySet().iterator(); it.hasNext();) {
                var entry = it.next();
                if (entry.getValue().body().equals(search.root) && moving.containsKey(BlockPos.of(entry.getKey()))) {
                    it.remove();
                    heart.setChanged();
                }
            }
        }
        moveEdges(heart,level,moving,transform,edges,targets);
        if (inFlight != null) moveEdges(heart,level,moving,transform,inFlight.edges,inFlight.bodies);
    }

    private static void moveEdges(HeartBlockEntity heart, ServerLevel level, Map<BlockPos, UUID> moving,
                                  SubLevelAssemblyHelper.AssemblyTransform transform,
                                  Map<Long,Edge> candidates,Map<UUID,Long> output) {
        var root = Sable.HELPER.getContaining(level,heart.getBlockPos());
        for (var it=candidates.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var from = BlockPos.of(entry.getKey());
            if (!heart.creatureId().equals(moving.get(from))) continue;
            it.remove();
            heart.setChanged();
            var edge = entry.getValue();
            var source = Sable.HELPER.getContaining(level,from);
            var to = transform.apply(from);
            var body = Sable.HELPER.getContaining(level,to);
            if (source == null || !edge.body().equals(source.getUniqueId()) || body == null || body == root
                    || body == source || body.isRemoved() || level.getGameTime() > edge.until()
                    || !heart.creatureId().equals(BodyOwnership.get(level).owner(to))) continue;
            if (output.size() < MAX_BODIES) output.put(body.getUniqueId(),level.getGameTime() + WINDOW);
        }
    }

    void save(CompoundTag tag) {
        if (!targets.isEmpty()) {
            var list = new ListTag();
            targets.forEach((id,until)->list.add(row(id,until)));
            tag.put("CutBodies",list);
        }
        if (!edges.isEmpty()) {
            if (search != null) search.save(tag);
            var list = new ListTag();
            edges.forEach((pos,edge)->{
                var row = row(edge.body(),edge.until());
                row.putLong("Pos",pos);
                list.add(row);
            });
            tag.put("CutEdges",list);
        }
    }

    private static CompoundTag row(UUID body,long until) {
        var row = new CompoundTag();
        row.putUUID("Body",body);
        row.putLong("Until",until);
        return row;
    }

    void load(CompoundTag tag) {
        clear();
        var bodies = tag.getList("CutBodies",10);
        for (int i=0; i<Math.min(MAX_BODIES,bodies.size()); i++) {
            var row=bodies.getCompound(i);
            if (row.hasUUID("Body") && row.contains("Until",4))
                targets.put(row.getUUID("Body"),row.getLong("Until"));
        }
        var saved = tag.getList("CutEdges",10);
        if (!saved.isEmpty() && tag.hasUUID("CutRoot")) search = PartCutSearch.load(tag);
        for (int i=0; i<Math.min(MAX_EDGES,saved.size()); i++) {
            var row=saved.getCompound(i);
            if (row.hasUUID("Body") && row.contains("Pos",4) && row.contains("Until",4))
                edges.put(row.getLong("Pos"),new Edge(row.getUUID("Body"),row.getLong("Until")));
        }
    }
}
