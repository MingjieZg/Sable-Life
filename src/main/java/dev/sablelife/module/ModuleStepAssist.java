package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.LinearMovementGeometry.Body;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** A passive step requires actual horizontal progress. Never supply forward thrust or change yaw. */
public final class ModuleStepAssist {
    private long ready, lastTick = Long.MIN_VALUE;
    private Vec3 previous, motion = Vec3.ZERO, lastStep;
    private UUID active, foot;
    private boolean physical, appliedLift;
    private Vec3 attemptOrigin, attemptDirection;
    private double attemptTop;
    private boolean movedSinceAttempt;
    private final HashMap<UUID, StepImpulse> contacts = new HashMap<>();
    private final HashSet<UUID> stepped = new HashSet<>();
    private final HashSet<UUID> failedPhysics = new HashSet<>();
    private double remaining, targetY;
    private int settling;
    private double lastTop = Double.NEGATIVE_INFINITY;
    private Vec3 lastDirection;
    private int lowerTicks;
    private int ticks;

    boolean appliedLift() { return appliedLift; }

    // Only a lift that actually reached the lip suppresses future contacts on that ledge.
    // An aborted approach still pays the cooldown and must travel before another try.
    private void rememberLift(double top, UUID id) {
        boolean sameSlope = lastDirection != null && attemptDirection.dot(lastDirection) > .5;
        if (sameSlope && top < lastTop - .04) return;
        if (!sameSlope || top > lastTop + .04) stepped.clear();
        if (id != null) stepped.add(id);
        lastStep = attemptOrigin;
        lastDirection = attemptDirection;
        lastTop = top;
        lowerTicks = 0;
    }

    void clear() {
        lastTick = Long.MIN_VALUE;
        ready = 0;
        previous = lastStep = lastDirection = null;
        attemptOrigin = attemptDirection = null;
        movedSinceAttempt = appliedLift = false;
        lastTop = Double.NEGATIVE_INFINITY;
        lowerTicks = 0;
        motion = Vec3.ZERO;
        active = foot = null;
        contacts.clear();
        stepped.clear();
        failedPhysics.clear();
        ticks = settling = 0;
    }

    VirtualModule select(HeartBlockEntity heart, List<VirtualModule> modules) {
        VirtualModule winner = null;
        for (var m : modules) {
            if (winner != null && m.value("trigger") != 4) continue;
            if (m.value("stepLift") == 1 && failedPhysics.contains(m.id())) continue;
            if (HeartModules.triggered(m, heart)) {
                winner = m;
                if (m.value("trigger") == 4) break;
            }
        }
        return winner;
    }

    void tick(HeartBlockEntity heart, VirtualModule winner) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now == lastTick) return;
        if (lastTick != now - 1) clear();
        lastTick = now;
        appliedLift = false;
        if (winner == null || !(Sable.HELPER.getContaining(level, heart.getBlockPos()) instanceof ServerSubLevel root)) {
            previous = null;
            contacts.clear();
            ticks = settling = 0;
            motion = Vec3.ZERO;
            return;
        }
        var p = root.logicalPose().position();
        var position = new Vec3(p.x(), p.y(), p.z());
        var delta = previous == null ? Vec3.ZERO : GravityTravel.horizontal(position.subtract(previous));
        previous = position;
        boolean usePhysics = winner.value("stepLift") == 1;
        if (!winner.id().equals(active) || usePhysics != physical || delta.lengthSqr() > 4 || !Double.isFinite(delta.lengthSqr())) {
            // A mode switch cancels the old lift without bypassing the shared cooldown.
            contacts.clear();
            physical = usePhysics;
            active = winner.id();
            ticks = settling = 0;
            motion = Vec3.ZERO;
            return;
        }
        // Smooth gait wobble at the root. A swinging leg cannot nominate its own travel direction.
        motion = motion.scale(.55).add(delta.scale(.45));
        if (!movedSinceAttempt && attemptOrigin != null
                && GravityTravel.horizontal(position.subtract(attemptOrigin)).lengthSqr() >= .25 * .25)
            movedSinceAttempt = true;
        boolean starting = ticks == 0 && settling == 0;
        if (starting && (now < ready || motion.lengthSqr() < .000225 || delta.dot(motion) <= 0
                || attemptOrigin != null && !movedSinceAttempt)) return;
        var bodies = LinearMovementGeometry.capture(heart);
        var physics = SubLevelPhysicsSystem.get(level);
        if (bodies.isEmpty() || physics == null || !level.getServer().isRunning()) { ticks = settling = 0; return; }
        var selected = new HashSet<UUID>();
        boolean manual = winner.value("stepScope") == 1;
        if (manual) for (var a : winner.anchors()) selected.add(a.bodyId());
        boolean checkCeiling = winner.value("stepCeiling") == 1 || heart.isControlCore();
        if (starting) {
            contacts.clear();
            // Freeze the extra lift for this attempt. Detection and repeat suppression use the actual ledge.
            double extra = winner.value(ModuleFields.STEP_EXTRA);
            var budget = CollisionWorkBudget.begin(level);
            double rise = 0, top = Double.NEGATIVE_INFINITY, support = Double.NEGATIVE_INFINITY;
            Vec3 direction = motion.normalize();
            boolean sameSlope = lastDirection != null && direction.dot(lastDirection) > .5;
            for (var body : bodies) {
                if (manual && !selected.contains(body.body().getUniqueId())) continue;
                var result = detect(level, body, direction, delta.length(), winner, budget);
                if (result == null) return;
                support = Math.max(support, result.support);
                var id = body.body().getUniqueId();
                if (result.rise <= 0) continue;
                if (sameSlope && result.top() <= lastTop + .04
                        && (!physical || result.top() < lastTop - .04 || stepped.contains(id))) continue;
                if (physical) {
                    var point = body.body().logicalPose().transformPositionInverse(result.contact);
                    contacts.put(id, new StepImpulse(point, result.top(), extra, body.rotation()));
                    rise = Math.max(rise, result.rise);
                }
                if (result.top() > top) {
                    top = result.top();
                    if (!physical) rise = result.rise;
                    foot = id;
                }
            }
            // Rear feet can meet the same ledge much later. Only rearm lower steps after
            // the machine has travelled clear and settled back onto a lower surface.
            if (Double.isFinite(support) && support < lastTop - .1 && lastStep != null
                    && GravityTravel.horizontal(position.subtract(lastStep)).lengthSqr() > 4) {
                if (++lowerTicks >= 10) lastTop = Double.NEGATIVE_INFINITY;
            } else lowerTicks = 0;
            if (rise <= 0) return;
            rise += extra;
            // The first incremental lift is already covered by this full sweep.
            if (checkCeiling && !LinearMovementGeometry.clearLift(level, bodies, rise)) return;
            attemptTop = top;
            attemptDirection = direction;
            attemptOrigin = position;
            movedSinceAttempt = false;
            lowerTicks = 0;
            remaining = rise;
            targetY = position.y + rise;
            ticks = (int)winner.value("stepDuration");
            ready = now + (int)winner.value("stepCooldown");
        } else if (!physical && (manual && !selected.contains(foot)
                || bodies.stream().noneMatch(b -> b.body().getUniqueId().equals(foot)))) {
            ticks = settling = 0;
            return;
        }
        if (physical) {
            try {
                liftContacts(level, bodies, checkCeiling && !starting, manual, selected);
            } catch (LinkageError | RuntimeException ex) {
                failedPhysics.add(winner.id());
                contacts.clear();
                ticks = settling = 0;
                com.mojang.logging.LogUtils.getLogger().warn(
                        "Sable Life suspended physical lift for Step Assist {} at {} after a physics failure",
                        winner.id(), heart.getBlockPos(), ex);
            }
            return;
        }
        // Gravity acts between physics ticks. Track actual progress, compensating at most
        // one small fall per tick. Briefly bridge the edge without powering a second step.
        if (targetY - position.y <= .08) rememberLift(attemptTop, null);
        double increment = ticks > 0 ? remaining / ticks : 0;
        double correction = Math.clamp(targetY - remaining - position.y, -increment, .03);
        double dy = increment + correction;
        if (ticks > 0) {
            remaining -= increment;
            if (--ticks == 0) settling = 4;
        } else {
            settling--;
            if (targetY - position.y > .16) { settling = 0; return; }
        }
        if (dy <= .00001) return;
        var raised = LinearMovementGeometry.forcedDestination(bodies, bodies, new Vec3(0, dy, 0));
        if (!LinearMovementGeometry.loadedDestination(level, raised)
                || checkCeiling && !starting && !LinearMovementGeometry.clearLift(level, bodies, dy)) {
            ticks = settling = 0;
            return;
        }
        GravityTravel.applyLift(level, physics, raised);
        appliedLift = true;
    }

    private void liftContacts(ServerLevel level, List<Body> bodies, boolean checkCeiling,
                              boolean manual, java.util.Set<UUID> selected) {
        if (!LinearMovementGeometry.loadedDestination(level, bodies)
                || ticks > 0 && checkCeiling && !LinearMovementGeometry.clearLift(level, bodies, Math.min(remaining, .3))) {
            ticks = settling = 0;
            contacts.clear();
            return;
        }
        boolean lifting = false;
        for (var body : bodies) {
            var id = body.body().getUniqueId();
            var contact = contacts.get(id);
            if (contact == null) continue;
            if (manual && !selected.contains(id) || !contact.lift(body, ticks)) contacts.remove(id);
            else {
                lifting = true;
                appliedLift = true;
                if (contact.reached()) rememberLift(contact.ledge(), id);
            }
        }
        if (ticks > 0) {
            if (--ticks == 0) settling = 4;
        } else settling--;
        if (!lifting || ticks == 0 && settling == 0) {
            ticks = settling = 0;
            contacts.clear();
        }
    }

    private record Detection(double support, double rise, Vec3 contact) {
        double top() { return support + rise; }
    }
    private static final Detection AIRBORNE = new Detection(Double.NEGATIVE_INFINITY, 0, null);

    public static double probe(ServerLevel level, Body body, Vec3 direction, VirtualModule m, CollisionWorkBudget.Budget budget) {
        var result = detect(level, body, direction.normalize(), 0, m, budget);
        return result == null ? -1 : result.rise;
    }

    private static Detection detect(ServerLevel level, Body body, Vec3 direction, double travel,
                                    VirtualModule m, CollisionWorkBudget.Budget budget) {
        var b = body.box();
        double bottom = b.minY - .05;
        if (body.body().latestLinearVelocity.y > 1) return AIRBORNE;
        // A tilted, hollow foot's enclosing box can extend below the supporting surface.
        // Verify contact against the actual local shapes, never treat a buried block as a floor.
        double depth = Math.min(1.5, Math.max(.2, b.getYsize() * .45));
        var ground = GravityTravel.shapes(level, new AABB(b.minX, bottom - .18, b.minZ, b.maxX, bottom + depth, b.maxZ), budget);
        if (ground == null) return null;
        double support = Double.POSITIVE_INFINITY;
        int[] visits = {0};
        for (var box : ground) {
            if (box.maxY >= support || box.maxY > bottom + depth) continue;
            double x = Math.max(b.minX,box.minX), z = Math.max(b.minZ,box.minZ);
            double x1 = Math.min(b.maxX,box.maxX), z1 = Math.min(b.maxZ,box.maxZ);
            if (x1 - x < .02 || z1 - z < .02) continue;
            var exposed = GravityTravel.shapes(level, new AABB(x+.005,box.maxY+.001,z+.005,x1-.005,box.maxY+.04,z1-.005),budget);
            if (exposed == null) return null;
            if (!exposed.isEmpty()) continue;
            var contact = new AABB(x,box.maxY-.04,z,x1,box.maxY+.18,z1);
            var check = LinearMovementGeometry.bodyShapeCheck(level, body.body(), contact, budget, visits);
            if (check == LinearMovementGeometry.ShapeCheck.INCOMPLETE) return null;
            if (check == LinearMovementGeometry.ShapeCheck.OVERLAP) support = box.maxY;
        }
        if (!Double.isFinite(support)) return AIRBORNE;
        // Only commit when the next tick of travel (plus a small contact tolerance)
        // reaches the ledge. A long probe must not launch a slow walker across a gap.
        double reach = Math.min(m.value("stepAhead"), Math.clamp(travel + .08, .12, .45));
        double max = m.value("stepHeight");
        var advance = direction.scale(reach);
        var edge = b.inflate(.05, 0, .05).move(advance);
        var sweep = new AABB(edge.minX, support + .06, edge.minZ, edge.maxX, support + .35, edge.maxZ);
        var obstacles = GravityTravel.shapes(level, sweep, budget);
        if (obstacles == null) return null;
        double rise = 0;
        Vec3 point = Vec3.ZERO;
        int count = 0;
        for (var hit : obstacles) {
            if (hit.minY > support + .12 || hit.maxY <= support + .06) continue;
            // Move the obstacle back into the current pose to test the actual sole.
            // Inset the sides so sliding along a wall does not count as approaching it.
            var band = new AABB(hit.minX, Math.max(hit.minY, support + .06), hit.minZ,
                    hit.maxX, Math.min(hit.maxY, support + .35), hit.maxZ)
                    .deflate(Math.min(.02, hit.getXsize() * .2), 0, Math.min(.02, hit.getZsize() * .2));
            var next = LinearMovementGeometry.bodyShapeCheck(level, body.body(), band.move(advance.reverse()), budget, visits);
            if (next == LinearMovementGeometry.ShapeCheck.INCOMPLETE) return null;
            if (next == LinearMovementGeometry.ShapeCheck.CLEAR) continue;
            var behind = LinearMovementGeometry.bodyShapeCheck(level, body.body(), band.move(direction.scale(.12)), budget, visits);
            if (behind == LinearMovementGeometry.ShapeCheck.INCOMPLETE) return null;
            if (behind == LinearMovementGeometry.ShapeCheck.OVERLAP) continue;
            double left = Math.max(hit.minX, edge.minX), right = Math.min(hit.maxX, edge.maxX);
            double near = Math.max(hit.minZ, edge.minZ), far = Math.min(hit.maxZ, edge.maxZ);
            if (left >= right || near >= far) continue;
            double x = (left + right) * .5, z = (near + far) * .5;
            // Check the complete column, including the block immediately above the permitted height.
            var column = GravityTravel.shapes(level, new AABB(x-.001, support+.06, z-.001, x+.001, support+max+1, z+.001), budget);
            if (column == null) return null;
            double top = hit.maxY;
            for (var shape : column) if (shape.minY <= top + .06) top = Math.max(top, shape.maxY);
            if (top > support + max + .001) return null;
            if (m.value("stepLanding") == 1) {
                double dx = direction.x * .25, dz = direction.z * .25;
                var landing = GravityTravel.shapes(level, new AABB(x+dx-.01, top-.04, z+dz-.01,
                        x+dx+.01, top+1, z+dz+.01), budget);
                if (landing == null) return null;
                boolean platform = false;
                for (var shape : landing) {
                    if (shape.maxY > top + .01) return null;
                    if (shape.maxY >= top - .04) platform = true;
                }
                if (!platform) return null;
            }
            if (top - support > rise) {
                rise = top - support;
                count = 0;
                point = Vec3.ZERO;
            }
            // Share the load across equally high contacts on a wide, flat leading edge.
            if (top - support == rise && m.value("stepLift") == 1) {
                point = point.add(x - advance.x, support, z - advance.z);
                count++;
            }
        }
        return new Detection(support, rise, count == 0 ? null : point.scale(1.0 / count));
    }
}
