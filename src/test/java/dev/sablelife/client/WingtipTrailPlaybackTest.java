package dev.sablelife.client;

import dev.sablelife.module.WingtipTrailPacket;
import dev.sablelife.module.WingtipTrailSyncPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class WingtipTrailPlaybackTest {
    @Test
    void asTheRenderedTipCatchesUpOnlyTheHeadMovesAndHistoryStaysFrozen() {
        var playback = new WingtipTrailPlayback();
        var history = new WingtipTrailState();
        var emitter = UUID.randomUUID();
        var body = UUID.randomUUID();
        var first = segment(emitter, body, 90).withRgb(0x3264EB);
        var second = segment(emitter, body, 91).withRgb(0xFC7432);
        playback.accept(first, 100);
        playback.accept(second, 101);
        playback.advance(history, ignored -> 89.9, 103);
        assertEquals(0, history.size());
        assertNull(WingtipTrailPlayback.liveHead(first, first.segment().start(), 89.9, 103));

        // Rotation can move the real tip off the straight chord between two server snapshots.
        var visibleTip = first.segment().start().add(2, .5, -.5);
        var head = WingtipTrailPlayback.liveHead(playback.first(emitter), visibleTip, 90.5, 103);
        assertEquals(first.segment().start(), head.packet().start());
        assertEquals(visibleTip, head.packet().end());
        assertEquals(first.segment().rgb(), head.packet().rgb());
        assertNull(WingtipTrailPlayback.liveHead(first, first.segment().start().add(-1, 0, 0), 90.75, 103));
        assertNull(WingtipTrailPlayback.liveHead(first, visibleTip, 91, 103));

        playback.advance(history, ignored -> 91.25, 104);
        assertEquals(1, history.size());
        var frozen = history.trails().iterator().next().getFirst();
        assertEquals(first.segment(), frozen.packet());
        assertEquals(104, frozen.born());
        assertEquals(second, playback.first(emitter));
        playback.advance(history, ignored -> 92, 105);
        assertEquals(first.segment(), history.trails().iterator().next().getFirst().packet());
        history.tick(263);
        assertEquals(2, history.size());
        history.tick(264);
        assertEquals(second.segment(), history.trails().iterator().next().getFirst().packet());
    }

    @Test
    void staleMissingBodyAndFallbackSegmentsCannotAccumulateOrReorderTheTrail() {
        var playback = new WingtipTrailPlayback();
        var history = new WingtipTrailState();
        var emitter = UUID.randomUUID();
        var body = UUID.randomUUID();
        var current = segment(emitter, body, 100);
        playback.accept(current, 110);
        playback.accept(segment(emitter, body, 99), 111);
        assertEquals(1, playback.size());
        playback.advance(history, ignored -> Double.NEGATIVE_INFINITY, 112);
        assertEquals(current, playback.first(emitter));
        assertEquals(0, history.size());

        playback.stop(emitter);
        playback.advance(history, ignored -> 101, 113);
        assertEquals(0, history.size());
        assertEquals(0, playback.size());
        playback.accept(current, 114);
        playback.advance(history, ignored -> Double.NEGATIVE_INFINITY, 115 + WingtipTrailPlayback.MAX_WAIT_TICKS);
        assertEquals(0, playback.size());
        assertEquals(0, history.size());

        for (int i = 0; i < WingtipTrailPlayback.MAX_PENDING + 5; i++)
            playback.accept(segment(UUID.randomUUID(), body, 100), 120);
        assertEquals(WingtipTrailPlayback.MAX_PENDING, playback.size());
        playback.clear();
        assertEquals(0, playback.size());
    }

    private static WingtipTrailSyncPacket segment(UUID emitter, UUID body, int frame) {
        var start = new Vec3(frame * 4, 12, 0);
        var segment = new WingtipTrailPacket(ResourceLocation.withDefaultNamespace("overworld"), emitter,
                start, start.add(4, 0, 0), .08f, 160, .65f, 64);
        return new WingtipTrailSyncPacket(segment, body, new Vec3(6, 64, 2), frame, frame + 1);
    }
}
