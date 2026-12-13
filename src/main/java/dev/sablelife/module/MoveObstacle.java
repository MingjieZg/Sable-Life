package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.attack.AttackVolume;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Records a face in the core's frame, including faces whose original block is later destroyed. */
public final class MoveObstacle {
    private static final double EDGE_TOLERANCE = 1e-4;

    public record Mark(Vec3 base, Vec3 forward, Vec3 up) {
        static Mark from(HeartBlockEntity heart, ModuleAnchor anchor) {
            var root = Sable.HELPER.getContaining(heart.getLevel(), heart.getBlockPos());
            var marked = anchor.body(heart);
            if (root == null || marked == null) return null;
            var forward = Vec3.atLowerCornerOf(anchor.face().getNormal());
            var up = anchor.face().getAxis().isVertical()
                    ? Vec3.atLowerCornerOf(Direction.NORTH.getNormal()) : new Vec3(0, 1, 0);
            var base = anchor.position(marked).getCenter().add(forward.scale(.5)).subtract(up.scale(.5));
            if (root != marked) {
                var source = marked.logicalPose();
                var target = root.logicalPose();
                var localBase = target.transformPositionInverse(source.transformPosition(base));
                forward = target.transformPositionInverse(source.transformPosition(base.add(forward))).subtract(localBase);
                up = target.transformPositionInverse(source.transformPosition(base.add(up))).subtract(localBase);
                base = localBase;
            }
            return validated(base.subtract(heart.getBlockPos().getCenter()), forward, up);
        }

        private static Mark validated(Vec3 base, Vec3 forward, Vec3 up) {
            if (!Double.isFinite(base.lengthSqr()) || !Double.isFinite(forward.lengthSqr())
                    || !Double.isFinite(up.lengthSqr())) return null;
            forward = forward.normalize();
            var right = forward.cross(up).normalize();
            if (right.lengthSqr() < .5) return null;
            return new Mark(base, forward, right.cross(forward).normalize());
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.put("Base", vector(base));
            tag.put("Forward", vector(forward));
            tag.put("Up", vector(up));
            return tag;
        }

        static Mark load(CompoundTag tag) {
            return validated(vector(tag.getCompound("Base")), vector(tag.getCompound("Forward")), vector(tag.getCompound("Up")));
        }

        private static CompoundTag vector(Vec3 point) {
            var tag = new CompoundTag();
            tag.putDouble("X", point.x);
            tag.putDouble("Y", point.y);
            tag.putDouble("Z", point.z);
            return tag;
        }

        private static Vec3 vector(CompoundTag tag) {
            return new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        }
    }

    record Region(Mark mark, double distance, double width, double height) {
        private Frame frame(HeartBlockEntity heart) {
            var body = Sable.HELPER.getContaining(heart.getLevel(), heart.getBlockPos());
            if (body == null || body.isRemoved()) return null;
            var pose = body.logicalPose();
            var local = heart.getBlockPos().getCenter().add(mark.base());
            var base = pose.transformPosition(local);
            var lengthAxis = pose.transformPosition(local.add(mark.forward())).subtract(base);
            var heightAxis = pose.transformPosition(local.add(mark.up())).subtract(base);
            var widthAxis = pose.transformPosition(local.add(mark.forward().cross(mark.up()))).subtract(base);
            return new Frame(base, widthAxis, heightAxis, lengthAxis);
        }

        int terrain(HeartBlockEntity heart) {
            if (!(heart.getLevel() instanceof ServerLevel level)) return -1;
            var frame = frame(heart);
            if (frame == null) return -1;
            var halfWidth = frame.width().scale(width / 2 - EDGE_TOLERANCE);
            var halfHeight = frame.height().scale(height / 2 - EDGE_TOLERANCE);
            // A long diagonal box can have a huge axis-aligned envelope. Sweep short slices
            // near to far, keeping the contact tolerance only on the two outer faces.
            var work = ContactSensorQuery.obstacleWork(level);
            int count = distance > 32 ? (int) Math.ceil(distance / 8) : 1;
            double span = (distance - 2 * EDGE_TOLERANCE) / count;
            var halfLength = frame.length().scale(span / 2);
            for (int i = 0; i < count; i++) {
                var center = frame.at(new Vec3(0, height / 2, EDGE_TOLERANCE + (i + .5) * span));
                var volume = new AttackVolume(center, halfWidth, halfHeight, halfLength);
                if (!volume.valid()) return -1;
                int result = ContactSensorQuery.terrain(level, volume, work);
                if (result != 0) return result;
            }
            return 0;
        }

        boolean preview(ServerPlayer player, HeartBlockEntity heart) {
            var frame = frame(heart);
            if (frame == null) return false;
            var lines = MarkOutline.box(new Vec3(-width / 2, 0, 0), new Vec3(width / 2, height, distance), frame::at);
            MarkOutline.send(player, MarkOutline.Kind.DETAIL, 0xAD75DF, lines);
            return true;
        }
    }

    private record Frame(Vec3 base, Vec3 width, Vec3 height, Vec3 length) {
        Vec3 at(Vec3 point) {
            return base.add(width.scale(point.x)).add(height.scale(point.y)).add(length.scale(point.z));
        }
    }

    private MoveObstacle() {}
}
