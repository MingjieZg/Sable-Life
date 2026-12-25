package dev.sablelife.module;

import dev.sablelife.attack.AttackVolume;
import dev.sablelife.sense.SensorGeometry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.*;

/** One continuous sheet per impact, independent of client particles and their density. */
final class FlameSpread {
    private static final int MAX_SHEETS = 16;
    private final List<Sheet> sheets = new ArrayList<>();

    static boolean enabled(VirtualModule m) {
        return m.value("surfaceSpread") == 1 && m.value("spreadDamage") == 1;
    }

    void clear(boolean complete) {
        for (var sheet : sheets) sheet.finish(complete);
        sheets.clear();
    }

    boolean empty() { return sheets.isEmpty(); }

    void impact(ServerLevel world, VirtualModule m, BlockHitResult hit, Vec3 incoming, MoveOutcome.Run run) {
        if (!enabled(m) || hit.isInside()) return;
        var face = SurfaceFlight.contact(world, hit);
        if (incoming.dot(face.normal()) >= 0) return;
        var settings = SurfaceSpread.of(m);
        Vec3 base = face.point().add(face.normal().scale(.001));
        Vec3 origin = face.point().add(face.normal().scale(Math.max(.001, settings.lift())));
        if (!clearPath(world, base, origin)) return;
        long now = world.getGameTime();
        double speed = m.value("flameSpeed");
        int period = Math.max(2, (int)Math.ceil(.4 / speed));
        for (var sheet : sheets) {
            if (now - sheet.last <= period && sheet.run == run && sheet.origin.distanceToSqr(origin)<1e-8
                    && sheet.normal.dot(face.normal())>.999999 && sheet.incoming.distanceToSqr(incoming)<1e-8
                    && sheet.settings.equals(settings) && sheet.speed == speed) {
                sheet.last = now;
                return;
            }
        }
        if (sheets.size() >= MAX_SHEETS) sheets.removeFirst().finish(false);
        sheets.add(new Sheet(origin, face.normal(), incoming, settings, speed, now, run));
    }

    void tick(ServerLevel world, VirtualModule m, java.util.function.Consumer<Sheet> apply) {
        if (!enabled(m)) { clear(false); return; }
        long now = world.getGameTime();
        for (var it = sheets.iterator(); it.hasNext();) {
            var sheet = it.next();
            if (now <= sheet.first) continue;
            sheet.outer = sheet.radius(now - sheet.first);
            sheet.inner = sheet.radius(now - sheet.last - 1);
            if (sheet.outer > sheet.inner) apply.accept(sheet);
            if (now - sheet.last >= Math.min(12800, sheet.duration)) {
                sheet.finish(true);
                it.remove();
            }
        }
    }

    private static boolean clearPath(ServerLevel world, Vec3 start, Vec3 end) {
        return SensorGeometry.loadedRay(world, start, end)
                && world.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,
                (net.minecraft.world.entity.Entity)null)).getType() == HitResult.Type.MISS;
    }

    static final class Sheet {
        private final Vec3 origin, normal, incoming, axis;
        private final SurfaceSpread settings;
        private final double speed, duration, cosAngle;
        private final long first;
        private long last;
        private double outer, inner;
        private final MoveOutcome.Run run;
        final MoveOutcome.Attempt outcome;

        Sheet(Vec3 origin, Vec3 normal, Vec3 incoming, SurfaceSpread settings, double speed, long now, MoveOutcome.Run run) {
            this.origin = origin;
            this.normal = normal;
            this.incoming = incoming;
            this.settings = settings;
            this.speed = speed;
            this.first = this.last = now;
            this.run = run;
            outcome = run == null ? null : run.attempt();
            if (outcome != null) outcome.start();
            duration = SurfaceFlight.duration(settings, speed);
            axis = SurfaceFlight.axis(incoming, normal);
            cosAngle = Math.cos(SurfaceFlight.halfAngle(incoming, normal, settings.amount()/100));
        }

        private void finish(boolean complete) {
            if (outcome == null) return;
            if (complete) outcome.resolve();
            else outcome.abandon();
        }

        private double radius(long age) {
            return settings.distance() * SurfaceFlight.fraction(settings, Math.clamp(age/duration,0,1));
        }

        Vec3 origin() { return origin; }

        AttackVolume volume() {
            // Keep the broad phase aligned to the surface, not the jet direction.
            Vec3 u = ParticlePattern.side(normal);
            return new AttackVolume(origin,u.scale(outer),normal.scale(.25),normal.cross(u).scale(outer));
        }

        float damage(ServerLevel world, VirtualModule m, Vec3 point, double halfThickness) {
            var delta = point.subtract(origin);
            double height = delta.dot(normal);
            if (Math.abs(height) > halfThickness + .25) return 0;
            Vec3 planar = delta.subtract(normal.scale(height));
            double r = planar.length();
            if (r > outer || inner>0 && r<=inner) return 0;
            if (planar.dot(axis) + 1e-6 < r * cosAngle) return 0;
            double factor = 1 - m.value("spreadFalloff") / 100 * r / settings.distance();
            if (factor <= 0 || !clearPath(world,origin,origin.add(planar))
                    || Math.abs(height)>.001 && !clearPath(world,origin,point)) return 0;
            return (float)(m.value("damage") * m.value("spreadMultiplier") / 100 * factor);
        }

        double extent(AABB box) {
            return .5 * (Math.abs(normal.x)*box.getXsize()+Math.abs(normal.y)*box.getYsize()+Math.abs(normal.z)*box.getZsize());
        }
    }
}
