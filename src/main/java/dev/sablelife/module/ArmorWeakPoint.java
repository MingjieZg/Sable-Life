package dev.sablelife.module;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Weak point regions are stored in the marked limb's local block grid. */
public final class ArmorWeakPoint {
    public static final String SCOPE = "armorScope";
    public static final String SHAPE = "armorFaceShape";
    public static final String RADIUS = "armorFaceRadius";
    public static final String OFFSET_U = "armorFaceOffsetU";
    public static final String OFFSET_V = "armorFaceOffsetV";
    public static final String RECTANGLE_ANCHORS = "ArmorRectangleAnchors";
    public static final int PART = 0;
    public static final int WHOLE_BODY = 1;
    public static final int FACE = 2;
    public static final int SINGLE = 0;
    public static final int RECTANGLE = 1;
    public static final int BLOCK = 2;
    public static final int MAX_RECTANGLE_SPAN = 32;

    private static final double FACE_HALF = .5;
    private static final double EDGE_EPSILON = 1e-6;
    private static final int CIRCLE_EDGES = 48;

    private ArmorWeakPoint() {}

    public static boolean selected(VirtualModule module) {
        return module.type().equals("armor") && module.value(SCOPE) == FACE;
    }

    public static boolean rectangle(VirtualModule module) {
        return selected(module) && module.value(SHAPE) == RECTANGLE;
    }

    public static boolean wholeBlock(VirtualModule module) {
        return selected(module) && module.value(SHAPE) == BLOCK;
    }

    public static boolean validRectangle(ModuleAnchor first, ModuleAnchor second) {
        if (first == null || second == null || !first.bodyId().equals(second.bodyId()) || first.face() != second.face())
            return false;
        var a = first.offset();
        var b = second.offset();
        var axis = first.face().getAxis();
        return axis.choose(a.getX(), a.getY(), a.getZ()) == axis.choose(b.getX(), b.getY(), b.getZ())
                && Math.abs((long) a.getX() - b.getX()) < MAX_RECTANGLE_SPAN
                && Math.abs((long) a.getY() - b.getY()) < MAX_RECTANGLE_SPAN
                && Math.abs((long) a.getZ() - b.getZ()) < MAX_RECTANGLE_SPAN;
    }

    private static Vec3 axisU(Direction face) {
        return normal(face.getAxis().isHorizontal() ? face.getCounterClockWise() : Direction.EAST);
    }

    private static Vec3 axisV(Direction face) {
        return normal(switch (face) {
            case UP -> Direction.NORTH;
            case DOWN -> Direction.SOUTH;
            default -> Direction.UP;
        });
    }

    static boolean matches(VirtualModule module, ModuleAnchor anchor, SubLevel body, BlockPos pos, BlockHitResult hit) {
        if (hit == null || hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !pos.equals(hit.getBlockPos()))
            return false;
        boolean wholeBlock = wholeBlock(module);
        if (!wholeBlock && hit.getDirection() != anchor.face()) return false;
        var markPos = anchor.position(body);
        boolean rectangle = rectangle(module);
        if (rectangle ? !containsRectangle(module, anchor, pos.subtract(markPos)) : !pos.equals(markPos)) return false;
        var point = hit.getLocation();
        if (!Double.isFinite(point.lengthSqr())) return false;
        var blockCenter = pos.getCenter();
        var offset = point.subtract(blockCenter);
        if (!inBlock(offset)) {
            // Some adapters project the hit point to world space and retain the plot block and face.
            offset = body.logicalPose().transformPositionInverse(point).subtract(blockCenter);
            if (!inBlock(offset)) return false;
        }
        if (wholeBlock || rectangle) return true;
        double radius = module.value(RADIUS);
        if (radius == 0) return true;
        var u = offset.dot(axisU(anchor.face())) - module.value(OFFSET_U);
        var v = offset.dot(axisV(anchor.face())) - module.value(OFFSET_V);
        return u * u + v * v <= (radius + EDGE_EPSILON) * (radius + EDGE_EPSILON);
    }

    private static boolean inBlock(Vec3 offset) {
        double edge = FACE_HALF + EDGE_EPSILON;
        return Math.abs(offset.x) <= edge && Math.abs(offset.y) <= edge && Math.abs(offset.z) <= edge;
    }

    private static boolean containsRectangle(VirtualModule module, ModuleAnchor first, BlockPos cell) {
        var marks = module.anchors();
        if (marks.size() != 2 || !validRectangle(first, marks.get(1))) return false;
        if (first.face().getAxis().choose(cell.getX(), cell.getY(), cell.getZ()) != 0) return false;
        var second = marks.get(1);
        var bounds = faceBounds(first, second);
        var relative = Vec3.atLowerCornerOf(cell);
        double u = relative.dot(axisU(first.face()));
        double v = relative.dot(axisV(first.face()));
        return u >= bounds.minU() && u <= bounds.maxU() && v >= bounds.minV() && v <= bounds.maxV();
    }

    private record FaceBounds(double minU, double maxU, double minV, double maxV) {}

    private static FaceBounds faceBounds(ModuleAnchor first, ModuleAnchor second) {
        var delta = Vec3.atLowerCornerOf(second.offset().subtract(first.offset()));
        double u = delta.dot(axisU(first.face()));
        double v = delta.dot(axisV(first.face()));
        return new FaceBounds(Math.min(0, u) - FACE_HALF, Math.max(0, u) + FACE_HALF,
                Math.min(0, v) - FACE_HALF, Math.max(0, v) + FACE_HALF);
    }

    /** Pairs of line endpoints relative to the first marked block center. */
    public static List<Vec3> outline(VirtualModule module, ModuleAnchor first) {
        if (!rectangle(module)) return outline(module, first.face());
        var marks = module.anchors();
        if (marks.size() != 2 || !validRectangle(first, marks.get(1))) return List.of();
        return rectangleOutline(first.face(), faceBounds(first, marks.get(1)));
    }

    /** Pairs of line endpoints relative to the marked block center. */
    public static List<Vec3> outline(VirtualModule module, Direction face) {
        if (wholeBlock(module)) {
            var half = new Vec3(.505, .505, .505);
            return MarkOutline.box(half.scale(-1), half, point -> point);
        }
        double radius = module.value(RADIUS);
        if (radius == 0) return blockOutline(face);
        var origin = normal(face).scale(.505);
        var u = axisU(face);
        var v = axisV(face);
        double offsetU = module.value(OFFSET_U);
        double offsetV = module.value(OFFSET_V);
        var points = new ArrayList<Vec3>(CIRCLE_EDGES);
        for (int i = 0; i < CIRCLE_EDGES; i++) {
            double angle = 2 * Math.PI * i / CIRCLE_EDGES;
            double x = Math.clamp(offsetU + Math.cos(angle) * radius, -FACE_HALF, FACE_HALF);
            double y = Math.clamp(offsetV + Math.sin(angle) * radius, -FACE_HALF, FACE_HALF);
            points.add(origin.add(u.scale(x)).add(v.scale(y)));
        }
        return edges(points);
    }

    public static List<Vec3> blockOutline(Direction face) {
        return rectangleOutline(face, new FaceBounds(-FACE_HALF, FACE_HALF, -FACE_HALF, FACE_HALF));
    }

    private static List<Vec3> rectangleOutline(Direction face, FaceBounds bounds) {
        var origin = normal(face).scale(.505);
        var minU = axisU(face).scale(bounds.minU());
        var maxU = axisU(face).scale(bounds.maxU());
        var minV = axisV(face).scale(bounds.minV());
        var maxV = axisV(face).scale(bounds.maxV());
        return edges(List.of(origin.add(minU).add(minV), origin.add(maxU).add(minV),
                origin.add(maxU).add(maxV), origin.add(minU).add(maxV)));
    }

    private static List<Vec3> edges(List<Vec3> points) {
        var edges = new ArrayList<Vec3>(points.size() * 2);
        for (int i = 0; i < points.size(); i++) {
            edges.add(points.get(i));
            edges.add(points.get((i + 1) % points.size()));
        }
        return edges;
    }

    private static Vec3 normal(Direction direction) {
        return Vec3.atLowerCornerOf(direction.getNormal());
    }
}
