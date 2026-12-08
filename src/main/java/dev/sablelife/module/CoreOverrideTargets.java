package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;

/** Discards acquired combat targets when a core changes allegiance. */
public final class CoreOverrideTargets {
    public static void reset(HeartBlockEntity core) {
        core.clearRecentDamage();
        core.modules().resetOverrideTargets();
    }

    private CoreOverrideTargets() {}
}
