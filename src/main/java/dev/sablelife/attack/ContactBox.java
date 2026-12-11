package dev.sablelife.attack;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Separating-axis test for a rotated body voxel against a living entity's axis-aligned hitbox. */
public final class ContactBox {
    private static final Vec3[] WORLD_AXES = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};

    private ContactBox() {}
    public static Vec3 rotate(Quaterniond rotation, Vec3 v) {
        var result = rotation.transform(new Vector3d(v.x, v.y, v.z));
        return new Vec3(result.x, result.y, result.z);
    }
    public static boolean intersects(Vec3 center, Vec3 half, Quaterniond rotation, AABB target) {
        Vec3[] axes = bodyAxes(rotation);
        Vec3 delta = target.getCenter().subtract(center);
        Vec3 extent = new Vec3(target.getXsize(), target.getYsize(), target.getZsize()).scale(0.5);
        for (var axis : axes) if (separated(axis, delta, axes, half, extent)) return false;
        for (var axis : WORLD_AXES) if (separated(axis, delta, axes, half, extent)) return false;
        for (var a : axes) for (var b : WORLD_AXES) if (separated(a.cross(b), delta, axes, half, extent)) return false;
        return true;
    }

    /** The entry axis of a translating box distinguishes a landing from hitting the side of a step. */
    public static boolean firstContactSupports(Vec3 center, Vec3 half, Quaterniond rotation, AABB target, Vec3 step) {
        Vec3[] body = bodyAxes(rotation);
        Vec3[] axes = new Vec3[15];
        System.arraycopy(body, 0, axes, 0, 3);
        System.arraycopy(WORLD_AXES, 0, axes, 3, 3);
        int index = 6;
        for (var a : body) for (var b : WORLD_AXES) axes[index++] = a.cross(b);

        var relative = center.subtract(target.getCenter());
        var targetHalf = new Vec3(target.getXsize(), target.getYsize(), target.getZsize()).scale(0.5);
        double entry = 0, exit = 1;
        boolean supports = false;
        for (var axis : axes) {
            double lengthSquared = axis.lengthSqr();
            if (lengthSquared < 1e-12) continue;
            double radius = projection(axis, body, half, targetHalf);
            double position = relative.dot(axis);
            double velocity = step.dot(axis);
            if (Math.abs(velocity) < 1e-10) {
                if (Math.abs(position) > radius + 1e-7) return false;
                continue;
            }
            double begin = (-radius - position) / velocity;
            double end = (radius - position) / velocity;
            double axisEntry = Math.min(begin, end);
            double upward = -Math.signum(velocity) * axis.y;
            boolean top = upward > 0 && upward * upward >= lengthSquared * 0.5;
            if (axisEntry > entry + 1e-7) {
                entry = axisEntry;
                supports = top;
            } else if (Math.abs(axisEntry - entry) <= 1e-7) {
                supports &= top;
            }
            exit = Math.min(exit, Math.max(begin, end));
            if (entry > exit + 1e-7) return false;
        }
        return supports;
    }

    private static Vec3[] bodyAxes(Quaterniond rotation) {
        return new Vec3[]{rotate(rotation, WORLD_AXES[0]), rotate(rotation, WORLD_AXES[1]), rotate(rotation, WORLD_AXES[2])};
    }

    private static boolean separated(Vec3 axis, Vec3 delta, Vec3[] axes, Vec3 half, Vec3 target) {
        if (axis.lengthSqr() < 1e-12) return false;
        return Math.abs(axis.dot(delta)) > projection(axis, axes, half, target) + 1e-7;
    }

    private static double projection(Vec3 axis, Vec3[] axes, Vec3 half, Vec3 target) {
        double bodyProjection = Math.abs(axis.dot(axes[0])) * half.x + Math.abs(axis.dot(axes[1])) * half.y + Math.abs(axis.dot(axes[2])) * half.z;
        double targetProjection = Math.abs(axis.x) * target.x + Math.abs(axis.y) * target.y + Math.abs(axis.z) * target.z;
        return bodyProjection + targetProjection;
    }
}
