package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.nightfall.NightfallJudgmentCut;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Pseudo
@Mixin(targets = "com.hm.efn.util.yamato.DMC_V_JC_Server", remap = false)
public abstract class NightfallJudgmentCutServerMixin {
    @Shadow private static double getCutRate() { throw new AssertionError(); }
    @Shadow private static double getHealthPercentage() { throw new AssertionError(); }

    @WrapMethod(method = "postAttack")
    private static void sablelife$cutPulse(LivingEntityPatch<?> patch, Operation<Void> original) {
        var pulse = NightfallJudgmentCut.beginPulse(patch);
        try {
            original.call(patch);
            if (pulse != null) NightfallJudgmentCut.settleBodies(pulse, getCutRate(), getHealthPercentage());
        } finally {
            NightfallJudgmentCut.closePulse(pulse);
        }
    }

    @WrapOperation(method = "lambda$postAttack$1", at = @At(value = "INVOKE", target = "Lcom/hm/efn/util/yamato/DMC_V_JC_Server;HurtEntity(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/entity/Entity;Lyesman/epicfight/api/animation/AnimationManager$AnimationAccessor;FF)V"))
    private static void sablelife$routeReceiver(LivingEntityPatch<?> patch, Entity target,
                                                  AnimationAccessor<? extends AttackAnimation> animation,
                                                  float damage, float cut, Operation<Void> original) {
        if (target instanceof EntityHitbox receiver && NightfallJudgmentCut.receiver(patch, receiver,
                () -> original.call(patch, target, animation, damage, cut))) return;
        original.call(patch, target, animation, damage, cut);
    }

    @WrapOperation(method = "HurtEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getMaxHealth()F"))
    private static float sablelife$ownedHealth(LivingEntity target, Operation<Float> original) {
        if (NightfallJudgmentCut.receiverInPulse(target) && target instanceof EntityHitbox receiver) {
            return receiver.core().health().maximum();
        }
        return original.call(target);
    }

    @WrapOperation(method = "HurtEntity", at = @At(value = "INVOKE", target = "Lcom/hm/efn/util/yamato/DMC_V_JC_Server;isBoss(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private static boolean sablelife$keepDamageRouting(LivingEntity target, Operation<Boolean> original) {
        return !NightfallJudgmentCut.receiverInPulse(target) && original.call(target);
    }
}
