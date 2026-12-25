package dev.sablelife.ownership;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.module.AnchorTransfers;
import net.minecraft.core.BlockPos;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.compat.letitwalk.WalkerLegDamage;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Coordinates timed removal and ownership release for disconnected Sable groups. */
public final class DetachedLimbCleanup {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    public static final int MAX_SECONDS = 600;
    private static final int MAX_PENDING = 256;
    private static final int SCAN_INTERVAL = 20;
    private final Map<UUID, Long> deadlines = new LinkedHashMap<>();
    public static final int KEEP = 0, CLEANUP = 1, RELEASE = 2;
    private int mode;
    private final PartCutTargets cuts = new PartCutTargets();
    private final Map<UUID,Long> detachedSince = new HashMap<>();
    private int delay = 3;

    public DetachedLimbCleanup() { this(false); }

    public DetachedLimbCleanup(boolean enabled) { mode = enabled ? CLEANUP : KEEP; }

    /** Legacy flag still means automatic deletion. */
    public boolean enabled() { return mode == CLEANUP; }
    public int mode() { return mode; }
    public boolean reserves(UUID body) { return mode == RELEASE || cuts.contains(body); }

    public boolean breakAndTrack(ServerLevel level, HeartBlockEntity heart,
                                 SubLevel body, Iterable<BlockPos> positions) {
        if (heart.isSurvivalCore() || heart.isControlCore() || heart.getLevel() != level) return false;
        return cuts.cut(level,heart,body,positions);
    }
    public void transferred(HeartBlockEntity heart,ServerLevel level,Map<BlockPos,UUID> moving,
                            SubLevelAssemblyHelper.AssemblyTransform transform) {
        cuts.transferred(heart,level,moving,transform);
    }
    public void coreTransferred(HeartBlockEntity heart, ServerLevel level, BlockPos old, Map<BlockPos,UUID> moving) {
        cuts.coreTransferred(heart,level,old,moving);
    }
    public int delay() { return delay; }

    public boolean edit(String key, double value) {
        if ((key.equals("limbCleanupMode") || key.equals("limbCleanup"))
                && Double.isFinite(value) && value == Math.rint(value) && value >= KEEP
                && value <= (key.equals("limbCleanup") ? CLEANUP : RELEASE)) {
            if (mode != (int)value) {
                deadlines.clear();
                detachedSince.clear();
                mode = (int)value;
            }
            return true;
        }
        if (key.equals("limbCleanupDelay") && value == Math.rint(value) && value >= 1 && value <= MAX_SECONDS) {
            delay = (int) value;
            return true;
        }
        return false;
    }

    public void clear() { deadlines.clear(); cuts.clear(); detachedSince.clear(); }

    public void tick(HeartBlockEntity heart, ServerLevel level) {
        long now = level.getGameTime();
        if (heart.isSurvivalCore() || heart.isControlCore() || heart.health().state() != HeartState.ALIVE
                || heart.blueprintConnectionsSettling()) return;
        if (!cuts.empty() && cuts.expire(now)) {
            if (mode != RELEASE && !cuts.hasTargets()) detachedSince.clear();
            heart.setChanged();
        }
        cuts.advance(heart, level);
        boolean scheduled = mode != KEEP && Math.floorMod(now, SCAN_INTERVAL)
                == Math.floorMod(heart.creatureId().hashCode(), SCAN_INTERVAL);
        if (!scheduled && !cuts.hasTargets() && detachedSince.isEmpty()) return;
        var root = Sable.HELPER.getContaining(level, heart.getBlockPos());
        var container = SubLevelContainer.getContainer(level);
        if (root == null || root.isRemoved() || container == null) return;

        var ownership = BodyOwnership.get(level);
        var bodies = ownership.limbBodies(level, heart.creatureId());
        var eligible = new LinkedHashMap<UUID, ServerSubLevel>();
        var checked = new HashMap<UUID, Boolean>();
        Set<UUID> walkerAttachments = null;
        for (var id : bodies.keySet()) {
            if (!(container.getSubLevel(id) instanceof ServerSubLevel body) || body.isRemoved()) continue;
            if (!checked.containsKey(id)) {
                var chain = SubLevelHelper.getConnectedChain(body);
                boolean detached = !chain.contains(root) && chain.stream().allMatch(member ->
                        !member.isRemoved() && Boolean.FALSE.equals(bodies.get(member.getUniqueId())))
                        && SableBodyProbe.findConnectedHearts(level, body.getPlot().getCenterBlock()).isEmpty();
                if (detached) {
                    if (walkerAttachments == null) walkerAttachments = WalkerLegDamage.attachedLegs(heart, bodies.keySet());
                    for (var member : chain) {
                        if (walkerAttachments.contains(member.getUniqueId())) {
                            detached = false;
                            break;
                        }
                    }
                }
                for (var member : chain) checked.put(member.getUniqueId(), detached);
            }
            if (Boolean.TRUE.equals(checked.get(id))) eligible.put(id, body);
        }

        // Reserve the complete connected group before starting any cleanup timer.
        // A confirmed return to the main assembly ends this cut's claim. A later
        // detachment of the same plot must qualify on its own.
        if (cuts.hasTargets() && !detachedSince.isEmpty()) {
            for (var member : SubLevelHelper.getConnectedChain(root)) {
                var id = member.getUniqueId();
                if (detachedSince.containsKey(id) && cuts.cancel(id)) heart.setChanged();
            }
        }
        detachedSince.keySet().retainAll(eligible.keySet());
        if (mode == RELEASE || cuts.hasTargets()) {
            var handled = new HashSet<UUID>();
            for (var entry : eligible.entrySet()) {
                if (!reserves(entry.getKey()) || handled.contains(entry.getKey())) continue;
                var chain = SubLevelHelper.getConnectedChain(entry.getValue());
                var ids = new HashSet<UUID>();
                for (var member : chain) ids.add(member.getUniqueId());
                handled.addAll(ids);
                if (deadlines.keySet().removeAll(ids)) heart.setChanged();
                if (!eligible.keySet().containsAll(ids)) continue;
                // Require a disconnected chain on two different ticks, even after a reload.
                boolean confirmed = true;
                for (var id : ids) {
                    if (detachedSince.computeIfAbsent(id,k->now) >= now) confirmed = false;
                }
                if (!confirmed) continue;
                if (ownership.releaseDetached(level,heart,ids)) {
                    cuts.released(ids);
                    detachedSince.keySet().removeAll(ids);
                    AnchorTransfers.released(heart,ids);
                    heart.setChanged();
                } else {
                    detachedSince.keySet().removeAll(ids);
                }
            }
            detachedSince.keySet().retainAll(handled);
            eligible.keySet().removeAll(handled);
        }
        if (!enabled() || !scheduled) return;
        boolean changed = deadlines.keySet().retainAll(eligible.keySet());
        for (var id : eligible.keySet()) {
            if (deadlines.size() >= MAX_PENDING) break;
            if (deadlines.putIfAbsent(id, now + delay * 20L) == null) changed = true;
        }
        int budget = 16384;
        for (var iterator = deadlines.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            if (entry.getValue() > now) continue;
            var body = eligible.get(entry.getKey());
            SableBodyDeletion.Result result;
            try {
                result = SableBodyDeletion.attempt(level, ownership, body, heart.creatureId(), false, budget, null);
            } catch (RuntimeException failure) {
                LOGGER.warn("Could not clean detached Sable body {}", entry.getKey(), failure);
                entry.setValue(now + 100);
                changed = true;
                continue;
            }
            budget -= result.visits();
            if (result.removed() > 0) {
                iterator.remove();
                changed = true;
                break;
            }
            if (budget <= 0) {
                // A candidate that cannot be removed must not starve later bodies.
                var id = entry.getKey();
                long due = entry.getValue();
                iterator.remove();
                deadlines.put(id, due);
                changed = true;
                break;
            }
        }
        if (changed) heart.setChanged();
    }

    public CompoundTag saveSettings() {
        var tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled());
        tag.putInt("Mode",mode);
        tag.putInt("Delay", delay);
        return tag;
    }

    public CompoundTag save() {
        var tag = saveSettings();
        var rows = new ListTag();
        deadlines.forEach((id, due) -> {
            var row = new CompoundTag();
            row.putUUID("Body", id);
            row.putLong("Due", due);
            rows.add(row);
        });
        tag.put("Pending", rows);
        cuts.save(tag);
        return tag;
    }

    public void loadSettings(CompoundTag tag) {
        clear();
        // Older saves and blueprints without a cleanup setting used the disabled default.
        mode = tag.getBoolean("Enabled") ? CLEANUP : KEEP;
        if (tag.contains("Mode",3) && tag.getInt("Mode") >= KEEP && tag.getInt("Mode") <= RELEASE)
            mode = tag.getInt("Mode");
        delay = tag.contains("Delay") ? Math.clamp(tag.getInt("Delay"), 1, MAX_SECONDS) : 3;
    }

    public void load(CompoundTag tag) {
        loadSettings(tag);
        cuts.load(tag);
        if (!enabled()) return;
        for (var value : tag.getList("Pending", 10)) {
            if (deadlines.size() >= MAX_PENDING) break;
            var row = (CompoundTag) value;
            if (row.hasUUID("Body")) deadlines.put(row.getUUID("Body"), row.getLong("Due"));
        }
    }
}
