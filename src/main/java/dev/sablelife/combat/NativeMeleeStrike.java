package dev.sablelife.combat;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Identifies the native damage calls made while one verified compatibility hook resolves a receiver hit. */
public final class NativeMeleeStrike {
    private static final int MAX_TARGETS = 64;
    private static final ThreadLocal<ReceiverScope> ACTIVE = new ThreadLocal<>();

    record HitKey(Object strike, DamageSource source) {}

    /** One native damage phase, with a common claim for every representation of the same heart. */
    public static final class Phase implements AutoCloseable {
        private final WeakReference<LivingEntity> attacker;
        private final WeakReference<Level> level;
        private final Set<UUID> targets = new HashSet<>();
        private boolean closed;

        public Phase(LivingEntity attacker) {
            this.attacker = new WeakReference<>(Objects.requireNonNull(attacker));
            level = new WeakReference<>(attacker.level());
        }

        public LivingEntity attacker() {
            var actor = attacker.get();
            return !closed && actor != null && actor.level() == level.get() && actor.level() instanceof ServerLevel server
                    && server.getServer().isSameThread() && !actor.isSpectator() && actor.isAlive() && !actor.isRemoved()
                    ? actor : null;
        }

        public boolean claimed(HeartBlockEntity core) {
            return targets.contains(core.creatureId());
        }

        public boolean full() {
            return targets.size() >= MAX_TARGETS;
        }

        public boolean skipsReceiver(Entity target) {
            return target instanceof EntityHitbox receiver && receiver.core() != null && (full() || claimed(receiver.core()));
        }

        public <T> T hitReceiver(Entity target, DamageSource source, Predicate<DamageSource> supplement,
                                 Supplier<T> nativeAttack, T skipped) {
            var actor = attacker();
            if (actor == null || target == null || target.level() != actor.level() || target.isRemoved()) return skipped;
            if (!(target instanceof EntityHitbox receiver) || receiver.core() == null) return nativeAttack.get();
            var core = receiver.core();
            if (source == null || source.getEntity() != actor || core.getLevel() != actor.level() || core.isRemoved()
                    || core.health().state() != HeartState.ALIVE || skipsReceiver(receiver)
                    || core.modules().damageBoxes.active(core, receiver.moduleId()) == null
                    || !EntityHitboxes.allowed(core, source)) return skipped;
            // An accepted contact owns the phase even if a listener later cancels damage.
            targets.add(core.creatureId());
            try (var scope = receiver(receiver, incoming -> incoming == source || supplement != null && supplement.test(incoming))) {
                return nativeAttack.get();
            }
        }

        public boolean hitBody(HeartBlockEntity core, BlockPos block, Vec3 point, DamageSource source, float amount) {
            var actor = attacker();
            if (actor == null || core.getLevel() != actor.level() || core.isRemoved() || core.isControlCore()
                    || core.health().state() != HeartState.ALIVE || !Float.isFinite(amount) || amount <= 0
                    || !Double.isFinite(point.lengthSqr()) || full() || claimed(core) || EntityHitboxes.blocksStructure(core)) return false;
            var server = (ServerLevel)actor.level();
            if (!server.hasChunkAt(block) || server.getBlockState(block).isAir() || !BodyCombat.ownsDamageBlock(server, core, block)
                    || (source == null ? !(actor instanceof ServerPlayer) : source.getEntity() != actor || !EntityHitboxes.allowed(core, source))) return false;
            targets.add(core.creatureId());
            if (source == null) return BodyDamageBridge.scopedMelee((ServerPlayer)actor, core, block, point, amount);
            return BodyDamageBridge.scopedMelee(actor, core, block, point, source, amount);
        }

        @Override public void close() {
            closed = true;
            targets.clear();
        }
    }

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
