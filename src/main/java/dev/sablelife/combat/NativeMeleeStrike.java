package dev.sablelife.combat;

import java.util.function.Predicate;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;

/** Identifies the native damage calls made while one verified compatibility hook resolves a receiver hit. */
public final class NativeMeleeStrike {
    private static final ThreadLocal<ReceiverScope> ACTIVE = new ThreadLocal<>();

    record HitKey(Object strike, DamageSource source) {}

    public static final class ReceiverScope implements AutoCloseable {
        private final Object strike = new Object();
        private final EntityHitbox receiver;
        private final Predicate<DamageSource> sources;
        private final ReceiverScope previous;
        private boolean queued;

        private ReceiverScope(EntityHitbox receiver, Predicate<DamageSource> sources) {
            this.receiver = receiver;
            this.sources = sources;
            previous = ACTIVE.get();
            ACTIVE.set(this);
        }

        public boolean queued() { return queued; }

        HitKey key(DamageSource source) {
            queued = true;
            return new HitKey(strike, source);
        }

        @Override public void close() {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    public static ReceiverScope receiver(EntityHitbox receiver, Entity attacker, boolean ownerlessSupplement) {
        return receiver(receiver, source -> source.getEntity() == attacker || ownerlessSupplement
                && source.getEntity() == null && source.getDirectEntity() == null && source.is(DamageTypes.GENERIC));
    }

    public static ReceiverScope receiver(EntityHitbox receiver, Predicate<DamageSource> sources) {
        return new ReceiverScope(receiver, sources);
    }

    static ReceiverScope current(EntityHitbox receiver, DamageSource source) {
        var scope = ACTIVE.get();
        return scope != null && scope.receiver == receiver && scope.sources.test(source) ? scope : null;
    }

    private NativeMeleeStrike() {}
}
