package dev.sablelife.api.core;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** A persistent follow/protection identity. An unresolved legacy name is still an owner. */
public record OwnerIdentity(String name, @Nullable UUID uuid) {
    public static final OwnerIdentity EMPTY = new OwnerIdentity("", null);

    public OwnerIdentity {
        java.util.Objects.requireNonNull(name);
        if (name.isEmpty() && uuid != null) throw new IllegalArgumentException("Missing owner name");
    }

    public boolean present() { return !name.isEmpty(); }
    public boolean resolved() { return uuid != null; }
}
