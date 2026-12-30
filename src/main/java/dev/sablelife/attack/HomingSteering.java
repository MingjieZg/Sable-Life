package dev.sablelife.attack;

import net.minecraft.world.phys.Vec3;

final class HomingSteering {
    private HomingSteering() {}

    static Vec3 next(Vec3 velocity, Vec3 deployment, Vec3 aim, double distance,
                     double speed, double tracking, boolean launching) {
        double step = Math.min(speed, distance);
        if (launching && deployment.lengthSqr() > 1e-8) return deployment.normalize().scale(step);
        var desired = aim.normalize();
        if (velocity.lengthSqr() < 1e-8) return desired.scale(step);
        var forward = velocity.normalize();
        if (desired.lengthSqr() < 1e-8) return forward.scale(step);
        double dot = Math.clamp(forward.dot(desired), -1.0, 1.0);
        double turn = Math.toRadians(4 + 18 * tracking);
        if (dot >= Math.cos(turn)) return desired.scale(step);

        // Follow the shortest arc on the unit sphere. A target directly behind needs a stable turn plane.
        var tangent = desired.subtract(forward.scale(dot));
        if (tangent.lengthSqr() < 1e-8) {
            var axis = Math.abs(forward.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            tangent = axis.subtract(forward.scale(forward.dot(axis)));
        }
        // Tighten the turning radius near the target so fast shots do not orbit it.
        step = Math.min(step, distance * Math.sin(turn) * .75);
        return forward.scale(Math.cos(turn)).add(tangent.normalize().scale(Math.sin(turn))).scale(step);
    }
}
