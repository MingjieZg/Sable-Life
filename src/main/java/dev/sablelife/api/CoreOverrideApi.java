package dev.sablelife.api;

import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerPlayer;

/** Server-thread API for add-ons that provide their own override delivery and charge mechanics. */
public final class CoreOverrideApi {
    public enum State { AVAILABLE, ACTIVE, COOLDOWN, UNAVAILABLE }
    public record Status(State state, int chargeSeconds, int remainingSeconds) {}

    /** Reads the required charge and, if applicable, the current control or cooldown in seconds. */
    public static Status status(HeartBlockEntity core, ServerPlayer player) {
        if (!onServerThread(core, player)) return new Status(State.UNAVAILABLE, 0, 0);
        var result = CoreOverride.status(core, player);
        var state = switch (result.state()) {
            case AVAILABLE -> State.AVAILABLE;
            case ACTIVE -> State.ACTIVE;
            case COOLDOWN -> State.COOLDOWN;
            case UNAVAILABLE -> State.UNAVAILABLE;
        };
        return new Status(state, state == State.AVAILABLE ? core.overrideSettings().chargeSeconds() : 0,
                result.remainingSeconds());
    }

    /** Starts an override after the caller validates its own interaction and delivery conditions. */
    public static boolean tryActivate(HeartBlockEntity core, ServerPlayer player) {
        return onServerThread(core, player) && CoreOverride.tryActivate(core, player);
    }

    private static boolean onServerThread(HeartBlockEntity core, ServerPlayer player) {
        return core != null && player != null && player.server.isSameThread();
    }

    private CoreOverrideApi() {}
}
