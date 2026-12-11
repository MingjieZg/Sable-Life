package dev.sablelife.client;

import dev.sablelife.module.WingtipTrailPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class WingtipTrailStateTest {
    @Test
    void eachWingFadesAtItsOwnAgeAndRemainsAtItsBirthPosition() {
        var state = new WingtipTrailState();
        var left = segment(UUID.randomUUID(), -3, 10);
        var right = segment(UUID.randomUUID(), 3, 20);
        state.accept(left, 100);
        state.accept(right, 100);

        assertEquals(1, WingtipTrailState.remaining(0, 10));
        assertEquals(.5, WingtipTrailState.remaining(5, 10));
        assertEquals(0, WingtipTrailState.remaining(10, 10));
        state.tick(109);
        assertEquals(2, state.size());
        assertEquals(left, state.trails().iterator().next().getFirst().packet());
        state.tick(110);
        assertEquals(1, state.size());
        assertEquals(right, state.trails().iterator().next().getFirst().packet());
        state.tick(120);
        assertEquals(0, state.size());
    }

    @Test
    void twoMovingWingtipsRetainEightSecondsOfSegments() {
        var state = new WingtipTrailState();
        var left = segment(UUID.randomUUID(), -3, 160);
        var right = segment(UUID.randomUUID(), 3, 160);
        for (long tick = 0; tick < 160; tick++) {
            state.tick(tick);
            state.accept(left, tick);
            state.accept(right, tick);
        }

        assertEquals(320, state.size());
        for (var trail : state.trails()) assertEquals(0, trail.getFirst().born());

        state.tick(160);
        assertEquals(318, state.size());
        for (var trail : state.trails()) assertEquals(1, trail.getFirst().born());
        state.tick(319);
        assertEquals(0, state.size());
    }

    @Test
    void boundsBurstHistoryAndClearsOnWorldChange() {
        var state = new WingtipTrailState();
        var emitter = segment(UUID.randomUUID(), 0, 60);
        for (int i = 0; i < 200; i++) state.accept(emitter, 0);
        assertEquals(WingtipTrailState.MAX_PER_EMITTER, state.size());
        for (int i = 0; i < 300; i++) state.accept(segment(UUID.randomUUID(), i, 60), 1);
        assertEquals(WingtipTrailState.MAX_SEGMENTS, state.size());
        state.clear();
        assertEquals(0, state.size());
        assertFalse(state.trails().iterator().hasNext());
    }

    private static WingtipTrailPacket segment(UUID module, double x, int life) {
        return new WingtipTrailPacket(ResourceLocation.withDefaultNamespace("overworld"), module,
                new Vec3(x, 12, 0), new Vec3(x, 12, 1), .08f, life, .65f, 64);
    }
}
