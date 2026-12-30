package dev.sablelife.module;

import org.junit.jupiter.api.Test;

import java.util.Comparator;

import static org.junit.jupiter.api.Assertions.*;

class PatternGeometryTest {
    @Test void domeHasRimAndApex(){
        var lines=PatternGeometry.strokes(18,10,40,1,2);
        assertTrue(lines.stream().anyMatch(l->l.a().z>1.9));
        assertTrue(lines.stream().anyMatch(l->l.a().z==0));
        for(var l:lines){
            assertEquals(2,l.a().length(),1e-6);
            assertTrue(l.a().z>=0);
        }
    }
    @Test void previewShapes(){
        for(int id=10;id<=18;id++)for(double r:new double[]{.1,1,32})for(double speed:new double[]{.1,1,8}){
            for(int t:new int[]{0,10,30,39}){
                var lines=PatternGeometry.strokes(id,t,40,speed,r);
                if (id == 12) { // Removed speed lines must stay absent from the preview.
                    assertTrue(lines.isEmpty());
                    continue;
                }
                assertFalse(lines.isEmpty(),"id="+id);
                assertTrue(lines.size()<=512);
                for(var line:lines){
                    assertTrue(line.width()>0 && line.alpha()>0 && line.alpha()<=1);
                    assertTrue(Double.isFinite(line.a().lengthSqr()+line.b().lengthSqr()));
                }
            }
            assertTrue(PatternGeometry.strokes(id,40,40,speed,r).isEmpty());
        }
    }
    private static final int SHIELD_FRACTURE = 2;

    @Test
    void shieldOpensWithAClosedOutlineThenGrowsCracks() {
        var outline = PatternGeometry.strokes(SHIELD_FRACTURE, 0, 100, 1, 2);
        assertFalse(outline.isEmpty());
        for (int i = 0; i < outline.size(); i++) {
            assertEquals(outline.get(i).b(), outline.get((i + 1) % outline.size()).a());
        }
        // Positive local Y points down on an upright marked face.
        var tip = outline.stream().map(PatternGeometry.Stroke::a)
                .max(Comparator.comparingDouble(point -> point.y)).orElseThrow();
        assertTrue(tip.y > 0 && Math.abs(tip.x) < .02);
        assertTrue(outline.stream().anyMatch(edge -> edge.a().y < 0 && Math.abs(edge.a().x) > 1.5));

        var earlyCracks = PatternGeometry.strokes(SHIELD_FRACTURE, 6, 100, 1, 2);
        var lateCracks = PatternGeometry.strokes(SHIELD_FRACTURE, 19, 100, 1, 2);
        assertTrue(earlyCracks.size() > outline.size());
        assertTrue(lateCracks.size() > earlyCracks.size());
        assertEquals(earlyCracks.getFirst().a(), lateCracks.getFirst().a());
        assertEquals(earlyCracks.get(outline.size()).a(), lateCracks.get(outline.size()).a());
        assertTrue(earlyCracks.get(outline.size()).b().distanceTo(earlyCracks.get(outline.size()).a())
                < lateCracks.get(outline.size()).b().distanceTo(lateCracks.get(outline.size()).a()));
    }

    @Test
    void shieldShardsMoveAndTumbleAtDifferentSpeedsWithoutStretching() {
        var slow = PatternGeometry.strokes(SHIELD_FRACTURE, 50, 100, .1, 2);
        var fast = PatternGeometry.strokes(SHIELD_FRACTURE, 50, 100, 8, 2);
        var later = PatternGeometry.strokes(SHIELD_FRACTURE, 80, 100, 8, 2);
        assertTrue(slow.size() >= 6);
        assertEquals(0, slow.size() % 3);
        assertEquals(slow.size(), fast.size());
        assertEquals(fast.size(), later.size());
        assertNotEquals(fast.getFirst().a(), slow.getFirst().a());
        for (int i = 0; i < slow.size(); i += 3) {
            for (int edge = 0; edge < 3; edge++) {
                var before = fast.get(i + edge);
                var after = later.get(i + edge);
                assertEquals(before.b(), fast.get(i + (edge + 1) % 3).a());
                assertEquals(before.a().distanceTo(before.b()), after.a().distanceTo(after.b()), 1e-5);
            }
        }
        var firstDrift = later.getFirst().a().subtract(fast.getFirst().a());
        var secondDrift = later.get(3).a().subtract(fast.get(3).a());
        assertTrue(firstDrift.distanceTo(secondDrift) > .01);
        assertTrue(later.stream().mapToDouble(edge -> edge.a().y).average().orElseThrow()
                > fast.stream().mapToDouble(edge -> edge.a().y).average().orElseThrow());
    }

    @Test
    void shieldProducesBoundedGeometryAtSettingLimitsAndExpires() {
        for (double size : new double[]{.1, 32}) {
            for (double speed : new double[]{.1, 8}) {
                for (int age : new int[]{0, 10, 16, 36, 55, 85, 99}) {
                    var lines = PatternGeometry.strokes(SHIELD_FRACTURE, age, 100, speed, size);
                    assertFalse(lines.isEmpty());
                    assertTrue(lines.size() <= 84);
                    for (var stroke : lines) {
                        assertTrue(stroke.a().length() < 3 * size && stroke.b().length() < 3 * size);
                    }
                }
                assertFalse(PatternGeometry.strokes(SHIELD_FRACTURE, 0, 1, speed, size).isEmpty());
                assertTrue(PatternGeometry.strokes(SHIELD_FRACTURE, 100, 100, speed, size).isEmpty());
            }
        }
    }
}
