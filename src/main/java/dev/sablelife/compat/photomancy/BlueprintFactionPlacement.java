package dev.sablelife.compat.photomancy;

import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Predicate;
import java.util.function.Supplier;

/** Carries the authorized caller only through one synchronous placement session. */
public final class BlueprintFactionPlacement {
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();

    private static final class Scope {
        final ServerLevel level;
        final ServerPlayer actor;
        final ServerPlayer recipient;
        final boolean trustedLocal;
        Object session;
        boolean factionPending;

        Scope(ServerLevel level, ServerPlayer actor, ServerPlayer recipient, boolean trustedLocal) {
            this.level = level;
            this.actor = actor;
            this.recipient = recipient;
            this.trustedLocal = trustedLocal;
        }
    }

    public record Result<T>(T value, boolean factionPending) {}

    public static <T> T withActor(ServerLevel level, ServerPlayer actor, Supplier<T> action) {
        var scope = inServer(level, actor) ? new Scope(level, actor, null, false) : null;
        return withScope(scope, action);
    }

    public static <T> Result<T> trackPlayerPlacement(ServerLevel level, ServerPlayer actor, ServerPlayer recipient,
                                                     Supplier<T> action) {
        var authorizedActor = inServer(level, actor) ? actor : null;
        var player = inServer(level, recipient) ? recipient : null;
        var scope = authorizedActor == null && player == null ? null : new Scope(level, authorizedActor, player, false);
        var result = withScope(scope, action);
        return new Result<>(result, scope != null && scope.factionPending);
    }

    public static <T> T withReminder(ServerLevel level, ServerPlayer actor, ServerPlayer recipient,
                                      Supplier<T> action, Predicate<T> succeeded) {
        var placement = trackPlayerPlacement(level, actor, recipient, action);
        if (placement.factionPending() && succeeded.test(placement.value())) {
            recipient.displayClientMessage(pendingFactionMessage(), false);
        }
        return placement.value();
    }

    public static Component pendingFactionMessage() {
        return Component.translatable("command.sablelife.blueprint.faction_pending");
    }

    private static boolean inServer(ServerLevel level, ServerPlayer player) {
        return player != null && player.getServer() == level.getServer();
    }

    public static <T> T withTrustedLocal(ServerLevel level, Supplier<T> action) {
        return withScope(new Scope(level, null, null, true), action);
    }

    private static <T> T withScope(Scope scope, Supplier<T> action) {
        var previous = ACTIVE.get();
        if (scope == null) ACTIVE.remove();
        else ACTIVE.set(scope);
        try {
            return action.get();
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    static void observe(ServerLevel level, Object session) {
        var scope = ACTIVE.get();
        if (scope != null && scope.level == level && scope.session == null) scope.session = session;
    }

    static void recordPendingFaction(ServerLevel level, Object session, HeartBlockEntity heart) {
        var scope = ACTIVE.get();
        if (scope != null && scope.level == level && scope.session == session && scope.recipient != null
                && !scope.factionPending && heart.relations().hasPendingBlueprintFaction()
                && heart.canAccessEditor(scope.recipient)) {
            scope.factionPending = true;
        }
    }

    static ServerPlayer actor(ServerLevel level, Object session) {
        var scope = ACTIVE.get();
        return scope != null && scope.level == level && scope.session == session ? scope.actor : null;
    }

    static boolean trustedLocal(ServerLevel level, Object session) {
        var scope = ACTIVE.get();
        return scope != null && scope.level == level && scope.session == session && scope.trustedLocal;
    }

    private BlueprintFactionPlacement() {}
}
