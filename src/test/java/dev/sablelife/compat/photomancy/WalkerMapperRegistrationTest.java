package dev.sablelife.compat.photomancy;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class WalkerMapperRegistrationTest {
    private final Set<String> blocks = Set.of("walker_core", "connector_block");
    private final Map<String, Object> registry = new HashMap<>();
    private final WalkerMapperRegistration<String, Object> binding =
            new WalkerMapperRegistration<>(blocks, new Object(), registry::get);

    @Test void aConflictOnEitherCoreLeavesAllSlotsAndTheReceiverAlone() {
        for (var occupied : blocks) {
            registry.clear();
            registry.put(occupied, new Object());
            var initial = Map.copyOf(registry);
            var failure = assertThrows(IllegalStateException.class, () ->
                    binding.install(registry::put, () -> fail("Installed the receiver despite a core conflict")));
            assertTrue(failure.getMessage().contains(occupied));
            assertEquals(initial, registry);
            assertFalse(binding.active());
        }
    }

    @Test void receiverRequiresEveryCoreEvenAfterAnotherModReplacesOne() {
        var installed = new AtomicBoolean();
        binding.install(registry::put, () -> {
            assertEquals(blocks, registry.keySet());
            assertFalse(binding.active());
            installed.set(true);
        });
        assertTrue(installed.get() && binding.active());
        registry.put("connector_block", new Object());
        assertFalse(binding.active());
    }

    @Test void incompleteOrFailedRegistrationLeavesAllCallbacksDormant() {
        assertThrows(IllegalStateException.class, () -> binding.install((block, hook) -> {},
                () -> fail("Activated the receiver when the provider ignored the hooks")));
        assertFalse(binding.active());
        assertThrows(NoSuchMethodError.class, () -> binding.install(registry::put,
                () -> { throw new NoSuchMethodError("Provider failed while registering the receiver"); }));
        assertFalse(binding.active());
    }
}
