package dev.sablelife.module;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A flat hexagonal mesh. The animation reveals its cells from the center without moving them. */
public final class DeployableShieldGeometry {
    private static final double FACE_OFFSET = .035;
    private static final double CELL_SIDE = .5;
    private static final double DENSE_SIZE = 3;
    private static final double MAX_SIZE = 32;
    // At most 252 strokes, so 32 maximum-size shields fit the 8192-stroke frame budget.
    private static final double MAX_EXTENT_IN_CELL_SIDES = 6.3;
    private static final double SQRT_3 = Math.sqrt(3);
    private static final int[] CORNER_X = {2, 1, -1, -2, -1, 1};
    private static final int[] CORNER_Y = {0, 1, 1, 0, -1, -1};
    // Original barrier: 0.204 side length on a 0.22 lattice.
    static final double INSET = .204 / .22;

    record Edge(PatternGeometry.Stroke stroke, double revealAt) {}

    private final List<Edge> edges;
    private final List<PatternGeometry.Stroke> held;

    // Orient rows along the longer axis so narrow strips can still fit a continuous row.
    // In doubled lattice coordinates adjacent rows are exactly one integer apart.
    private record GridBounds(int columns, int rows) {}

    public DeployableShieldGeometry(ShieldGrid grid) {
        boolean wide = grid.width() > grid.height();
        double across = Math.min(grid.width(), grid.height());
        double along = Math.max(grid.width(), grid.height());
        double side = Math.min(grid.cell(), across / 2);
        // Start near the density limit, then count whole cells before allocating.
        side = Math.max(side, Math.sqrt(across * along / 256));
        GridBounds bounds;
        while (true) {
            bounds = new GridBounds(Math.max(0, (int)Math.floor((across / side - 2) / 3 + 1e-8)),
                    (int)Math.floor(along / (SQRT_3 * side) - 1 + 1e-8));
            if (countEdges(bounds) <= 252) break;
            side *= 1.04;
        }
        var mesh = new ArrayList<Edge>();
        int cols = bounds.columns(), rows = bounds.rows();
        int lastRow = cols == 0 ? rows - rows % 2 : rows;
        int lastCol = rows == 0 ? cols - cols % 2 : cols;
        for (int q = -cols; q <= cols; q++) {
            for (int j = -rows + Math.floorMod(q + rows,2); j <= rows; j += 2) {
                int r = (j - q) / 2;
                double at = reveal(grid.expansion(), wide, q, j, lastCol, lastRow);
                for (int i = 0; i < 6; i++) {
                    Vec3 a = corner(q,r,i,side), b = corner(q,r,(i+1)%6,side);
                    // Keep even the narrowest single row closed when the stroke budget increases pitch.
                    if (side > across / 2) {
                        double center = j * .5 * SQRT_3 * side;
                        double fit = across / (2 * side);
                        a = new Vec3(a.x * fit, center + (a.y-center) * fit, a.z);
                        b = new Vec3(b.x * fit, center + (b.y-center) * fit, b.z);
                    }
                    if (wide) {
                        a = new Vec3(a.y,a.x,a.z);
                        b = new Vec3(b.y,b.x,b.z);
                    }
                    mesh.add(new Edge(new PatternGeometry.Stroke(a,b,(float)(Math.min(side,across/2)*.077),PatternGeometry.HONEYCOMB_ALPHA,
                            7*reveal(ShieldGrid.Expansion.RADIAL,wide,q,j,lastCol,lastRow)), at*.76));
                }
            }
        }
        edges = List.copyOf(mesh);
        held = edges.stream().map(Edge::stroke).toList();
    }

    private static int countEdges(GridBounds bounds) {
        int count = 0;
        for (int q = -bounds.columns(); q <= bounds.columns(); q++) {
            for (int j = -bounds.rows() + Math.floorMod(q + bounds.rows(),2); j <= bounds.rows(); j += 2) {
                count += 6;
            }
        }
        return count;
    }

    private static double reveal(ShieldGrid.Expansion mode, boolean wide, int q, int j, int cols, int rows) {
        double u = cols == 0 ? 0 : (double)q / cols;
        double v = rows == 0 ? 0 : (double)j / rows;
        double x = wide ? v : u, y = wide ? u : v;
        // The marked face uses a downward local Y axis.
        return switch (mode) {
            case HORIZONTAL -> Math.abs(x);
            case VERTICAL -> Math.abs(y);
            case BOTTOM_UP -> (wide ? cols : rows) == 0 ? 0 : (1-y)*.5;
            case RADIAL -> Math.hypot(x,y) / (cols == 0 || rows == 0 ? 1 : Math.sqrt(2));
        };
    }

    public DeployableShieldGeometry(double size) {
        this(size, gridExtent(size));
    }

    static List<Edge> unitDisk(double extent) {
        return new DeployableShieldGeometry(1, Math.clamp(extent,1,MAX_EXTENT_IN_CELL_SIDES)).edges;
    }

    private DeployableShieldGeometry(double size, double extent) {
        if (!Double.isFinite(size) || size < .1 || size > MAX_SIZE) {
            edges = List.of();
            held = List.of();
            return;
        }
        double cellSide = size / extent;
        // Keeping whole cells inside the radius gives the shield a tessellated round outline.
        double centerExtent = extent - 1;
        int limit = (int) Math.floor(centerExtent * centerExtent / 3 + 1e-9);
        int reach = (int) Math.ceil(2 * centerExtent / 3);
        double[] reveal = new double[limit + 1];
        for (int i = 0; i <= limit; i++)
            reveal[i] = centerExtent == 0 ? 0 : .76 * Math.sqrt(3 * i) / centerExtent;
        float width = (float)(.077 * cellSide);
        var mesh = new ArrayList<Edge>();
        for (int q = -reach; q <= reach; q++) {
            for (int r = -reach; r <= reach; r++) {
                int distance = latticeDistance(q, r);
                if (distance > limit) continue;
                for (int side = 0; side < 6; side++) {
                    int next = (side + 1) % 6;
                    var stroke = new PatternGeometry.Stroke(corner(q, r, side, cellSide),
                            corner(q, r, next, cellSide), width, PatternGeometry.HONEYCOMB_ALPHA, 7*reveal[distance]/.76);
                    mesh.add(new Edge(stroke, reveal[distance]));
                }
            }
        }
        edges = List.copyOf(mesh);
        held = edges.stream().map(Edge::stroke).toList();
    }

    public static List<PatternGeometry.Stroke> strokes(double openness, double size) {
        return new DeployableShieldGeometry(size).strokes(openness);
    }

    public List<PatternGeometry.Stroke> strokes(double openness) {
        return reveal(edges,held,openness);
    }

    static List<PatternGeometry.Stroke> reveal(List<Edge> edges,List<PatternGeometry.Stroke> held,double openness) {
        if (!Double.isFinite(openness) || openness <= 0 || openness > 1) return List.of();
        if (openness == 1) return held;
        var strokes = new ArrayList<PatternGeometry.Stroke>();
        for (var edge : edges) {
            if (openness <= edge.revealAt()) continue;
            double progress = Math.min(1, (openness - edge.revealAt()) / .24);
            var stroke = edge.stroke();
            float alpha = (float) (stroke.alpha() * progress * progress * (3 - 2 * progress));
            if (alpha > .005) {
                strokes.add(alpha == stroke.alpha() ? stroke
                        : new PatternGeometry.Stroke(stroke.a(), stroke.b(), stroke.width(), alpha, stroke.cellPhase()));
            }
        }
        return List.copyOf(strokes);
    }

    private static double gridExtent(double size) {
        if (size <= DENSE_SIZE) return Math.max(1, size / CELL_SIDE);
        // Add more cells at large sizes, spacing them gradually to keep every tile intact.
        double denseExtent = DENSE_SIZE / CELL_SIDE;
        double growth = Math.log(size / DENSE_SIZE) / Math.log(MAX_SIZE / DENSE_SIZE);
        return denseExtent + (MAX_EXTENT_IN_CELL_SIDES - denseExtent) * growth;
    }

    private static int latticeDistance(int q, int r) {
        return q * q + q * r + r * r;
    }

    private static Vec3 corner(int q, int r, int index, double side) {
        // Inset each corner toward its own cell center, keeping the lattice pitch unchanged.
        double x = (3 * q + INSET * CORNER_X[index]) * .5 * side;
        double y = (2 * r + q + INSET * CORNER_Y[index]) * (.5 * SQRT_3) * side;
        return new Vec3(x, y, FACE_OFFSET);
    }
}
