package dev.sablelife.client;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShaderParticleCompatTest {
    private int calls;

    private boolean broken() {
        if (++calls > 1) return true;
        throw new NoSuchMethodError("Simulated Iris API change");
    }

    @Test void missingApiFailureBackoffAndReload() throws ReflectiveOperationException {
        assertNull(new ShaderParticleCompat.Query(null).read());
        var handle = MethodHandles.lookup().findVirtual(getClass(), "broken", MethodType.methodType(boolean.class)).bindTo(this);
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var broken = new ShaderParticleCompat.Query(handle, clock::get);
        for (int i=0; i<100; i++) assertNull(broken.read());
        clock.set(4_999_999_999L);
        assertNull(broken.read());
        assertEquals(1, calls);
        clock.incrementAndGet();
        assertTrue(broken.read());
        assertEquals(2, calls);
        for (boolean on : new boolean[]{true,false}) {
            var replacement = new ShaderParticleCompat.Query(MethodHandles.constant(boolean.class,on));
            assertEquals(on, replacement.read());
        }
    }
}
