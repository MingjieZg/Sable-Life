package dev.sablelife.combat;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.BlockHitResult;
import java.util.UUID;

/** Short-lived Ars combo conditions, shared by the contacts of one creature. */
final class ArsConditions {
    private long fireUntil, slowUntil, lastTick = Long.MIN_VALUE;
    private MobEffectInstance wither;
    private BlockHitResult block;
    private EntityHitbox pulseTarget;
    private UUID receiver;

    void prepare(EntityHitbox contact) {
        if (contact.level().getGameTime() < slowUntil) {
            contact.getActiveEffectsMap().put(MobEffects.MOVEMENT_SLOWDOWN,
                    new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 1));
        }
        if (contact.isInWaterOrRain()) fireUntil = 0;
    }

    void ignite(EntityHitbox contact, int ticks) {
        if (ticks > 0 && !contact.isInWaterOrRain())
            fireUntil = Math.max(fireUntil, contact.level().getGameTime() + ticks);
    }

    boolean burning(EntityHitbox contact) {
        return contact.level().getGameTime() < fireUntil;
    }

    boolean apply(EntityHitbox contact, MobEffectInstance effect) {
        if (effect.getDuration() <= 0) return false;
        if (effect.is(MobEffects.MOVEMENT_SLOWDOWN)) {
            slowUntil = Math.max(slowUntil, contact.level().getGameTime() + effect.getDuration());
            return true;
        }
        if (!effect.is(MobEffects.WITHER)) return false;
        if (wither == null) wither = new MobEffectInstance(effect);
        else if (!wither.update(effect)) return false;
        pulseTarget = null;
        block = contact.contact();
        receiver = contact.delegate == null ? null : contact.delegate.moduleId();
        return true;
    }

    boolean tick(HeartBlockEntity core) {
        if (!(core.getLevel() instanceof ServerLevel level) || core.isRemoved()
                || core.health().state() != HeartState.ALIVE) return false;
        long now = level.getGameTime();
        if (now == lastTick) return true;
        lastTick = now;
        if (wither != null) {
            try {
                if (!tickWither(level,core)) wither = null;
            } catch (RuntimeException | LinkageError failure) {
                wither = null;
                com.mojang.logging.LogUtils.getLogger().warn("Stopped Ars Wither damage",failure);
            }
        }
        if (wither == null) pulseTarget = null;
        return wither != null || now < fireUntil || now < slowUntil;
    }

    private boolean tickWither(ServerLevel level, HeartBlockEntity core) {
        if (receiver != null) {
            for (var box : core.modules().damageBoxes.entities())
                if (receiver.equals(box.moduleId()) && !box.isRemoved()) return wither.tick(box, () -> {});
            return false;
        }
        if (block == null) return false;
        // Avoid constructing a mob or walking the connected bodies on every timer tick.
        boolean pulse = wither.getEffect().value().shouldApplyEffectTickThisTick(wither.getDuration(),wither.getAmplifier());
        if (pulseTarget == null || pulse) {
            if (ArsHarmBridge.owner(level,block) != core) return false;
            if (pulseTarget == null) pulseTarget = ArsHarmBridge.contact(level,core,block,null);
            if (pulseTarget == null) return false;
            pulseTarget.setPos(dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,block.getBlockPos().getCenter()));
        }
        return wither.tick(pulseTarget, () -> {});
    }
}
