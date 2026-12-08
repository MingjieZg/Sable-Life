package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Plans world-fixed mine positions from the selected face and loaded terrain. */
public final class MineSpread {
    public static final int MAX_BATCH = 32;
    private static final int MAX_DROP = 32;
    private static final double SURFACE_GAP = .035;
    private static final Vec3 DEFAULT_FORWARD = new Vec3(0, 0, 1);

    private MineSpread() {}

    private enum Shape {
        POINT, LINE, RECTANGLE, RING;

        static Shape of(VirtualModule module) {
            return switch ((int) module.value("mineSpread")) {
                case 1 -> LINE;
                case 2 -> RECTANGLE;
                case 3 -> RING;
                default -> POINT;
            };
        }
    }

    private record Offset(double right, double ahead) {}

    private record Frame(Vec3 origin, Vec3 forward, Vec3 right) {
        Vec3 point(Offset offset) {
            return origin.add(right.scale(offset.right)).add(forward.scale(offset.ahead));
        }
    }

    private static @Nullable Frame frame(HeartBlockEntity heart, VirtualModule module) {
        var anchors = module.anchors();
        if (anchors.isEmpty()) return null;
        var anchor = anchors.getFirst();
        var body = anchor.body(heart);
        if (body == null || body.isRemoved()) return null;
        var pose = body.logicalPose();
        var normal = pose.transformNormal(Vec3.atLowerCornerOf(anchor.face().getNormal())).normalize();
        Vec3 origin = anchor.world(heart, true).add(normal.scale(module.value("startDistance")));
        Vec3 forward = flat(normal);
        if (forward.lengthSqr() < 1e-6) forward = flat(pose.transformNormal(DEFAULT_FORWARD));
        if (forward.lengthSqr() < 1e-6) forward = DEFAULT_FORWARD;
        forward = forward.normalize();
        return new Frame(origin, forward, new Vec3(forward.z, 0, -forward.x));
    }

    private static Vec3 flat(Vec3 direction) {
        return new Vec3(direction.x, 0, direction.z);
    }

    public static Vec3 forward(HeartBlockEntity heart, VirtualModule module) {
        var frame = frame(heart, module);
        return frame == null ? DEFAULT_FORWARD : frame.forward;
    }

    public static List<Vec3> positions(ServerLevel level, HeartBlockEntity heart, VirtualModule module, long seed, int limit) {
        var frame = frame(heart, module);
        return frame == null ? List.of() : positions(level, frame, module, seed, Math.min(limit, MAX_BATCH));
    }

    private static List<Vec3> positions(ServerLevel level, Frame frame, VirtualModule module, long seed, int limit) {
        if (limit <= 0) return List.of();
        var shape = Shape.of(module);
        double length = module.value("mineLength");
        double width = module.value("mineWidth");
        double radius = module.value("mineRingRadius");
        double spacing = module.value("mineSpacing");
        var uniform = uniform(shape, length, width, radius, spacing, limit);
        var offsets = module.value("mineDistribution") == 1 && shape != Shape.POINT
                ? scatter(shape, length, width, radius, spacing, uniform.size(), seed) : uniform;
        var result = new ArrayList<Vec3>(offsets.size());
        for (var offset : offsets) {
            var point = surface(level, frame.point(offset));
            if (point != null) result.add(point);
        }
        return List.copyOf(result);
    }

    private static List<Offset> uniform(Shape shape, double length, double width, double radius, double spacing, int limit) {
        if (shape == Shape.POINT) return List.of(new Offset(0, 0));
        var offsets = new ArrayList<Offset>(limit);
        if (shape == Shape.RING) {
            int count = spacing > 2 * radius ? 1 : Math.clamp((int) Math.floor(
                    Math.PI / Math.asin(spacing / (2 * radius)) + 1e-8), 1, limit);
            for (int index = 0; index < count; index++) {
                double angle = 2 * Math.PI * index / count;
                offsets.add(onRing(radius, angle));
            }
            return offsets;
        }
        int rows = Math.clamp((int) (length / spacing), 1, limit);
        int cols = shape == Shape.LINE ? 1 : Math.clamp((int) (width / spacing), 1, limit);
        while (rows * cols > limit) {
            if (rows >= cols) rows--;
            else cols--;
        }
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                offsets.add(new Offset(width * ((col + .5) / cols - .5), length * ((row + .5) / rows - .5)));
            }
        }
        return offsets;
    }

    private static List<Offset> scatter(Shape shape, double length, double width, double radius, double spacing,
                                        int count, long seed) {
        var positions = new ArrayList<Offset>(count);
        var random = new SplittableRandom(seed);
        double minDistance = spacing * spacing;
        for (int attempt = 0; attempt < count * 16 && positions.size() < count; attempt++) {
            var next = switch (shape) {
                case LINE -> new Offset(0, length * (random.nextDouble() - .5));
                case RECTANGLE -> new Offset(width * (random.nextDouble() - .5), length * (random.nextDouble() - .5));
                case RING -> onRing(radius, random.nextDouble(2 * Math.PI));
                case POINT -> new Offset(0, 0);
            };
            if (positions.stream().noneMatch(previous -> distanceSquared(previous, next) < minDistance))
                positions.add(next);
        }
        return positions;
    }

    private static double distanceSquared(Offset a, Offset b) {
        double x = a.right - b.right;
        double z = a.ahead - b.ahead;
        return x * x + z * z;
    }

    private static Offset onRing(double radius, double angle) {
        return new Offset(radius * Math.sin(angle), radius * Math.cos(angle));
    }

    private static @Nullable Vec3 surface(ServerLevel level, Vec3 start) {
        if (!Double.isFinite(start.lengthSqr()) || start.y < level.getMinBuildHeight()
                || start.y > level.getMaxBuildHeight() + MAX_DROP) return null;
        var column = BlockPos.containing(start);
        if (!level.getWorldBorder().isWithinBounds(column) || Sable.HELPER.getContaining(level, column) != null) return null;
        var chunk = level.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4);
        if (chunk == null) return null;
        int minY = Math.max(level.getMinBuildHeight(), column.getY() - MAX_DROP);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, column.getY());
        var cell = column.mutable();
        for (int y = maxY; y >= minY; y--) {
            cell.setY(y);
            var state = chunk.getBlockState(cell);
            if (state.isAir()) continue;
            double top = collisionTop(level, state, cell, start);
            if (!Double.isFinite(top)) continue;
            // Above-surface starts are required so a mine cannot appear on the far side of a wall.
            if (top > start.y + SURFACE_GAP || start.y - top > MAX_DROP) return null;
            return new Vec3(start.x, top + SURFACE_GAP, start.z);
        }
        return null;
    }

    private static double collisionTop(ServerLevel level, BlockState state, BlockPos pos, Vec3 point) {
        double x = point.x - pos.getX();
        double z = point.z - pos.getZ();
        double top = Double.NEGATIVE_INFINITY;
        for (var part : state.getCollisionShape(level, pos).toAabbs()) {
            if (x >= part.minX && x <= part.maxX && z >= part.minZ && z <= part.maxZ) top = Math.max(top, part.maxY);
        }
        return pos.getY() + top;
    }

    static void preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule module) {
        var frame = frame(heart, module);
        if (frame == null) return;
        var points = positions(player.serverLevel(), frame, module, module.id().getLeastSignificantBits(), MAX_BATCH);
        var endpoints = new ArrayList<Vec3>(points.size() * 2);
        for (var point : points) {
            endpoints.add(point);
            endpoints.add(point.add(0, .45, 0));
        }
        if (!endpoints.isEmpty()) MarkOutline.send(player, MarkOutline.Kind.DETAIL, 0xFF5570, endpoints);
        double y = points.isEmpty() ? frame.origin.y : points.getFirst().y;
        var footprint = footprint(frame, module, y + .01);
        MarkOutline.send(player, MarkOutline.Kind.VOLUME, MarkOutline.MARK_COLOR, footprint);
        player.displayClientMessage(Component.translatable("dashboard.sablelife.mine_preview_count", points.size()), true);
    }

    private static List<Vec3> footprint(Frame frame, VirtualModule module, double y) {
        var shape = Shape.of(module);
        var frameAtGround = new Frame(new Vec3(frame.origin.x, y, frame.origin.z), frame.forward, frame.right);
        if (shape == Shape.POINT || shape == Shape.RING) {
            double radius = shape == Shape.POINT ? module.value("mineDetectRadius") : module.value("mineRingRadius");
            var endpoints = new ArrayList<Vec3>(48);
            for (int i = 0; i < 24; i++) {
                endpoints.add(frameAtGround.point(onRing(radius, Math.PI * i / 12)));
                endpoints.add(frameAtGround.point(onRing(radius, Math.PI * (i + 1) / 12)));
            }
            return endpoints;
        }
        double length = module.value("mineLength") / 2;
        if (shape == Shape.LINE) return List.of(frameAtGround.point(new Offset(0, -length)), frameAtGround.point(new Offset(0, length)));
        double width = module.value("mineWidth") / 2;
        var a = frameAtGround.point(new Offset(-width, -length));
        var b = frameAtGround.point(new Offset(width, -length));
        var c = frameAtGround.point(new Offset(width, length));
        var d = frameAtGround.point(new Offset(-width, length));
        return List.of(a, b, b, c, c, d, d, a);
    }
}
