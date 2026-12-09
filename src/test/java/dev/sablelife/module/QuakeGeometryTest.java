package dev.sablelife.module;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuakeGeometryTest {
    @Test void FastFrontSweepsIntermediateTargetsButStaysInsideTheLine() {
        assertTrue(QuakeGeometry.crossed(false, 3, .9, 3.1, 1, 5, 2, 10));
        assertFalse(QuakeGeometry.crossed(false, 3, 1.1, 3.2, 1, 5, 2, 10));
        assertFalse(QuakeGeometry.crossed(false, -1, 0, 1, 0, 2, 2, 10));
        assertFalse(QuakeGeometry.crossed(false, 11, 0, 11, 8, 12, 2, 10));
    }
    @Test void RingWorksInEveryDirectionButNotBehindThePassedFront() {
        assertTrue(QuakeGeometry.crossed(true, -3, 4, 5, 4, 6, 1, 10));
        assertFalse(QuakeGeometry.crossed(true, 1, 0, 1, 4, 6, 1, 10));
    }
    @Test void ReverseFrontStartsAtTheFarEdgeAndSweepsWithoutExtendingTheFootprint() {
        double range = 10;
        assertEquals(10, QuakeGeometry.frontDistance(-1, range, true));
        assertEquals(0, QuakeGeometry.frontDistance(11, range, true));
        double previous = QuakeGeometry.frontDistance(1, range, true);
        double current = QuakeGeometry.frontDistance(6, range, true);
        assertTrue(QuakeGeometry.crossed(false, 6, .9, 6.1, previous, current, 2, range));
        assertTrue(QuakeGeometry.crossed(true, -6, 0, 6, previous, current, 2, range));
        assertFalse(QuakeGeometry.crossed(false, 6, 1.1, 6.1, previous, current, 2, range));
        assertFalse(QuakeGeometry.crossed(true, 2, 0, 2, previous, current, 2, range));
        assertFalse(QuakeGeometry.crossed(false, 10.5, 0, 10.5, previous, current, 2, range));
    }

    @Test void LaunchHeightMatchesVanillaDiscreteGravityAcrossTheSettingRange() {
        assertEquals(0, QuakeGeometry.launchSpeed(0));
        for (double height : new double[]{.1, 1, 3, 10, 20, 32}) {
            double speed = QuakeGeometry.launchSpeed(height), y = 0;
            while (speed > 0) { y += speed; speed = (speed - .08) * .98; }
            assertEquals(height, y, 1e-6);
        }
    }
}
