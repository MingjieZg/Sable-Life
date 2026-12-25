package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Only the position controller yields to Travel. Rotation uses the ordinary facing arbitration. */
final class RelativeFollow {
    static final String TYPE = "relative_follow";
    private List<VirtualModule> modules;
    private VirtualModule yawOwner,pitchOwner;
    private Vec3 yawLook,pitchLook;
    private boolean ownsHeight;

    void reset() {
        modules = null;
        yawOwner=pitchOwner=null;
        yawLook=pitchLook=null;
        ownsHeight = false;
    }

    boolean controlsHeight() { return ownsHeight; }
    Vec3 direction(VirtualModule m) { return m==yawOwner ? yawLook : m==pitchOwner ? pitchLook : null; }

    private static Vec3 front(LivingEntity target) {
        if (target instanceof ModuleTargets.LifeTarget life) {
            var core = life.core();
            var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(core.getLevel(), core.getBlockPos());
            if (body != null) return dev.sablelife.attack.ContactBox.rotate(
                    new org.joml.Quaterniond(body.logicalPose().orientation()), new Vec3(0,0,-1));
        }
        return target.getLookAngle();
    }

    void tick(HeartBlockEntity heart, boolean busy, boolean teleport, boolean lifted) {
        yawOwner=pitchOwner=null;
        ownsHeight = false;
        if (teleport || !heart.operational() || !heart.wireless().master()
                || !(heart.getLevel() instanceof ServerLevel level)) return;
        if (modules == null) modules = heart.modules().all().stream().filter(m -> TYPE.equals(m.type())).toList();
        boolean positionTaken = busy;
        for (var m : modules) {
            boolean translate = !positionTaken && m.value("followMode") != 1;
            boolean rotates=m.value("followMode")!=0;
            boolean yaw=rotates && yawOwner==null && m.value("facingHorizontal")==1;
            boolean pitch=rotates && pitchOwner==null && m.value("facingVertical")==1;
            boolean rotate=yaw || pitch;
            if ((!translate && !rotate) || !HeartModules.triggered(m, heart) || m.anchors().isEmpty()) continue;
            var mark = m.anchors().getFirst().world(heart, false);
            if (mark == null) continue;
            var target = ModuleAutoFacing.selectTarget(level, heart, m, mark);
            if (target == null) continue;
            var view = front(target);
            if (yaw) { yawOwner=m; yawLook=view; }
            if (pitch) { pitchOwner=m; pitchLook=view; }
            if (!translate) continue;
            positionTaken = true;
            var flat = GravityTravel.horizontal(view).normalize();
            if (flat.lengthSqr() < .5) flat = Vec3.directionFromRotation(0, target.getYRot());
            var right = flat.cross(new Vec3(0,1,0));
            int height = (int)m.value("followHeight");
            var goal = SableBodyProbe.toWorld(level, target.position())
                    .add((height == 2 ? view : flat).scale(m.value("followForward")))
                    .add(right.scale(m.value("followRight"))).add(0,m.value("followUp"),0);
            var hover = heart.modules().hoverAnchor();
            boolean freeY = height == 0 || hover.locksY() || lifted;
            var delta = goal.subtract(mark);
            if (freeY) delta = GravityTravel.horizontal(delta);
            if (hover.blocksTranslation(delta) || !Double.isFinite(delta.lengthSqr())) continue;
            ownsHeight = !freeY;
            if (delta.length() <= m.value("followTolerance") && freeY) continue;
            double length = delta.length() <= m.value("followTolerance") ? 0
                    : Math.min(delta.length(), m.value("followSpeed") / 20);
            var step = delta.normalize().scale(length);
            var bodies = LinearMovementGeometry.capture(heart);
            if (bodies.isEmpty()) continue;
            if (m.value("followSlide") == 0) {
                if (LinearMovementGeometry.clear(level, bodies, Vec3.ZERO, step, true))
                    LinearMovementGeometry.move(level, bodies, step, freeY);
            } else {
                var safe = slide(level, bodies, step, delta, freeY);
                if (safe != null) LinearMovementGeometry.move(level, bodies, safe, freeY);
            }
        }
    }

    // Test combined displacements from the same pose. Never add independently cleared
    // steps together: that could cut through a corner. Cap each projection at the original speed and remaining distance.
    private static Vec3 slide(ServerLevel level, List<LinearMovementGeometry.Body> bodies, Vec3 step, Vec3 delta, boolean freeY) {
        if (LinearMovementGeometry.clearFollow(level,bodies,step)) return step;
        int axes = (step.x != 0 ? 1 : 0) | (step.y != 0 ? 2 : 0) | (step.z != 0 ? 4 : 0);
        double best = 0;
        Vec3 result = null;
        for (int mask=axes; mask>0;) {
            mask = (mask-1) & axes;
            if (mask==0 || CollisionWorkBudget.exhausted(level)) break;
            // Project before clamping, so a distant goal behind a wall cannot starve
            // the remaining vertical or lateral correction as we approach the offset.
            var remaining = new Vec3((mask&1)!=0 ? delta.x : 0, (mask&2)!=0 ? delta.y : 0, (mask&4)!=0 ? delta.z : 0);
            if (remaining.lengthSqr() <= best) continue;
            var candidate = remaining.lengthSqr()<=step.lengthSqr() ? remaining
                    : remaining.normalize().scale(step.length());
            if (LinearMovementGeometry.clearFollow(level,bodies,candidate)) {
                result = candidate;
                best = remaining.lengthSqr();
            }
        }
        // Only a height-controlling follow may brake gravity while waiting at a wall.
        if (result==null && !freeY && axes!=0 && !CollisionWorkBudget.exhausted(level)
                && LinearMovementGeometry.clearFollow(level,bodies,Vec3.ZERO)) return Vec3.ZERO;
        return result;
    }
}
