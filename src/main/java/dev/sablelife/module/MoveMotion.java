package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.heart.HeartBlockEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** Shared movement telemetry for the current core and tick. A landing is an observed contact edge. */
final class MoveMotion {
    private static final int GROUNDED = 6, JUST_LANDED = 7;
    private static final int UNKNOWN = -1, AIR = 0, SUPPORT = 1;
    static final double TICKS_PER_SECOND = 20;
    // An ordinary maximum-speed Travel step is two blocks. Larger pose jumps are discontinuities.
    private static final double MAX_TRACKED_STEP = 4;
    private static final double MAX_TRACKED_TURN = 45;
    private static final double LEVEL_AXIS_TOLERANCE = 1e-6;

    private record Speed(double horizontal, double vertical, double turning) {}

    private static final class GroundState {
        long tick = Long.MIN_VALUE;
        int raw = UNKNOWN, stable = UNKNOWN;
        boolean landed;

        void sample(long now, int next, boolean consecutive) {
            landed = false;
            if (!consecutive || next == UNKNOWN) {
                stable = UNKNOWN;
            } else if (next == raw) {
                landed = stable == AIR && next == SUPPORT;
                stable = next;
            }
            tick = now;
            raw = next;
        }
    }

    private final Map<ModuleAnchor, GroundState> grounds = new HashMap<>();
    private long tick = Long.MIN_VALUE;
    private UUID bodyId;
    private Vec3 position;
    private Quaterniond rotation;
    private Speed speed;
    private boolean continuous;

    void clear() {
        tick = Long.MIN_VALUE;
        bodyId = null;
        position = null;
        rotation = null;
        speed = null;
        continuous = false;
        grounds.clear();
    }

    void observe(HeartBlockEntity heart, MoveRules rules, long now) {
        int mode = (int) rules.value(MoveRules.MOTION);
        if (mode == 0) return;
        sample(heart, now);
        if ((mode == GROUNDED || mode == JUST_LANDED) && rules.groundMark() != null)
            ground(heart, rules.groundMark(), now);
    }

    boolean ready(HeartBlockEntity heart, MoveRules rules, long now) {
        int mode = (int) rules.value(MoveRules.MOTION);
        if (mode == 0) return true;
        observe(heart, rules, now);
        if (mode == GROUNDED || mode == JUST_LANDED) {
            var state = grounds.get(rules.groundMark());
            return state != null && state.tick == now
                    && (mode == GROUNDED ? state.stable == SUPPORT : state.landed);
        }
        if (speed == null) return false;
        double threshold = rules.value(MoveRules.MOTION_THRESHOLD);
        return switch (mode) {
            case 1 -> speed.horizontal >= threshold;
            case 2 -> speed.horizontal <= threshold;
            case 3 -> speed.vertical > 0 && speed.vertical >= threshold;
            case 4 -> speed.vertical < 0 && -speed.vertical >= threshold;
            case 5 -> speed.turning >= threshold;
            default -> false;
        };
    }

    private void sample(HeartBlockEntity heart, long now) {
        if (tick == now) return;
        boolean following = tick != Long.MIN_VALUE && now == tick + 1;
        tick = now;
        continuous = false;
        speed = null;
        if (!(heart.getLevel() instanceof ServerLevel level)
                || !(Sable.HELPER.getContaining(level, heart.getBlockPos()) instanceof ServerSubLevel body)
                || body.isRemoved()) {
            bodyId = null;
            grounds.clear();
            return;
        }
        var pose = body.logicalPose();
        var nextPosition = new Vec3(pose.position().x(), pose.position().y(), pose.position().z());
        var nextRotation = new Quaterniond(pose.orientation());
        var id = body.getUniqueId();
        if (following && id.equals(bodyId) && finite(nextPosition) && nextRotation.isFinite()) {
            var step = nextPosition.subtract(position);
            if (trackedStep(step)) {
                continuous = true;
                var linear = body.latestLinearVelocity;
                double horizontal = Math.max(Math.hypot(step.x, step.z) * TICKS_PER_SECOND,
                        linear.isFinite() ? Math.hypot(linear.x, linear.z) : 0);
                double measuredY = step.y * TICKS_PER_SECOND;
                // Forced Travel moves a pose without retaining linear velocity.
                double vertical = linear.isFinite() && Math.abs(linear.y) > .015 ? linear.y : measuredY;
                double turning = turnRate(rotation, nextRotation, body.latestAngularVelocity);
                speed = new Speed(horizontal, vertical, turning);
            }
        }
        if (!continuous) grounds.clear();
        else grounds.values().removeIf(state -> state.tick < now - 1);
        bodyId = finite(nextPosition) && nextRotation.isFinite() ? id : null;
        position = nextPosition;
        rotation = nextRotation;
    }

    private void ground(HeartBlockEntity heart, ModuleAnchor mark, long now) {
        var state = grounds.computeIfAbsent(mark, ignored -> new GroundState());
        if (state.tick == now) return;
        int result = heart.getLevel() instanceof ServerLevel level && bodyId != null ? probe(level, heart, mark) : UNKNOWN;
        boolean consecutive = continuous && state.tick != Long.MIN_VALUE && now == state.tick + 1;
        state.sample(now, result, consecutive);
    }

    private static int probe(ServerLevel level, HeartBlockEntity heart, ModuleAnchor mark) {
        var body = mark.body(heart);
        if (body == null || body.isRemoved() || !"valid".equals(mark.status(heart))) return UNKNOWN;
        var position = mark.position(body);
        var budget = CollisionWorkBudget.begin(level);
        if (!budget.spend(1)) return UNKNOWN;
        var shape = level.getBlockState(position).getCollisionShape(level, position);
        if (shape.isEmpty()) return UNKNOWN;
        var pose = body.logicalPose();
        int result = AIR;
        for (var box : shape.toAabbs()) {
            if (!budget.spend(1)) return UNKNOWN;
            int support = probeShape(level, position, pose, box, budget);
            if (support == SUPPORT) return SUPPORT;
            if (support == UNKNOWN) result = UNKNOWN;
        }
        return result;
    }

    private static int probeShape(ServerLevel level, BlockPos position, Pose3dc pose, AABB box,
                                  CollisionWorkBudget.Budget budget) {
        var local = box.getCenter().add(position.getX(), position.getY(), position.getZ());
        var center = pose.transformPosition(local);
        var x = pose.transformPosition(local.add(box.getXsize()/2, 0, 0)).subtract(center);
        var y = pose.transformPosition(local.add(0, box.getYsize()/2, 0)).subtract(center);
        var z = pose.transformPosition(local.add(0, 0, box.getZsize()/2)).subtract(center);
        // Use the actual lowest face/edge/vertex even when the selected block is tilted.
        var foot = center.subtract(lowering(x)).subtract(lowering(y)).subtract(lowering(z));
        if (!finite(foot) || !finite(x) || !finite(y) || !finite(z)) return UNKNOWN;
        double margin = Math.clamp((Math.abs(x.y) + Math.abs(y.y) + Math.abs(z.y)) * .25, .025, .125);
        double rx = Math.clamp((Math.abs(x.x) + Math.abs(y.x) + Math.abs(z.x)) * .85, .02, .35);
        double rz = Math.clamp((Math.abs(x.z) + Math.abs(y.z) + Math.abs(z.z)) * .85, .02, .35);
        double minY = foot.y - margin, maxY = foot.y + margin * .4;
        var probe = new AABB(foot.x-rx, minY, foot.z-rz, foot.x+rx, maxY, foot.z+rz);
        if (!level.getWorldBorder().isWithinBounds(probe) || level.isOutsideBuildHeight(BlockPos.containing(foot)))
            return UNKNOWN;
        int result = AIR;
        var min = BlockPos.containing(probe.minX, probe.minY - 1, probe.minZ);
        var max = BlockPos.containing(probe.maxX, probe.maxY, probe.maxZ);
        for (var candidate : BlockPos.betweenClosed(min, max)) {
            if (level.isOutsideBuildHeight(candidate)) continue;
            if (!budget.spend(1)) return UNKNOWN;
            if (!level.hasChunkAt(candidate)) {
                result = UNKNOWN;
                continue;
            }
            if (Sable.HELPER.getContaining(level, candidate) != null) continue;
            var state = level.getBlockState(candidate);
            if (state.isAir()) continue;
            for (var shape : state.getCollisionShape(level, candidate).toAabbs()) {
                if (!budget.spend(1)) return UNKNOWN;
                var surface = shape.move(candidate);
                if (surface.maxY >= minY && surface.maxY <= maxY && surface.maxX > probe.minX
                        && surface.minX < probe.maxX && surface.maxZ > probe.minZ && surface.minZ < probe.maxZ)
                    return SUPPORT;
            }
        }
        return result;
    }

    private static Vec3 lowering(Vec3 halfAxis) {
        return Math.abs(halfAxis.y) > LEVEL_AXIS_TOLERANCE ? halfAxis.scale(Math.signum(halfAxis.y)) : Vec3.ZERO;
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    static boolean trackedStep(Vec3 step) {
        return step.lengthSqr() <= MAX_TRACKED_STEP * MAX_TRACKED_STEP;
    }

    static double turnRate(Quaterniond rotation, Quaterniond nextRotation, org.joml.Vector3dc nativeVelocity) {
        double delta = Math.toDegrees(2 * Math.acos(Math.clamp(Math.abs(rotation.dot(nextRotation)), 0, 1)));
        double measuredTurn = delta <= MAX_TRACKED_TURN ? delta * TICKS_PER_SECOND : 0;
        return Math.max(measuredTurn, nativeVelocity.isFinite() ? Math.toDegrees(nativeVelocity.length()) : 0);
    }
}
