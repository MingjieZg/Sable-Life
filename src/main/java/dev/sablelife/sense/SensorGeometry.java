package dev.sablelife.sense;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import dev.sablelife.compat.sable.SableBodyProbe;

public final class SensorGeometry {
    private static final int MAX_COMMAND_SIGHT_CHUNKS = 128;

    /** Commanded targets can lie outside the module radius. Keep the longer sight check in loaded terrain. */
    public static boolean commandVisible(ServerLevel level, HeartBlockEntity heart, Vec3 start, Vec3 point,
                                         java.util.UUID target) {
        double chunkSize = SectionPos.SECTION_SIZE;
        var from = new Vec3(start.x / chunkSize, .5, start.z / chunkSize);
        var to = new Vec3(point.x / chunkSize, .5, point.z / chunkSize);
        var chunks = level.getChunkSource();
        int[] visited = {0};
        boolean loaded = BlockGetter.traverseBlocks(from, to, chunks, (source, column) ->
                ++visited[0] > MAX_COMMAND_SIGHT_CHUNKS || source.getChunkNow(column.getX(), column.getZ()) == null
                        ? Boolean.FALSE : null, source -> true);
        if (!loaded) return false;
        return visible(level, heart.creatureId(), start, point, target,
                new java.util.HashSet<>(SableBodyProbe.inspect(level, heart.getBlockPos()).connectedBodies()));
    }

    /** Leave the complete rotated voxel, including diagonal rays, before checking occlusion. */
    public static Vec3 sightStart(Vec3 center, Vec3 delta, Quaterniond orientation) {
        var ray = delta.normalize();
        var local = ContactBox.rotate(new Quaterniond(orientation).conjugate(), ray);
        double largest = Math.max(Math.abs(local.x), Math.max(Math.abs(local.y), Math.abs(local.z)));
        return largest < 1e-8 ? center : center.add(ray.scale(Math.min(delta.length(), .501 / largest)));
    }
    /** Continue along the same ray beyond a voxel, instead of recasting from its center. */
    public static Vec3 leaveVoxel(Vec3 hit, Vec3 center, Vec3 ray, Quaterniond orientation) {
        var inverse = new Quaterniond(orientation).conjugate();
        var point = ContactBox.rotate(inverse, hit.subtract(center)); var direction = ContactBox.rotate(inverse, ray);
        double distance = Double.POSITIVE_INFINITY;
        double[] p = {point.x, point.y, point.z}, d = {direction.x, direction.y, direction.z};
        for (int axis = 0; axis < 3; axis++) if (Math.abs(d[axis]) > 1e-8) {
            double exit = (Math.copySign(.5, d[axis]) - p[axis]) / d[axis];
            if (exit >= -.001) distance = Math.min(distance, Math.max(0, exit));
        }
        return Double.isFinite(distance) ? hit.add(ray.scale(distance + .01)) : hit.add(ray.scale(.01));
    }
    /** Ignore only this creature's captured body; terrain and other bodies still block sight. */
    public static boolean visible(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 point) {
        return visible(level,creature,start,point,null);
    }
    public static boolean visible(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 point, java.util.UUID target) {
        return visible(level,creature,start,point,target,java.util.Set.of());
    }
    /** A non-living control core has no captured ownership; its live connected bodies can still be ignored. */
    public static boolean visible(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 point, java.util.UUID target, java.util.Set<java.util.UUID> ownBodies) {
        return visible(level, creature, start, point, target, ownBodies, false);
    }

    /** Long attack sight stays within already loaded terrain. */
    public static boolean attackVisible(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 point,
                                        java.util.UUID target) {
        return visible(level, creature, start, point, target, java.util.Set.of(), start.distanceToSqr(point) > 128 * 128);
    }

    /** Active API search fails closed when a sight ray would reach unloaded world terrain. */
    public static boolean visibleIfLoaded(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 point,
                                          java.util.UUID target, java.util.Set<java.util.UUID> ownBodies) {
        return visible(level, creature, start, point, target, ownBodies, true);
    }

    private static boolean visible(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 point,
                                   java.util.UUID target, java.util.Set<java.util.UUID> ownBodies, boolean loadedOnly) {
        var ray = point.subtract(start).normalize();
        for (int step = 0; step < 128; step++) {
            if (point.subtract(start).dot(ray) <= .001) return true;
            if (loadedOnly && !loadedRay(level, start, point)) return false;
            var hit = level.clip(new ClipContext(start, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (net.minecraft.world.entity.Entity) null));
            if (hit.getType() == HitResult.Type.MISS) return true;
            var hitPoint = SableBodyProbe.toWorld(level, hit.getLocation());
            if (hitPoint.distanceToSqr(point) < .0001 || target != null && target.equals(dev.sablelife.ownership.BodyOwnership.get(level).owner(hit.getBlockPos()))) return true;
            var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, hit.getBlockPos());
            if ((creature == null || !creature.equals(dev.sablelife.ownership.BodyOwnership.get(level).owner(hit.getBlockPos())))
                    && (body==null||!ownBodies.contains(body.getUniqueId()))) return false;
            var rotation = body == null ? new Quaterniond() : new Quaterniond(body.logicalPose().orientation());
            var next = leaveVoxel(hitPoint, SableBodyProbe.toWorld(level, hit.getBlockPos().getCenter()), ray, rotation);
            if (next.subtract(start).dot(ray) < .001) return false;
            start = next;
        }
        return false;
    }

    public static boolean loadedRay(ServerLevel level, Vec3 start, Vec3 end) {
        // Level.clip can project endpoints and repeat the ray in intersecting Sable plots.
        if (Sable.HELPER.getContaining(level, start) != null || Sable.HELPER.getContaining(level, end) != null
                || !loadedRayColumns(level, start, end)) return false;
        for (var body : Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(start, end))) {
            var pose = body.logicalPose();
            var localStart = pose.transformPositionInverse(start);
            if (Sable.HELPER.getContaining(level, localStart) == body
                    && (!(body.getLevel() instanceof ServerLevel plotLevel)
                    || !loadedRayColumns(plotLevel, localStart, pose.transformPositionInverse(end)))) return false;
        }
        return true;
    }

    private static boolean loadedRayColumns(ServerLevel level, Vec3 start, Vec3 end) {
        var chunks = level.getChunkSource();
        var plots = SubLevelContainer.getContainer(level);
        long[] previous = {Long.MIN_VALUE};
        // Traverse the same voxels as Level.clip so exact chunk corners take the same path.
        return BlockGetter.traverseBlocks(start, end, chunks, (source, position) -> {
            int x = SectionPos.blockToSectionCoord(position.getX());
            int z = SectionPos.blockToSectionCoord(position.getZ());
            long column = ChunkPos.asLong(x, z);
            if (column == previous[0]) return null;
            previous[0] = column;
            // In the reserved plot area Sable supplies empty space for unallocated chunks without loading.
            return (plots != null && plots.inBounds(x, z)) || source.getChunkNow(x, z) != null
                    ? null : Boolean.FALSE;
        }, source -> true);
    }

    /** Shorten a world-space attack at the first missing terrain column without creating a chunk ticket. */
    public static Vec3 loadedAttackEnd(ServerLevel level, Vec3 start, Vec3 end) {
        var columnsStart = new Vec3(start.x / SectionPos.SECTION_SIZE, .5, start.z / SectionPos.SECTION_SIZE);
        var columnsEnd = new Vec3(end.x / SectionPos.SECTION_SIZE, .5, end.z / SectionPos.SECTION_SIZE);
        var chunks = level.getChunkSource();
        var delta = end.subtract(start);
        return BlockGetter.traverseBlocks(columnsStart, columnsEnd, chunks, (source, column) -> {
            if (source.getChunkNow(column.getX(), column.getZ()) != null) return null;
            double enterX = columnEntry(start.x, delta.x, column.getX());
            double enterZ = columnEntry(start.z, delta.z, column.getZ());
            double fraction = Math.max(enterX, enterZ) - .001 / Math.max(1, delta.length());
            return start.lerp(end, Math.clamp(fraction, 0, 1));
        }, source -> end);
    }

    public static Vec3 attackBeamEnd(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 end) {
        var limit = start.distanceToSqr(end) > 128 * 128 ? loadedAttackEnd(level, start, end) : end;
        return beamEnd(level, creature, start, limit);
    }

    private static double columnEntry(double start, double delta, int column) {
        if (delta == 0) return Double.NEGATIVE_INFINITY;
        int boundary = SectionPos.sectionToBlockCoord(delta > 0 ? column : column + 1);
        return (boundary - start) / delta;
    }

    /** Beam collision endpoint, skipping only the emitting creature's captured voxels. */
    public static Vec3 beamEnd(ServerLevel level, java.util.UUID creature, Vec3 start, Vec3 end) {
        var ray = end.subtract(start).normalize();
        for (int step = 0; step < 128; step++) {
            if (end.subtract(start).dot(ray) <= .001) return end;
            var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (net.minecraft.world.entity.Entity) null));
            if (hit.getType() == HitResult.Type.MISS) return end;
            var point = SableBodyProbe.toWorld(level, hit.getLocation());
            if (creature == null || !creature.equals(dev.sablelife.ownership.BodyOwnership.get(level).owner(hit.getBlockPos()))) return point;
            var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, hit.getBlockPos());
            var rotation = body == null ? new Quaterniond() : new Quaterniond(body.logicalPose().orientation());
            var next = leaveVoxel(point, SableBodyProbe.toWorld(level, hit.getBlockPos().getCenter()), ray, rotation);
            if (next.subtract(start).dot(ray) < .001) return point;
            start = next;
        }
        return start; // Fail closed rather than firing through an unresolvable collider.
    }
    private SensorGeometry() {}
}
