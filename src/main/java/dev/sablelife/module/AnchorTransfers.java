package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Transfers exact marked blocks through Sable assembly, never guesses from nearby world positions. */
public final class AnchorTransfers {
    public record Entry(BlockPos heart, UUID module, String group, int index, BlockPos source) {}
    public record Batch(ServerLevel source, Set<BlockPos> blocks, List<Entry> entries) {
        public void finish(SubLevelAssemblyHelper.AssemblyTransform transform) {
            var destination = transform.getLevel();
            for (var entry : entries) {
                boolean heartMoves = blocks.contains(entry.heart);
                var heartLevel = heartMoves ? destination : source;
                var heartPos = heartMoves ? transform.apply(entry.heart) : entry.heart;
                if (!(heartLevel.getBlockEntity(heartPos) instanceof HeartBlockEntity heart)) continue;
                var module = heart.modules().find(entry.module);
                if (module == null) continue;
                var stored = transferable(module).stream().filter(a -> a.group().equals(entry.group) && a.index() == entry.index).findFirst().orElse(null);
                if (stored == null) continue;
                var pos = transform.apply(entry.source); var body = Sable.HELPER.getContaining(destination, pos);
                if (body == null || destination != heartLevel) {
                    invalidate(module, stored); heart.modules().changed(); heart.setChanged(); continue;
                }
                var direction = transform.getRotation().rotate(stored.anchor().face());
                if (replace(module, entry.group, entry.index,
                        new ModuleAnchor(body.getUniqueId(), pos.subtract(body.getPlot().getCenterBlock()), direction))) {
                    heart.modules().changed(); heart.setChanged();
                }
            }
        }
    }
    // Move conditions have their own body-relative marks. The obstacle box is
    // core-relative and must stay in place, even when a limb is released.
    private static List<VirtualModule.StoredAnchor> transferable(VirtualModule module) {
        if (!module.type().equals("move_set")) return module.storedAnchors();
        var marks = new ArrayList<>(module.storedAnchors());
        var moves = module.moveSet().moves();
        for (int i = 0; i < moves.size(); i++) {
            var rules = moves.get(i).config();
            if (rules.damageMark() != null)
                marks.add(new VirtualModule.StoredAnchor(MoveRules.DAMAGE_MARK, i, rules.damageMark()));
            if (rules.groundMark() != null)
                marks.add(new VirtualModule.StoredAnchor(MoveRules.GROUND_MARK, i, rules.groundMark()));
        }
        return marks;
    }

    private static boolean replace(VirtualModule module, String group, int index, ModuleAnchor mark) {
        if (module.type().equals("move_set") && module.moveSet().get(index) != null) {
            var rules = module.moveSet().get(index).config();
            if (group.equals(MoveRules.DAMAGE_MARK)) { rules.damageMark(mark); return true; }
            if (group.equals(MoveRules.GROUND_MARK)) { rules.groundMark(mark); return true; }
        }
        return module.replaceStoredAnchor(group, index, mark);
    }

    public static Batch capture(ServerLevel level, Iterable<BlockPos> blocks) {
        var moving = new HashSet<BlockPos>(); blocks.forEach(p -> moving.add(p.immutable()));
        var entries = new ArrayList<Entry>();
        for (var body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (body == null || body.isRemoved()) continue;
            for (var chunk : body.getPlot().getLoadedChunks()) for (var be : chunk.getChunk().getBlockEntities().values()) {
                if (!(be instanceof HeartBlockEntity heart) || heart.modules().all().isEmpty()) continue;
                for (var module : heart.modules().all()) for (var stored : transferable(module)) {
                    var anchor = stored.anchor();
                    var owner = anchor.body(heart); if (owner == null) continue;
                    var pos = anchor.position(owner);
                    if (moving.contains(pos)) entries.add(new Entry(heart.getBlockPos(), module.id(), stored.group(), stored.index(), pos));
                }
            }
        }
        return new Batch(level, moving, entries);
    }
    public static void replaced(ServerLevel level, BlockPos pos) {
        if (Sable.HELPER.getContaining(level, pos) == null) return;
        for (var heart : SableBodyProbe.findConnectedHearts(level, pos)) for (var module : heart.modules().all()) {
            var input = module.powerInput();
            var inputBody = input == null ? null : input.body(heart);
            if (inputBody != null && input.position(inputBody).equals(pos)) {
                module.powerInput(null);
                heart.modules().changed();
                heart.setChanged();
            }
            var watched = module.watchedPart();
            var watchedBody = watched == null ? null : watched.body(heart);
            if (watchedBody != null && watched.position(watchedBody).equals(pos)) {
                module.watchedPart(null); heart.modules().changed(); heart.setChanged();
            }
            if (module.type().equals("armor")) {
                if (invalidateArmorMarks(heart, module, pos)) { heart.modules().changed(); heart.setChanged(); }
                continue;
            }
            // Step sensors follow the entire attached body, even if the picked block was removed.
            if (module.type().equals(VirtualModule.STEP_ASSIST) || module.invalidated()) continue;
            boolean wireless = module.type().equals("wireless_redstone");
            boolean changed = false;
            var anchors = module.anchors();
            for (int i = 0; i < anchors.size(); i++) {
                var anchor = anchors.get(i);
                var body = anchor.body(heart);
                if (body != null && anchor.position(body).equals(pos)) {
                    if (wireless) changed |= module.invalidateRedstoneFace(i);
                    else { module.invalidate(); changed = true; break; }
                }
            }
            if (changed) { heart.modules().changed(); heart.setChanged(); }
        }
    }

    private static boolean invalidateArmorMarks(HeartBlockEntity heart, VirtualModule module, BlockPos pos) {
        boolean changed = false;
        for (var stored : module.storedAnchors()) {
            var anchor = stored.anchor();
            var body = anchor.body(heart);
            if (body != null && anchor.position(body).equals(pos)) changed |= module.invalidateArmorAnchor(stored.group());
        }
        return changed;
    }

    /** A released body may later be reattached. Old module marks must not resume controlling it. */
    public static void released(HeartBlockEntity heart, Set<java.util.UUID> bodies) {
        boolean changed = false;
        for (var module : heart.modules().all()) {
            if (module.powerInput() != null && bodies.contains(module.powerInput().bodyId())) {
                module.powerInput(null);
                changed = true;
            }
            var watch = module.watchedPart();
            if (watch != null && bodies.contains(watch.bodyId())) {
                module.watchedPart(null);
                changed = true;
            }
            if (module.type().equals(VirtualModule.STEP_ASSIST)) {
                var kept = module.anchors().stream().filter(a -> !bodies.contains(a.bodyId())).toList();
                if (kept.size() != module.anchors().size()) {
                    module.anchors(kept);
                    changed = true;
                }
                continue;
            }
            for (var stored : transferable(module)) {
                if (bodies.contains(stored.anchor().bodyId())) changed |= invalidate(module,stored);
            }
        }
        if (changed) heart.modules().changed();
    }

    private static boolean invalidate(VirtualModule module, VirtualModule.StoredAnchor stored) {
        if (stored.group().equals(VirtualModule.POWER_INPUT)) {
            module.powerInput(null);
            return true;
        }
        if (module.type().equals("move_set") && (stored.group().equals(MoveRules.DAMAGE_MARK)
                || stored.group().equals(MoveRules.GROUND_MARK)))
            return replace(module, stored.group(), stored.index(), null);
        if (module.type().equals(VirtualModule.STEP_ASSIST)) return false;
        if (module.type().equals("armor") && (stored.group().equals("Anchors") || stored.group().equals(ArmorWeakPoint.RECTANGLE_ANCHORS)))
            return module.invalidateArmorAnchor(stored.group());
        if (module.type().equals("wireless_redstone") && stored.group().equals("Anchors"))
            return module.invalidateRedstoneFace(stored.index());
        module.invalidate();
        return true;
    }
}
