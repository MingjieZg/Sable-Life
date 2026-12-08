package dev.sablelife.module;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Weak point positions are relative to one marked block face in the limb's plot. */
public final class ArmorWeakPoint {
    public static final String SCOPE = "armorScope";
    public static final String RADIUS = "armorFaceRadius";
    public static final String OFFSET_U = "armorFaceOffsetU";
    public static final String OFFSET_V = "armorFaceOffsetV";
    public static final int PART = 0;
    public static final int WHOLE_BODY = 1;
    public static final int FACE = 2;

    private static final double FACE_HALF = .5;
    private static final double EDGE_EPSILON = 1e-6;
    private static final int CIRCLE_EDGES = 48;

    private ArmorWeakPoint() {}

    public static boolean selected(VirtualModule module) {
        return module.type().equals("armor") && module.value(SCOPE) == FACE;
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
        if (hit == null || hit.getType() != HitResult.Type.BLOCK || hit.isInside() || hit.getDirection() != anchor.face()
                || !pos.equals(hit.getBlockPos()) || !pos.equals(anchor.position(body))) return false;
        var point = hit.getLocation();
        if (!Double.isFinite(point.lengthSqr())) return false;
        var blockCenter = pos.getCenter();
        var offset = point.subtract(blockCenter);
        if (!inBlock(offset)) {
            // Some adapters project the hit point to world space and retain the plot block and face.
            offset = body.logicalPose().transformPositionInverse(point).subtract(blockCenter);
            if (!inBlock(offset)) return false;
        }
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

    /** Pairs of line endpoints relative to the marked block center. */
    public static List<Vec3> outline(VirtualModule module, Direction face) {
        var origin = normal(face).scale(.505);
        var u = axisU(face);
        var v = axisV(face);
        double radius = module.value(RADIUS);
        var points = new ArrayList<Vec3>(radius == 0 ? 4 : CIRCLE_EDGES);
        if (radius == 0) {
            points.add(origin.add(u.scale(-FACE_HALF)).add(v.scale(-FACE_HALF)));
            points.add(origin.add(u.scale(FACE_HALF)).add(v.scale(-FACE_HALF)));
            points.add(origin.add(u.scale(FACE_HALF)).add(v.scale(FACE_HALF)));
            points.add(origin.add(u.scale(-FACE_HALF)).add(v.scale(FACE_HALF)));
        } else {
            for (int i = 0; i < CIRCLE_EDGES; i++) {
                double angle = 2 * Math.PI * i / CIRCLE_EDGES;
                double x = Math.clamp(module.value(OFFSET_U) + Math.cos(angle) * radius, -FACE_HALF, FACE_HALF);
                double y = Math.clamp(module.value(OFFSET_V) + Math.sin(angle) * radius, -FACE_HALF, FACE_HALF);
                points.add(origin.add(u.scale(x)).add(v.scale(y)));
            }
        }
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
