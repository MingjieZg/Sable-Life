package dev.sablelife.compat.photomancy;

import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Photomancy replaces existing mappings and has no unregister. Check all slots before writing any. */
final class WalkerMapperRegistration<B, M> {
    private final Set<B> blocks;
    private final M hook;
    private final Function<B, M> lookup;
    private boolean ready;

    WalkerMapperRegistration(Set<B> blocks, M hook, Function<B, M> lookup) {
        this.blocks = Set.copyOf(blocks);
        this.hook = hook;
        this.lookup = lookup;
    }

    void install(BiConsumer<B, M> register, Runnable complete) {
        if (blocks.isEmpty()) throw new IllegalStateException("No registered Walker core blocks");
        for (var block : blocks)
            if (lookup.apply(block) != null)
                throw new IllegalStateException("Walker core blueprint mapper already registered for " + block);
        for (var block : blocks) register.accept(block, hook);
        if (!ownsAll()) throw new IllegalStateException("Walker core blueprint mapper registration incomplete");
        complete.run();
        ready = true;
    }

    boolean active() {
        return ready && ownsAll();
    }

    private boolean ownsAll() {
        for (var block : blocks) if (lookup.apply(block) != hook) return false;
        return true;
    }
}
