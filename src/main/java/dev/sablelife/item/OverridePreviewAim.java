package dev.sablelife.item;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/** Cosmetic aim tolerance. Each candidate still needs its own unobstructed surface hit. */
public final class OverridePreviewAim {
    private static final double MARGIN = .8;
    private static final double SAMPLE_OFFSET = .7;
    private static final double DIAGONAL_OFFSET = SAMPLE_OFFSET / Math.sqrt(2);
    private static final double[][] OFFSETS = {
            {SAMPLE_OFFSET, 0}, {-SAMPLE_OFFSET, 0}, {0, SAMPLE_OFFSET}, {0, -SAMPLE_OFFSET},
            {DIAGONAL_OFFSET, DIAGONAL_OFFSET}, {-DIAGONAL_OFFSET, DIAGONAL_OFFSET},
            {DIAGONAL_OFFSET, -DIAGONAL_OFFSET}, {-DIAGONAL_OFFSET, -DIAGONAL_OFFSET}
    };

    private OverridePreviewAim() {}

    public static <T> @Nullable T pick(Player player, Function<BlockHitResult, T> match) {
        var level = player.level();
        var eye = SableBodyProbe.toWorld(level, player.getEyePosition());
        var look = player.getLookAngle();
        double range = OverrideToolItem.PREVIEW_RANGE;
        var direct = CommandWandItem.pickLoadedBlock(player, eye, look, range);
        if (direct.getType() == HitResult.Type.BLOCK) {
            var target = match.apply(direct);
            if (target != null) return target;
            // A wall under the crosshair limits the alternate rays as well.
            range = Math.min(range, eye.distanceTo(SableBodyProbe.toWorld(level, direct.getLocation())));
        }
        var end = eye.add(look.scale(range));
        var corridor = new AABB(eye, end).inflate(MARGIN);
        double nearest = Double.POSITIVE_INFINITY;
        for (var body : Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(corridor))) {
            if (body.isRemoved()) continue;
            var bounds = body.boundingBox();
            var padding = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(),
                    bounds.maxX(), bounds.maxY(), bounds.maxZ()).inflate(MARGIN);
            if (padding.contains(eye)) {
                nearest = 0;
                break;
            }
            var intersection = padding.clip(eye, end);
            if (intersection.isPresent()) nearest = Math.min(nearest, eye.distanceTo(intersection.get()));
        }
        if (!Double.isFinite(nearest)) return null;

        var right = new Vec3(look.z, 0, -look.x).normalize();
        if (right.lengthSqr() == 0) right = new Vec3(1, 0, 0);
        var up = look.cross(right).normalize();
        var forward = look.scale(Math.max(1, nearest + MARGIN));
        for (var offset : OFFSETS) {
            var direction = forward.add(right.scale(offset[0])).add(up.scale(offset[1])).normalize();
            var hit = CommandWandItem.pickLoadedBlock(player, eye, direction, range);
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            var delta = SableBodyProbe.toWorld(level, hit.getLocation()).subtract(eye);
            double depth = delta.dot(look);
            if (depth < 0 || delta.lengthSqr() - depth * depth > MARGIN * MARGIN) continue;
            var target = match.apply(hit);
            if (target != null) return target;
        }
        return null;
    }
}
