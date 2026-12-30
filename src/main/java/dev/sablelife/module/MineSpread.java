package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;

/** Plans world-fixed mine positions around the release point on loaded terrain. */
public final class MineSpread {
    public static final int MAX_BATCH = 32;
    private static final int MAX_DROP = 32;
    private static final double SURFACE_GAP = .035;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final Vec3 DEFAULT_FORWARD = new Vec3(0, 0, 1);
    private static final int MAX_PREVIEW_BLAST_RINGS = MineItemPreviewPacket.MAX_POSITIONS;
    private static final int BLAST_RING_SEGMENTS = 16;
    private static final int BLAST_RING_COLOR = 0xFF3D46;
    private static final List<Offset> BLAST_RING = IntStream.range(0, BLAST_RING_SEGMENTS)
            .mapToObj(index -> onRing(1, 2 * Math.PI * index / BLAST_RING_SEGMENTS)).toList();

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
    private record PreviewSite(Vec3 point, double alignment) {}

    private record Frame(Vec3 origin, Vec3 forward, Vec3 right) {
        Vec3 point(Offset offset) {
            return origin.add(right.scale(offset.right)).add(forward.scale(offset.ahead));
        }
    }

    public static boolean targetsFeet(VirtualModule module) {
        return module.value("releasePosition") == 1;
    }

    private static @Nullable Frame frame(HeartBlockEntity heart, VirtualModule module) {
        var emitter = module.emitter();
        if (emitter != null) {
            var direction = emitter.direction();
            var origin = targetsFeet(module) ? emitter.position()
                    : emitter.position().add(direction.scale(module.value("startDistance")));
            var forward = flat(direction);
            if (forward.lengthSqr() < 1e-6) {
                var right = ContactBox.rotate(emitter.rotation(), new Vec3(1, 0, 0));
                forward = new Vec3(-right.z, 0, right.x);
            }
            return orientedFrame(origin, forward, module);
        }
        var anchors = module.anchors();
        if (anchors.isEmpty()) return null;
        var anchor = anchors.getFirst();
        var body = anchor.body(heart);
        if (body == null || body.isRemoved()) return null;
        var pose = body.logicalPose();
        var normal = pose.transformNormal(Vec3.atLowerCornerOf(anchor.face().getNormal())).normalize();
        Vec3 origin = targetsFeet(module) ? anchor.world(heart, false)
                : anchor.world(heart, true).add(normal.scale(module.value("startDistance")));
        Vec3 forward = flat(normal);
        if (forward.lengthSqr() < 1e-6) forward = flat(pose.transformNormal(DEFAULT_FORWARD));
        return orientedFrame(origin, forward, module);
    }

    private static Frame orientedFrame(Vec3 origin, Vec3 forward, VirtualModule module) {
        if (forward.lengthSqr() < 1e-6) forward = DEFAULT_FORWARD;
        forward = forward.normalize();
        double lineAngle = module.value(ModuleFields.MINE_LINE_ANGLE);
        if (lineAngle != 0 && Shape.of(module) == Shape.LINE) {
            forward = forward.yRot((float) Math.toRadians(lineAngle));
        }
        return new Frame(origin, forward, new Vec3(forward.z, 0, -forward.x));
    }

    private static @Nullable Frame deploymentFrame(ServerLevel level, HeartBlockEntity heart, VirtualModule module) {
        var marked = frame(heart, module);
        if (marked == null || !targetsFeet(module)) return marked;
        return targetFrame(level, heart, module, marked, ModuleTargets.attackAim(heart, module));
    }

    private static @Nullable Frame targetFrame(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                               Frame marked, @Nullable ModuleTargets.AttackAim aim) {
        var origin = marked.origin;
        double range = module.value("castTargetRange");
        var bounds = new AABB(origin, origin).inflate(range);
        Function<LivingEntity, Vec3> feet = target -> ModuleTargets.attackFeet(level, heart, module, target, aim);
        var order = ModuleTargets.comparator(heart, module, target -> feet.apply(target).distanceToSqr(origin));
        var target = ModuleTargets.attackResults(level, heart, module, bounds,
                candidate -> ModuleTargets.matches(candidate, module)
                        && feet.apply(candidate).distanceToSqr(origin) <= range * range,
                order, feet, aim, false, false).findFirst().orElse(null);
        return target == null ? null : new Frame(target, marked.forward, marked.right);
    }

    private static Vec3 flat(Vec3 direction) {
        return new Vec3(direction.x, 0, direction.z);
    }

    public static @Nullable Vec3 launchPoint(HeartBlockEntity heart, VirtualModule module) {
        if (module.emitter() != null) return module.emitter().position();
        var anchors = module.anchors();
        if (anchors.isEmpty()) return null;
        var anchor = anchors.getFirst();
        var body = anchor.body(heart);
        return body == null || body.isRemoved() ? null : anchor.world(heart, true);
    }

    public static Vec3 forward(HeartBlockEntity heart, VirtualModule module) {
        var frame = frame(heart, module);
        return frame == null ? DEFAULT_FORWARD : frame.forward;
    }

    public static List<Vec3> positions(ServerLevel level, HeartBlockEntity heart, VirtualModule module, long seed, int limit) {
        if (limit <= 0) return List.of();
        var frame = deploymentFrame(level, heart, module);
        return frame == null ? List.of() : positions(level, frame, module, seed, Math.min(limit, MAX_BATCH));
    }

    static List<Vec3> summonedPositions(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                        @Nullable UUID chosenTarget, boolean tracking, long seed, int limit) {
        var frame = frame(heart, module);
        if (frame == null) return List.of();
        if (targetsFeet(module)) {
            if (tracking && chosenTarget == null) return List.of();
            var aim = tracking ? ModuleTargets.AttackAim.fixed(chosenTarget) : null;
            frame = targetFrame(level, heart, module, frame, aim);
        }
        return frame == null ? List.of() : positions(level, frame, module, seed, Math.min(limit, MAX_BATCH));
    }

    private static List<Vec3> positions(ServerLevel level, Frame frame, VirtualModule module, long seed, int limit) {
        if (limit <= 0) return List.of();
        var shape = Shape.of(module);
        double length = module.value("mineLength");
        double width = module.value("mineWidth");
        double radius = module.value("mineRingRadius");
        double spacing = module.value("mineSpacing");
        boolean random = module.value("mineDistribution") == 1;
        List<Offset> offsets;
        if (shape == Shape.RING && module.value(ModuleFields.MINE_RING_FILL) == 1) {
            int count = Math.clamp((int) module.value(ModuleFields.MINE_DENSITY), 1, limit);
            offsets = disk(radius, count, random, seed);
        } else {
            offsets = uniform(shape, length, width, radius, spacing, limit);
            if (random && shape != Shape.POINT) {
                offsets = scatter(shape, length, width, radius, spacing, offsets.size(), seed);
            }
        }
        var result = new ArrayList<Vec3>(offsets.size());
        for (var offset : offsets) {
            var point = surface(level, frame.point(offset));
            if (point != null) result.add(point);
        }
        return List.copyOf(result);
    }

    private static List<Offset> disk(double radius, int count, boolean scatter, long seed) {
        if (count == 1 && !scatter) return List.of(new Offset(0, 0));
        var offsets = new ArrayList<Offset>(count);
        var random = scatter ? new SplittableRandom(seed) : null;
        // Equal increments in squared radius give each point an equal share of the disk's area.
        for (int index = 0; index < count; index++) {
            double areaFraction = random == null ? (index + .5) / count : random.nextDouble();
            double angle = random == null ? index * GOLDEN_ANGLE : random.nextDouble(2 * Math.PI);
            offsets.add(onRing(radius * Math.sqrt(areaFraction), angle));
        }
        return offsets;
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

    static boolean isLandingValid(ServerLevel level, Vec3 point) {
        var ground = surface(level, point);
        return ground != null && ground.distanceToSqr(point) < 1e-10;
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

    static void preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule module, @Nullable ItemPreview items) {
        var frame = deploymentFrame(player.serverLevel(), heart, module);
        if (frame == null) {
            if (targetsFeet(module)) player.displayClientMessage(Component.translatable("dashboard.sablelife.mine_preview_no_target"), true);
            return;
        }
        var points = positions(player.serverLevel(), frame, module, module.id().getLeastSignificantBits(), MAX_BATCH);
        var endpoints = new ArrayList<Vec3>(points.size() * 2);
        for (var point : points) {
            endpoints.add(point);
            endpoints.add(point.add(0, .45, 0));
        }
        if (!endpoints.isEmpty()) MarkOutline.send(player, MarkOutline.Kind.DETAIL, 0xFF5570, endpoints);
        double y = points.isEmpty() ? frame.origin.y : points.getFirst().y;
        var footprint = footprint(frame, module, y + .01);
        MarkOutline.send(player, MarkOutline.Kind.MARK, MarkOutline.MARK_COLOR, footprint);
        if (!points.isEmpty()) {
            var eye = SableBodyProbe.toWorld(player.level(), player.getEyePosition());
            var visible = previewSites(points, eye, player.getLookAngle());
            MarkOutline.send(player, MarkOutline.Kind.VOLUME, BLAST_RING_COLOR, blastPreview(visible, module.value("blastRadius")));
            if (items != null) items.send(player, module, points.size(), visible);
        }
        player.displayClientMessage(Component.translatable("dashboard.sablelife.mine_preview_count", points.size()), true);
    }

    private static List<Vec3> previewSites(List<Vec3> points, Vec3 eye, Vec3 look) {
        return points.size() <= MAX_PREVIEW_BLAST_RINGS ? points : points.stream()
                .map(point -> new PreviewSite(point, point.subtract(eye).normalize().dot(look)))
                .sorted(Comparator.comparingDouble(PreviewSite::alignment).reversed())
                .limit(MAX_PREVIEW_BLAST_RINGS).map(PreviewSite::point).toList();
    }

    static final class ItemPreview {
        private CompoundTag sentItem;

        void send(ServerPlayer player, VirtualModule module, int batchSize, List<Vec3> visible) {
            var level = player.serverLevel();
            var appearance = ModuleSensorMine.appearance(level, module, batchSize, false);
            var item = appearance.model().getCompound("item");
            var positions = visible.stream().map(point -> appearance.position(level, point)).toList();
            var transform = appearance.transform();
            // Send the ItemStack once per preview session unless the selected model changes.
            PacketDistributor.sendToPlayer(player, new MineItemPreviewPacket(level.dimension().location(), module.id(),
                    item.equals(sentItem) ? null : item, transform.getScale().x(), transform.getLeftRotation(), positions));
            sentItem = item;
        }
    }

    private static List<Vec3> blastPreview(List<Vec3> visible, double radius) {
        // Each of the three rings uses 32 endpoints, within the 108-endpoint outline packet.
        var endpoints = new ArrayList<Vec3>(visible.size() * BLAST_RING_SEGMENTS * 2);
        for (var point : visible) {
            var first = blastRingPoint(point, BLAST_RING.getFirst(), radius);
            var previous = first;
            for (int index = 1; index < BLAST_RING_SEGMENTS; index++) {
                var next = blastRingPoint(point, BLAST_RING.get(index), radius);
                endpoints.add(previous);
                endpoints.add(next);
                previous = next;
            }
            endpoints.add(previous);
            endpoints.add(first);
        }
        return endpoints;
    }

    private static Vec3 blastRingPoint(Vec3 center, Offset unit, double radius) {
        return center.add(unit.right * radius, .025, unit.ahead * radius);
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
