package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.attack.ContactBox;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** Particle motion and the impact geometry shared with optional flame damage. */
public final class SurfaceFlight {
    private final SurfaceSpread settings;
    private Vec3 velocity;
    private Vec3 position;
    private Vec3 tangent;
    private double duration;
    private double elapsed;
    private double distance;
    private double progress;

    public SurfaceFlight(SurfaceSpread settings, Vec3 velocity, double ticks) {
        this.settings = settings;
        this.velocity = velocity;
        duration = ticks;
    }

    public Vec3 position() { return position; }
    public boolean spreading() { return tangent != null; }
    public float opacity() { return settings.fade() ? (float)(1 - progress * progress) : 1; }
    public int remaining() { return Math.clamp((int)Math.ceil(duration - elapsed), 0, 12800); }

    public static Vec3 direction(Vec3 incoming, Vec3 normal, double amount, double random) {
        Vec3 axis = axis(incoming, normal);
        double angle = (2 * random - 1) * halfAngle(incoming, normal, amount);
        return axis.scale(Math.cos(angle)).add(normal.cross(axis).scale(Math.sin(angle)));
    }

    record Contact(Vec3 point, Vec3 normal) {}

    static Contact contact(Level level, net.minecraft.world.phys.BlockHitResult hit) {
        Vec3 point = hit.getLocation();
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        var body = Sable.HELPER.getContaining(level, hit.getBlockPos());
        if (body != null) {
            point = body.logicalPose().transformPosition(point);
            normal = ContactBox.rotate(new Quaterniond(body.logicalPose().orientation()), normal).normalize();
        }
        return new Contact(point, normal);
    }

    static Vec3 axis(Vec3 incoming, Vec3 normal) {
        Vec3 ray = incoming.normalize();
        Vec3 projected = ray.subtract(normal.scale(ray.dot(normal)));
        return projected.lengthSqr() < 1e-8 ? ParticlePattern.side(normal) : projected.normalize();
    }

    static double halfAngle(Vec3 incoming, Vec3 normal, double amount) {
        double incidence = Math.clamp(-incoming.normalize().dot(normal), 0, 1);
        return Math.PI * amount * incidence * incidence;
    }

    static double duration(SurfaceSpread settings, double speed) {
        return settings.distance() / (speed * settings.speed() / 100.0 * (1 - settings.slowdown() / 200.0));
    }

    static double fraction(SurfaceSpread settings, double t) {
        double braking = settings.slowdown() / 100.0;
        return t * (1 - braking * t / 2) / (1 - braking / 2);
    }

    /** Sweep the next curved segment, then continue along the impact plane. */
    public boolean advanceCurve(Level level, Vec3 from, Vec3 target) {
        if (!spreading()) velocity=target.subtract(from);
        return advance(level,from,1);
    }

    public boolean advance(Level level, Vec3 from, double step) {
        step = Math.min(step, duration - elapsed);
        elapsed += step;
        Vec3 next;
        if (spreading()) {
            double t = elapsed / duration;
            progress = fraction(settings, t);
            double target = settings.distance() * progress;
            next = from.add(tangent.scale(target - distance));
            distance = target;
        } else {
            next = from.add(velocity.scale(step));
        }
        // A ray ending exactly on a face can miss it, then start inside it next tick.
        Vec3 end = spreading() ? next : next.add(velocity.normalize().scale(1e-5));
        var hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                (net.minecraft.world.entity.Entity)null));
        if (hit.getType() == HitResult.Type.MISS) {
            position = next;
            return elapsed < duration;
        }
        if (spreading() || hit.isInside()) return false;
        var contact = contact(level, hit);
        Vec3 normal = contact.normal();
        Vec3 point = contact.point();
        if (velocity.dot(normal) >= 0) return false;
        tangent = direction(velocity, normal, settings.amount() / 100.0, level.random.nextDouble());
        position = point.add(normal.scale(Math.max(.001, settings.lift())));
        if (settings.lift() > .01 && level.clip(new ClipContext(point.add(normal.scale(.001)), position,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (net.minecraft.world.entity.Entity)null))
                .getType() != HitResult.Type.MISS) return false;
        duration = duration(settings, velocity.length());
        elapsed = 0;
        return true;
    }
}
