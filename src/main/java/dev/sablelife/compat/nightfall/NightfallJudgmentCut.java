package dev.sablelife.compat.nightfall;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.attack.AttackVolume;
import dev.sablelife.combat.BodyAttackVolumes;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.combat.NativeMeleeStrike;
import dev.sablelife.compat.epicfight.EpicFightBodyBridge;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartState;
import dev.sablelife.module.ArmorRules.HitType;
import dev.sablelife.ownership.LoadedCoreIndex;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/** Keeps structure contacts in the same cast and damage window as Nightfall's native target list. */
public final class NightfallJudgmentCut {
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath("efn", "biped/yamato_judgementcut_end");
    private static final int MAX_CONTACTS = 64;
    private static final int MAX_CAST_TICKS = 240;
    private static final double NATIVE_RANGE_SQUARED = 24 * 24;
    private static final Map<ServerPlayerPatch, Cast> CASTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Pulse> ACTIVE_PULSE = new ThreadLocal<>();

    private NightfallJudgmentCut() {}

    private record Cast(AnimationAccessor<? extends AttackAnimation> animation, ResourceKey<Level> dimension,
                        long start, Map<UUID, BlockPos> contacts) {}

    public static final class Pulse {
        private final ServerPlayerPatch patch;
        private final Cast cast;
        private final Pulse previous;
        private final Set<UUID> receiverCores = new HashSet<>();
        private EntityHitbox receiver;

        private Pulse(ServerPlayerPatch patch, Cast cast) {
            this.patch = patch;
            this.cast = cast;
            this.previous = ACTIVE_PULSE.get();
        }
    }

    public static void begin(Object animation, LivingEntityPatch<?> actor) {
        if (!(animation instanceof AttackAnimation attack) || !ANIMATION.equals(attack.getRegistryName())
                || !(actor instanceof ServerPlayerPatch patch) || !eligible(patch)) return;
        var level = patch.getOriginal().serverLevel();
        CASTS.put(patch, new Cast(attack.getAccessor(), level.dimension(), level.getGameTime(), new LinkedHashMap<>()));
    }

    public static void end(Object animation, LivingEntityPatch<?> actor) {
        if (animation instanceof AttackAnimation attack && ANIMATION.equals(attack.getRegistryName())
                && actor instanceof ServerPlayerPatch patch) CASTS.remove(patch);
    }

    public static List<Entity> scan(LivingEntityPatch<?> actor, AttackAnimation animation, Supplier<List<Entity>> nativeQuery) {
        if (!(actor instanceof ServerPlayerPatch patch) || !ANIMATION.equals(animation.getRegistryName())) return nativeQuery.get();
        var cast = liveCast(patch);
        if (cast == null || !cast.animation.equals(animation.getAccessor())) return nativeQuery.get();

        var samples = new ArrayList<AttackVolume>();
        var result = EpicFightBodyBridge.captureVolumes(samples, nativeQuery);
        if (samples.isEmpty()) return result;

        var player = patch.getOriginal();
        var level = player.serverLevel();
        var eye = SableBodyProbe.toWorld(level, player.getEyePosition());
        for (var hit : BodyAttackVolumes.query(level, eye, samples)) {
            var id = hit.heart().creatureId();
            if (cast.contacts.size() < MAX_CONTACTS || cast.contacts.containsKey(id)) {
                cast.contacts.put(id, hit.block());
            }
        }
        return result;
    }

    public static Pulse beginPulse(LivingEntityPatch<?> actor) {
        if (!(actor instanceof ServerPlayerPatch patch)) return null;
        var cast = liveCast(patch);
        if (cast == null) return null;
        var pulse = new Pulse(patch, cast);
        ACTIVE_PULSE.set(pulse);
        return pulse;
    }

    public static void closePulse(Pulse pulse) {
        if (pulse == null) return;
        if (pulse.previous == null) ACTIVE_PULSE.remove();
        else ACTIVE_PULSE.set(pulse.previous);
    }

    public static boolean receiver(LivingEntityPatch<?> actor, EntityHitbox receiver, Runnable nativeHit) {
        var pulse = ACTIVE_PULSE.get();
        if (pulse == null || pulse.patch != actor) return false;
        var core = receiver.core();
        if (core == null || core.getLevel() != receiver.level() || receiver.isRemoved() || !receiver.isAlive()
                || core.modules().damageBoxes.active(core, receiver.moduleId()) == null) return true;
        // The first eligible receiver owns this core for the pulse, including any cancellation by damage listeners.
        if (!pulse.receiverCores.add(core.creatureId())) return true;

        var previous = pulse.receiver;
        pulse.receiver = receiver;
        try (var scope = NativeMeleeStrike.receiver(receiver, pulse.patch.getOriginal(), true)) {
            nativeHit.run();
        } finally {
            pulse.receiver = previous;
        }
        return true;
    }

    public static boolean receiverInPulse(LivingEntity target) {
        var pulse = ACTIVE_PULSE.get();
        return pulse != null && pulse.receiver == target;
    }

    public static void settleBodies(Pulse pulse, double cutRate, double healthPercentage) {
        if (pulse == null || pulse.cast.contacts.isEmpty() || liveCast(pulse.patch) != pulse.cast) return;
        var player = pulse.patch.getOriginal();
        var level = player.serverLevel();
        var origin = SableBodyProbe.toWorld(level, player.position());
        for (var contact : pulse.cast.contacts.entrySet()) {
            if (pulse.receiverCores.contains(contact.getKey())) continue;
            var core = LoadedCoreIndex.find(level, contact.getKey());
            if (core == null || core.isRemoved() || core.isControlCore() || core.health().state() != HeartState.ALIVE
                    || EntityHitboxes.blocksStructure(core)) continue;
            var block = contact.getValue();
            if (!level.hasChunkAt(block) || level.getBlockState(block).isAir()) continue;
            var part = Sable.HELPER.getContaining(level, block);
            if (part == null || part.isRemoved() || !SableBodyProbe.connected(level, core.getBlockPos(), part.getUniqueId())) continue;
            var point = part.logicalPose().transformPosition(block.getCenter());
            if (!(origin.distanceToSqr(point) <= NATIVE_RANGE_SQUARED)) continue;

            // HurtEntity uses a fresh source without the scan animation's phase damage modifier.
            var source = pulse.patch.getDamageSource(pulse.cast.animation, InteractionHand.MAIN_HAND);
            float base = EpicFightBodyBridge.damage(pulse.patch, InteractionHand.MAIN_HAND, source);
            float before = core.health().current();
            if (BodyDamageBridge.scopedMelee(player, core, block, point, base)) {
                pulse.patch.setLastAttackSuccess(true);
                EpicFightBodyBridge.chargeWeapon(pulse.patch, source, before - core.health().current());
            }
            // Nightfall delivers its percentage component separately through generic damage.
            if (core.health().state() == HeartState.ALIVE) {
                float supplement = (float)cutRate * (core.health().maximum() * (float)healthPercentage);
                BodyDamageBridge.scopedMelee(player, core, block, point, supplement, HitType.OTHER);
            }
        }
    }

    private static Cast liveCast(ServerPlayerPatch patch) {
        var cast = CASTS.get(patch);
        if (cast == null) return null;
        var level = patch.getOriginal().serverLevel();
        long age = level.getGameTime() - cast.start;
        if (eligible(patch) && cast.dimension.equals(level.dimension()) && age >= 0 && age <= MAX_CAST_TICKS) return cast;
        CASTS.remove(patch);
        return null;
    }

    private static boolean eligible(ServerPlayerPatch patch) {
        var player = patch.getOriginal();
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && patch.isEpicFightMode();
    }
}
