package dev.sablelife.compat.nightfall;

import dev.sablelife.attack.AttackVolume;
import dev.sablelife.combat.BodyAttackVolumes;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.combat.NativeMeleeStrike;
import dev.sablelife.compat.epicfight.EpicFightBodyBridge;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import yesman.epicfight.api.animation.property.AnimationProperty.AttackPhaseProperty;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

/** Adds structural targets to Nightfall's Avalon collision loop while sharing each phase with its native receivers. */
public final class NightfallAvalonBridge {
    private static final int MAX_TARGETS = 64;
    private static final Map<ServerPlayerPatch, AnimationHits> ACTIVE = new WeakHashMap<>();
    private static final ThreadLocal<Frame> CURRENT = new ThreadLocal<>();

    public interface PhaseDamage {
        float sablelife$nightfallPhaseMultiplier();
    }

    private record AnimationHits(AttackAnimation animation, Map<AttackAnimation.Phase, Set<UUID>> phases) {
        AnimationHits(AttackAnimation animation) { this(animation, new IdentityHashMap<>()); }
    }

    public static final class Frame implements AutoCloseable {
        private final ServerPlayerPatch player;
        private final AttackAnimation animation;
        private final AttackAnimation.Phase phase;
        private final AnimationHits state;
        private final List<AttackVolume> volumes = new ArrayList<>();
        private final Frame previous;
        private int nativeCandidates;

        private Frame(ServerPlayerPatch player, AttackAnimation animation, AttackAnimation.Phase phase, AnimationHits state) {
            this.player = player;
            this.animation = animation;
            this.phase = phase;
            this.state = state;
            previous = CURRENT.get();
            CURRENT.set(this);
        }

        private Set<UUID> targets() {
            return state.phases.computeIfAbsent(phase, ignored -> new HashSet<>());
        }

        @Override public void close() {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    private static boolean nightfall(AttackAnimation animation) {
        return animation.getAccessor() != null && animation.getAccessor().registryName() != null
                && animation.getAccessor().registryName().getNamespace().equals("efn");
    }

    public static void beginAnimation(LivingEntityPatch<?> patch, AttackAnimation animation) {
        if (patch instanceof ServerPlayerPatch player && nightfall(animation)) {
            ACTIVE.put(player, new AnimationHits(animation));
        }
    }

    public static void endAnimation(LivingEntityPatch<?> patch, AttackAnimation animation) {
        if (patch instanceof ServerPlayerPatch player) {
            var state = ACTIVE.get(player);
            if (state != null && state.animation == animation) ACTIVE.remove(player);
        }
    }

    public static void resetPhase(LivingEntityPatch<?> patch, AttackAnimation.Phase phase) {
        if (patch instanceof ServerPlayerPatch player) {
            var state = ACTIVE.get(player);
            if (state != null) state.phases.remove(phase);
        }
    }

    public static Frame open(LivingEntityPatch<?> patch, AttackAnimation animation, AttackAnimation.Phase phase) {
        if (!(patch instanceof ServerPlayerPatch player) || !player.isEpicFightMode() || player.getOriginal().isSpectator()
                || phase.hand != InteractionHand.MAIN_HAND || !nightfall(animation)) return null;
        var state = ACTIVE.get(player);
        if (state == null || state.animation != animation) {
            state = new AnimationHits(animation);
            ACTIVE.put(player, state);
        }
        return new Frame(player, animation, phase, state);
    }

    private static Frame frame(LivingEntityPatch<?> patch, AttackAnimation animation) {
        var frame = CURRENT.get();
        return frame != null && frame.player == patch && frame.animation == animation ? frame : null;
    }

    public static List<Entity> colliders(LivingEntityPatch<?> patch, AttackAnimation animation, AttackAnimation.Phase phase,
                                         Supplier<List<Entity>> nativeQuery) {
        var frame = frame(patch, animation);
        if (frame == null || frame.phase != phase) return nativeQuery.get();
        var candidates = EpicFightBodyBridge.captureVolumes(frame.volumes, nativeQuery);
        frame.nativeCandidates = candidates.size();
        return candidates;
    }

    public static boolean skipReceiver(LivingEntityPatch<?> patch, AttackAnimation animation, Entity target) {
        var frame = frame(patch, animation);
        if (frame == null || !(target instanceof EntityHitbox receiver) || receiver.core() == null) return false;
        var targets = frame.targets();
        return targets.size() >= MAX_TARGETS || targets.contains(receiver.core().creatureId());
    }

    public static AttackResult receiverAttack(LivingEntityPatch<?> patch, AttackAnimation animation, Entity target,
                                              EpicFightDamageSource source, Supplier<AttackResult> nativeAttack) {
        var frame = frame(patch, animation);
        if (frame == null || !(target instanceof EntityHitbox receiver) || receiver.core() == null) return nativeAttack.get();
        // Avalon has accepted this receiver after its native phase, line-of-sight and invulnerability checks.
        if (!frame.targets().add(receiver.core().creatureId())) return AttackResult.missed(0);
        try (var scope = NativeMeleeStrike.receiver(receiver, incoming -> incoming == source
                || incoming.getEntity() == frame.player.getOriginal() && incoming.is(NightfallBroadblade.EXTRA_DAMAGE))) {
            return nativeAttack.get();
        }
    }

    public static void finish(Frame frame, float animationMultiplier) {
        if (frame == null || frame.volumes.isEmpty() || ACTIVE.get(frame.player) != frame.state) return;
        var patch = frame.player;
        var player = patch.getOriginal();
        var phase = frame.phase;
        var targets = frame.targets();
        if (targets.size() >= MAX_TARGETS) return;
        var eye = SableBodyProbe.toWorld(player.level(), player.getEyePosition());
        var contacts = BodyAttackVolumes.query(player.serverLevel(), eye, frame.volumes);
        var hits = contacts.stream().filter(hit -> hit.heart().health().state() == HeartState.ALIVE
                && !EntityHitboxes.blocksStructure(hit.heart())).toList();
        if (hits.stream().allMatch(hit -> targets.contains(hit.heart().creatureId()))) return;
        float multiplier = animationMultiplier * (phase instanceof PhaseDamage access ? access.sablelife$nightfallPhaseMultiplier() : 1);
        if (!Float.isFinite(multiplier) || multiplier <= 0) return;
        var source = patch.getDamageSource(frame.animation.getAccessor(), phase.hand);
        source.attachDamageModifier(ValueModifier.multiplier(multiplier));
        phase.getProperty(AttackPhaseProperty.SOURCE_TAG).ifPresent(tags -> tags.forEach(source::addRuntimeTag));
        NightfallInvincibleDamage.attach(patch, source);
        if (frame.nativeCandidates == 0 && hits.size() == 1) NightfallBroadblade.applySingleTarget(patch, source);
        float damage = EpicFightBodyBridge.damage(patch, phase.hand, source);
        if (damage <= 0) return;
        for (var hit : hits) {
            if (targets.size() >= MAX_TARGETS) break;
            if (!targets.add(hit.heart().creatureId())) continue;
            float before = hit.heart().health().current();
            if (BodyDamageBridge.scopedMelee(player, hit.heart(), hit.block(), hit.point(), damage)) {
                patch.setLastAttackSuccess(true);
                EpicFightBodyBridge.chargeWeapon(patch, source, before - hit.heart().health().current());
            }
        }
    }

    private NightfallAvalonBridge() {}
}
