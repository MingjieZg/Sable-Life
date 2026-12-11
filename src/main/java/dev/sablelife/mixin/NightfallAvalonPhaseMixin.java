package dev.sablelife.mixin;

import dev.sablelife.compat.nightfall.NightfallAvalonBridge;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Pseudo
@Mixin(targets = "com.merlin204.avalon.epicfight.animations.AvalonAttackAnimation$AvalonPhase", remap = false)
public abstract class NightfallAvalonPhaseMixin implements NightfallAvalonBridge.PhaseDamage {
    @Shadow @Final public float phaseDamageMulti;

    @Override public float sablelife$nightfallPhaseMultiplier() { return phaseDamageMulti; }

    @Inject(method = "resetAttackRecord", at = @At("HEAD"))
    private void sablelife$resetNightfallPhase(LivingEntityPatch<?> patch, CallbackInfo callback) {
        NightfallAvalonBridge.resetPhase(patch, (AttackAnimation.Phase)(Object)this);
    }
}
