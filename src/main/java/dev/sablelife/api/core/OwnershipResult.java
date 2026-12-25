package dev.sablelife.api.core;

/** Only SUCCESS represents a new commit. A rejected attempt has no ownership side effects. */
public enum OwnershipResult {
    SUCCESS, UNCHANGED, ALREADY_OWNED, NO_PLAYER, DENIED, CANCELLED, STALE,
    UNAVAILABLE, INVALID, OVERRIDDEN, FACTION_DENIED, BUSY, LISTENER_FAILED;

    public boolean success() { return this == SUCCESS; }
}
