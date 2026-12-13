package dev.sablelife.module;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.sablelife.module.LinearMovementGeometry.Body;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** One contact on a grounded body. Keep the point in plot space as the joint moves. */
final class StepImpulse {
    private final Vec3 point;
    private final double ledge, target;
    private final Quaterniond start;
    private final boolean extendedLift;
    private double lastSpeed, expectedVelocity, remainingBoost;
    private boolean reached;

    StepImpulse(Vec3 point, double ledge, double extra, Quaterniond start) {
        this.point = point;
        this.ledge = ledge;
        this.target = ledge + extra;
        this.extendedLift = extra > ModuleFields.LEGACY_STEP_EXTRA;
        this.start = start;
    }

    private static final double DT = PhysicsModuleSupport.DT;
    private static final double MAX_SPEED = 5.6;
    private static final double COAST_SPEED = 1.15;
    private static final double MAX_SPIN = .75;
    private static final double MAX_TILT = Math.toRadians(14);

    boolean reached() { return reached; }
    double ledge() { return ledge; }

    boolean lift(Body part, int ticks) {
        var body = part.body();
        if (body.isRemoved() || !PhysicsModuleSupport.finite(point)) return false;
        var handle = RigidBodyHandle.of(body);
        if (handle == null || !handle.isValid()) return false;
        var mass = body.getMassTracker();
        var center = mass.getCenterOfMass();
        if (center == null || !center.isFinite() || !Double.isFinite(mass.getMass()) || mass.getMass() <= 0) return false;
        var pose = body.logicalPose();
        double gap = target - pose.transformPosition(point).y;
        if (!Double.isFinite(gap)) return false;
        reached = gap <= .08;
        var velocity = handle.getLinearVelocity(new Vector3d());
        var spin = handle.getAngularVelocity(new Vector3d());
        if (!velocity.isFinite() || !spin.isFinite()) return false;

        // Damp roll and pitch only while stepping and briefly settling. A hard impact
        // can pitch the foot into the step faster than the upward impulse raises it.
        var up = part.rotation().transformInverse(new Vector3d(0,1,0));
        var initialUp = start.transformInverse(new Vector3d(0,1,0));
        double tilt = initialUp.angle(up);
        if (!Double.isFinite(tilt)) return false;
        double limit = ticks <= 1 ? .15 : MAX_SPIN;
        var horizontal = new Vector3d(spin.x,0,spin.z);
        var desired = new Vector3d(horizontal);
        if (desired.length() > limit) desired.normalize(limit);
        if (tilt > .05) {
            var restore = part.rotation().transform(initialUp).cross(0,1,0);
            if (restore.lengthSquared() > 1e-12)
                desired.add(restore.normalize(Math.min(1.5, 10 * (tilt - .05))));
        }
        if (!desired.isFinite()) return false;
        if (desired.distanceSquared(horizontal) > 1e-12)
            handle.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(desired).sub(horizontal));
        // Friction can disappear at the lip while several ticks' worth of lift remain.
        // Debit every observed loss against our contribution. Never credit outside forces.
        remainingBoost = Math.max(0, remainingBoost + Math.min(0, velocity.y - expectedVelocity));
        expectedVelocity = velocity.y;
        // With extra clearance, friction often disappears a tick before the target.
        // Limit that last free increment without cancelling motion from another source.
        if (remainingBoost > 0 && (gap <= 0 || extendedLift && velocity.y * DT >= gap)) {
            double coast = Math.max(COAST_SPEED, gap / DT);
            double trim = Math.min(remainingBoost, velocity.y) - coast;
            if (trim > 0 && velocity.y <= lastSpeed) {
                handle.addLinearAndAngularVelocity(new Vector3d(0,-trim,0), new Vector3d());
                remainingBoost -= trim;
                expectedVelocity -= trim;
            }
            if (gap <= 0) remainingBoost = 0;
            return true;
        }
        if (ticks <= 0 || gap <= 0 || tilt >= MAX_TILT) return true;

        // Friction against the riser can absorb most of the impulse. Compensate
        // only for measured losses beyond normal gravity, tapering near the lip.
        double drag = Math.clamp(lastSpeed - velocity.y - .55, 0., 2.1);
        double speed = Math.min(MAX_SPEED, Math.min(gap / (ticks * DT) + 1.25, Math.sqrt(20 * gap)) + 1.65 * drag);
        double change = Math.clamp(speed - velocity.y, 0., 4.5);
        lastSpeed = Math.min(speed, velocity.y + change);
        if (change <= 0) return true;
        var impulse = up.mul(change * mass.getMass());
        var arm = new Vector3d(point.x,point.y,point.z).sub(center);
        // A long lever or a light, narrow foot can flip the machine. Shift some of the
        // same impulse toward the center of mass to bound the additional angular speed.
        var angular = mass.getInverseInertiaTensor().transform(arm.cross(impulse, new Vector3d()));
        double available = Math.max(0, Math.min(limit, (MAX_TILT - tilt) / (ticks * DT))
                - desired.length());
        if (!angular.isFinite() || !impulse.isFinite()) return false;
        if (angular.length() > available) arm.mul(available / angular.length());
        handle.applyImpulseAtPoint(arm.add(center), impulse);
        expectedVelocity += change;
        remainingBoost += Math.max(0, expectedVelocity) - Math.max(0, velocity.y);
        return true;
    }
}
