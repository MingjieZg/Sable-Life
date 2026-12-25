package dev.sablelife.api.core;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Cancelable server game-bus event before commit. Reentrant changes are rejected. */
public final class OwnerChangingEvent extends Event implements ICancellableEvent {
    private final OwnerChange change;

    public OwnerChangingEvent(OwnerChange change) {
        this.change = change;
    }

    public OwnerChange change() { return change; }
}
