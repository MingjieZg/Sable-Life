package dev.sablelife.module;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Fractions of the original segment remain comparable after a moving plot's inverse transform. */
public final class ContactRay {
    public record Hit(double distance, boolean complete) {
        public boolean detected() { return complete && Double.isFinite(distance); }
    }
    private static final double EPS = 1e-7;
    private static final double MISS = Double.POSITIVE_INFINITY;
    private static final Hit UNKNOWN = new Hit(MISS, false);

    static Vec3 direction(VirtualModule module, ContactSensorGeometry.Frame frame) {
        var normal = Vec3.atLowerCornerOf(module.anchors().getFirst().face().getNormal());
        return ContactBox.rotate(frame.rotation(), normal).normalize();
    }

    public static Hit query(ServerLevel level, HeartBlockEntity core, VirtualModule module) {
        return query(level, core, module, ContactSensorQuery.work(level));
    }

    static Hit preview(ServerLevel level, HeartBlockEntity core, VirtualModule module) {
        return query(level, core, module, ContactSensorQuery.previewWork(level));
    }

    private static Hit query(ServerLevel level, HeartBlockEntity core, VirtualModule module, ContactSensorQuery.Work work) {
        var f = ContactSensorGeometry.frame(core, module);
        var start = f.center();
        double range = module.value("rayRange");
        var end = start.add(direction(module, f).scale(range));
        if (!PhysicsModuleSupport.finite(start) || !PhysicsModuleSupport.finite(end)) return UNKNOWN;
        var trace = new Trace(level, work, module.value("contactDetectTerrain") == 1, module.value("contactDetectLiquid") == 1);
        trace.scan(start, end, null);
        if (module.value("contactDetectStructures") == 1) {
            var bounds = new AABB(start, end).inflate(EPS);
            var own = ContactSensorQuery.ownBodies(level, core, bounds);
            var container = SubLevelContainer.getContainer(level);
            int count = 0;
            if (container != null) for (var body : container.queryIntersecting(new BoundingBox3d(bounds))) {
                if (++count > 64 || !trace.work.spend()) return UNKNOWN;
                if (!ContactSensorQuery.include(level, core, module, body, own)) continue;
                var plot = body.getPlot().getBoundingBox();
                if (plot == null) continue;
                var pose = body.logicalPose();
                trace.scan(pose.transformPositionInverse(start), pose.transformPositionInverse(end),
                        new AABB(plot.minX(),plot.minY(),plot.minZ(),plot.maxX()+1.,plot.maxY()+1.,plot.maxZ()+1.));
            }
        }
        if (trace.unknown <= trace.nearest) return UNKNOWN;
        return new Hit(trace.selected ? Math.clamp(trace.nearest,0,1)*range : MISS, true);
    }

    private static final class Trace {
        final ServerLevel level;
        final ContactSensorQuery.Work work;
        final boolean terrain, liquids;
        double nearest = 1 + EPS, unknown = MISS;
        boolean selected;

        Trace(ServerLevel level, ContactSensorQuery.Work work, boolean terrain, boolean liquids) {
            this.level = level;
            this.terrain = terrain;
            this.work = work;
            this.liquids = liquids;
        }

        void scan(Vec3 start, Vec3 end, AABB plot) {
            var delta = end.subtract(start);
            if (!PhysicsModuleSupport.finite(delta) || delta.lengthSqr() > 4096.*4096.) { unknown = 0; return; }
            // Clip traversal only. Intersections still use the original segment, including scaled plots.
            Vec3 from = start, to = end;
            if (plot != null) {
                double entry = intersect(plot, start, delta);
                if (entry > nearest) return;
                double reverse = intersect(plot, end, delta.scale(-1));
                if (reverse == MISS) return;
                // Include endpoints even when a hit is exactly on a cell boundary.
                from = start.add(delta.scale(Math.max(0, entry - EPS)));
                to = start.add(delta.scale(Math.min(1, Math.min(nearest, 1 - reverse) + EPS)));
            }
            BlockGetter.traverseBlocks(from, to, this, (trace, pos) -> {
                if (plot != null && !plot.contains(pos.getCenter())) return null;
                var cell = new AABB(pos);
                double entry = intersect(cell, start, delta);
                if (entry == MISS) return null;
                if (entry > nearest) return true;
                if (!work.spend()) { unknown = Math.min(unknown, entry); return true; }
                if (level.isOutsideBuildHeight(pos)) return null;
                if (!level.hasChunkAt(pos)) { unknown = Math.min(unknown,entry); return true; }
                var state = level.getBlockState(pos);
                if (state.isAir()) return null;
                for (var box : state.getCollisionShape(level,pos).toAabbs()) {
                    double t = intersect(box.move(pos),start,delta);
                    if (t <= nearest) {
                        nearest = t;
                        selected = plot != null || terrain;
                    }
                }
                if (liquids && plot == null && Math.abs(delta.y) > EPS) {
                    var fluid = state.getFluidState();
                    if (!fluid.isEmpty() && !level.getFluidState(pos.above()).getType().isSame(fluid.getType())
                            && level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()) {
                        double t = (pos.getY()+fluid.getHeight(level,pos)-start.y)/delta.y;
                        var p = start.add(delta.scale(t));
                        if (t >= -EPS && t < nearest && p.x >= cell.minX && p.x < cell.maxX && p.z >= cell.minZ && p.z < cell.maxZ) {
                            nearest = t; selected = true;
                        }
                    }
                }
                return null;
            }, trace -> false);
        }
    }

    // Closed interval, including a mark touching the surface and an exact hit at the far end.
    private static double intersect(AABB box, Vec3 from, Vec3 delta) {
        double lo = 0, hi = 1 + EPS;
        for (var axis : net.minecraft.core.Direction.Axis.values()) {
            double d = delta.get(axis), x = from.get(axis);
            if (Math.abs(d) < EPS) {
                if (x < box.min(axis) || x > box.max(axis)) return MISS;
            } else {
                double a = (box.min(axis) - x) / d, b = (box.max(axis) - x) / d;
                lo = Math.max(lo, Math.min(a,b)); hi = Math.min(hi, Math.max(a,b));
                if (lo > hi) return MISS;
            }
        }
        return lo;
    }
    private ContactRay() {}
}
