package dev.sablelife.api.core;

import net.neoforged.bus.api.Event;

/** Server game-bus notification after an ownership change was committed. */
public final class OwnerChangedEvent extends Event {
    private final OwnerChange change;

    public OwnerChangedEvent(OwnerChange change) {
        this.change = change;
    }

    public OwnerChange change() { return change; }
}
