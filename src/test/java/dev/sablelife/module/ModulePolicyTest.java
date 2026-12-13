package dev.sablelife.module;

import java.util.BitSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModulePolicyTest {
    @Test void allFourWordsAreIndependentIncludingSignBits() {
        var policy = new ModuleAvailability.Policy();
        var enabled = new BitSet();
        enabled.set(63);
        assertFalse(policy.changed(256, enabled::get));
        for (int bit=0; bit<256; bit++) {
            enabled.flip(bit);
            assertTrue(policy.changed(256, enabled::get), "Change missed at bit " + bit);
            assertFalse(policy.changed(256, enabled::get));
        }
        assertThrows(IllegalStateException.class, () -> policy.changed(257, enabled::get));
    }
}
