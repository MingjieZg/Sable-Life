package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.compat.nightfall.NightfallAvalonBridge;
import java.util.List;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

@Pseudo
@Mixin(targets = "com.merlin204.avalon.epicfight.animations.AvalonAttackAnimation", remap = false)
public abstract class NightfallAvalonAttackMixin {
    @Shadow @Final private float damageMulti;

    @Inject(method = "begin", at = @At("HEAD"))
    private void sablelife$beginNightfallAttack(LivingEntityPatch<?> patch, CallbackInfo callback) {
        NightfallAvalonBridge.beginAnimation(patch, (AttackAnimation)(Object)this);
    }

    @Inject(method = "end", at = @At("HEAD"))
    private void sablelife$endNightfallAttack(LivingEntityPatch<?> patch, AssetAccessor<? extends DynamicAnimation> next,
                                             boolean ended, CallbackInfo callback) {
        NightfallAvalonBridge.endAnimation(patch, (AttackAnimation)(Object)this);
    }

    @WrapMethod(method = "hurtCollidingEntities")
    private void sablelife$resolveNightfallAttack(LivingEntityPatch<?> patch, float previous, float current,
                                                 EntityState previousState, EntityState state,
                                                 AttackAnimation.Phase phase, Operation<Void> original) {
        try (var frame = NightfallAvalonBridge.open(patch, (AttackAnimation)(Object)this, phase)) {
            original.call(patch, previous, current, previousState, state, phase);
            NightfallAvalonBridge.finish(frame, damageMulti);
        }
    }

    @WrapOperation(method = "hurtCollidingEntities", at = @At(value = "INVOKE", target =
            "Lyesman/epicfight/api/animation/types/AttackAnimation$Phase;getCollidingEntities(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/api/animation/types/AttackAnimation;FFF)Ljava/util/List;"))
    private List<Entity> sablelife$sampleNightfallAttack(AttackAnimation.Phase phase, LivingEntityPatch<?> patch,
                                                         AttackAnimation animation, float previous, float current,
                                                         float speed, Operation<List<Entity>> original) {
        return NightfallAvalonBridge.colliders(patch, animation, phase,
                () -> original.call(phase, patch, animation, previous, current, speed));
    }

    @WrapOperation(method = "hurtCollidingEntities", at = @At(value = "INVOKE", target =
            "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;isTargetInvulnerable(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean sablelife$skipNightfallAliases(LivingEntityPatch<?> patch, Entity target, Operation<Boolean> original) {
        return NightfallAvalonBridge.skipReceiver(patch, (AttackAnimation)(Object)this, target) || original.call(patch, target);
    }

    @WrapOperation(method = "hurtCollidingEntities", at = @At(value = "INVOKE", target =
            "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;attack(Lyesman/epicfight/world/damagesource/EpicFightDamageSource;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/InteractionHand;)Lyesman/epicfight/api/utils/AttackResult;"))
    private AttackResult sablelife$recordNightfallReceiver(LivingEntityPatch<?> patch, EpicFightDamageSource source,
                                                           Entity target, InteractionHand hand, Operation<AttackResult> original) {
        return NightfallAvalonBridge.receiverAttack(patch, (AttackAnimation)(Object)this, target, source,
                () -> original.call(patch, source, target, hand));
    }
}
