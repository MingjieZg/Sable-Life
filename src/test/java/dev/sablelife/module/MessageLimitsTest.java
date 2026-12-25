package dev.sablelife.module;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MessageLimitsTest {
    @Test void independentModulesAndCoresRespectTheExactDeadline() {
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var clock = new ModuleMessageDisplay.Cooldown();
        var limits = new MessageLimits(false, 24, 50, false, false);
        assertEquals(10, clock.reserve(a, limits, 10));
        assertEquals(11, clock.reserve(b, limits, 11));
        assertEquals(60, clock.reserve(a, limits, 11));
        assertEquals(60, clock.reserve(a, limits, 59));
        assertEquals(60, clock.reserve(a, limits, 60));
        assertEquals(61, clock.reserve(b, limits, 60));
        assertEquals(61, clock.reserve(b, limits, 61));
        assertEquals(81, clock.reserve(a, MessageLimits.DEFAULT, 62));
        assertEquals(62, new ModuleMessageDisplay.Cooldown().reserve(a, MessageLimits.DEFAULT, 62));
        assertEquals(62, clock.reserve(a, MessageLimits.UNRESTRICTED, 62));
    }

    @Test void limitsRoundTripAndValidateRows() {
        var limits = new MessageLimits(false, 24, 50, false, false);
        var tag = new CompoundTag();
        limits.write(tag);
        assertEquals(limits, MessageLimits.read(tag));
        assertFalse(limits.accepts("edit", "messageRadius", Double.NaN, ""));
        assertTrue(limits.accepts("edit", "messageRadius", 24, ""));
        assertFalse(limits.accepts("edit", "messageRadius", 25, ""));
        assertFalse(limits.accepts("edit", "messageGlobal", 1, ""));
        assertFalse(limits.accepts("edit", "messageInterval", 49, ""));
        assertFalse(limits.accepts("msg_row", "delay_after", 0, "49"));
        assertTrue(limits.accepts("msg_row", "delay_after", 0, "50"));
        assertFalse(limits.accepts("msg_row", "mode", 0, "+1"));
        assertTrue(limits.accepts("msg_row", "mode", 0, "2"));
        assertFalse(limits.accepts("msg_row", "subtitle", 0, "Blocked"));
        assertTrue(MessageLimits.UNRESTRICTED.accepts("msg_row", "mode", 0, "1"));
    }
}
