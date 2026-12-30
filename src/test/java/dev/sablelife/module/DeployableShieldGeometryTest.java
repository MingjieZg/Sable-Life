package dev.sablelife.module;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DeployableShieldGeometryTest {
    @Test
    void gridFitsItsBoundsAndBudget() {
        for (float w : new float[]{1,1.1f,2,4,16,32,64})
            for (float h : new float[]{1,1.1f,2,4,16,32,64})
                for (float side : new float[]{.1f,.5f,1,4}) {
                    var mesh = new DeployableShieldGeometry(new ShieldGrid(w,h,side,ShieldGrid.Expansion.RADIAL));
                    var lines = mesh.strokes(1);
                    assertSame(lines,mesh.strokes(1));
                    assertFalse(lines.isEmpty());
                    assertTrue(lines.size() <= 252);
                    for(int i=0;i<lines.size();i+=6)
                        for(int j=0;j<6;j++)assertEquals(lines.get(i+j).b(),lines.get(i+(j+1)%6).a());
                    assertEquals(lines.size(),edgePositions(lines).size());
                    for (var line : lines) {
                        for (var p : List.of(line.a(),line.b())) {
                            assertTrue(Math.abs(p.x) <= w/2 + 1e-6 && Math.abs(p.y) <= h/2 + 1e-6);
                        }
                        assertTrue(line.a().distanceTo(line.b()) > 0);
                    }
                }
    }

    @Test
    void gridRevealsInFaceCoordinates() {
        for (var mode : ShieldGrid.Expansion.values()) {
            var mesh = new DeployableShieldGeometry(new ShieldGrid(8,8,.5f,mode));
            assertTrue(mesh.strokes(0).isEmpty());
            var early = mesh.strokes(.15);
            assertTrue(!early.isEmpty() && early.size()<mesh.strokes(1).size());
            double x=early.stream().mapToDouble(e->Math.abs(e.a().x)).max().orElseThrow();
            double y=early.stream().mapToDouble(e->Math.abs(e.a().y)).max().orElseThrow();
            switch (mode) {
                case HORIZONTAL -> assertTrue(y>x);
                case VERTICAL -> assertTrue(x>y);
                case BOTTOM_UP -> assertTrue(early.stream().allMatch(e->e.a().y>0));
                case RADIAL -> assertTrue(x<2 && y<2);
            }
        }
    }

    @Test
    void largerShieldAddsClosedCellsOnTheSameLattice() {
        var small = DeployableShieldGeometry.strokes(1, 2);
        var large = DeployableShieldGeometry.strokes(1, 3);
        assertEquals(13, boundedFaces(small));
        assertEquals(31, boundedFaces(large));
        assertTrue(edgePositions(large).containsAll(edgePositions(small)));
        for (var line : large) {
            assertEquals(.5*DeployableShieldGeometry.INSET, line.a().distanceTo(line.b()), 1e-9);
        }
    }

    @Test
    void openingAndClosingRevealTheSameEdgesFromTheCenter() {
        var mesh = new DeployableShieldGeometry(2);
        assertTrue(mesh.strokes(0).isEmpty());
        var first = mesh.strokes(.20);
        var middle = mesh.strokes(.64);
        var held = mesh.strokes(1);
        assertEquals(6, first.size());
        assertEquals(1, boundedFaces(first));
        assertTrue(first.stream().allMatch(stroke -> stroke.a().length() < .51 && stroke.b().length() < .51));
        assertTrue(first.size() < middle.size() && middle.size() < held.size());
        assertTrue(edgePositions(middle).containsAll(edgePositions(first)));
        assertTrue(edgePositions(held).containsAll(edgePositions(middle)));
        assertEquals(middle, mesh.strokes(.64));
        assertSame(held, mesh.strokes(1));
    }

    @Test
    void allSettingsStayPlanarWithinRadiusAndSharedFrameBudget() {
        int previousCount = 0;
        for (double size : new double[]{.1, .5, 1.5, 2, 2.5, 3, 6, 12, 32}) {
            var held = DeployableShieldGeometry.strokes(1, size);
            assertFalse(held.isEmpty());
            assertTrue(held.size() >= previousCount);
            previousCount = held.size();
            assertTrue(held.size() * PatternVisual.MAX_EFFECTS <= 8192);
            assertEquals(held.size(), edgePositions(held).size());
            for (var line : held) {
                double plane = held.getFirst().a().z;
                assertTrue(plane > 0 && plane < .1);
                assertEquals(plane, line.a().z);
                assertEquals(plane, line.b().z);
                assertTrue(Math.hypot(line.a().x, line.a().y) <= size + 1e-9);
                assertTrue(Math.hypot(line.b().x, line.b().y) <= size + 1e-9);
                assertTrue(line.a().distanceToSqr(line.b()) > 0);
                assertTrue(line.width() > 0 && line.alpha() > 0 && line.alpha() <= 1);
            }
        }
        assertEquals(37, boundedFaces(DeployableShieldGeometry.strokes(1, 32)));
        assertTrue(DeployableShieldGeometry.strokes(1, .09).isEmpty());
        assertTrue(DeployableShieldGeometry.strokes(1, 33).isEmpty());
        assertTrue(DeployableShieldGeometry.strokes(1, Double.POSITIVE_INFINITY).isEmpty());
        assertTrue(DeployableShieldGeometry.strokes(Double.NaN, 2).isEmpty());
        assertTrue(DeployableShieldGeometry.strokes(-.1, 2).isEmpty());
        assertTrue(DeployableShieldGeometry.strokes(1.1, 2).isEmpty());
    }

    @Test void cellGlowIsUniformAndCanBeDisabled() {
        for(var mesh : List.of(new DeployableShieldGeometry(3).strokes(1),
                new DeployableShieldGeometry(new ShieldGrid(4,4,.5f,ShieldGrid.Expansion.BOTTOM_UP)).strokes(1),
                new SphericalShieldGeometry(3,new SphericalShield(180,.5f)).strokes(1),
                new SphericalShieldGeometry(3,new SphericalShield(360,.5f)).strokes(1))) {
            var start=mesh.getFirst();
            assertEquals(.9f,start.alphaAt(PatternGeometry.glowPhase(false,10,1)));
            assertNotEquals(start.alphaAt(0),start.alphaAt(.5));
            assertTrue(mesh.stream().anyMatch(line->line.cellPhase()!=start.cellPhase()));
            for(var line:mesh){
                assertEquals(start.cellPhase(),line.cellPhase());
                if(line.b().equals(start.a()))break;
            }
        }
    }

    private static Set<Set<Vec3>> edgePositions(List<PatternGeometry.Stroke> strokes) {
        var edges = new HashSet<Set<Vec3>>();
        for (var stroke : strokes) edges.add(Set.of(stroke.a(), stroke.b()));
        return edges;
    }

    private static int boundedFaces(List<PatternGeometry.Stroke> strokes) {
        var vertices = new HashSet<Vec3>();
        for (var stroke : strokes) {
            vertices.add(stroke.a());
            vertices.add(stroke.b());
        }
        // Independent closed hexagons have six distinct vertices apiece.
        assertEquals(strokes.size(),vertices.size());
        return vertices.size()/6;
    }
}
