package dev.sablelife.mixin;

import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.combat.ExternalProjectileDamageSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** CBC can omit the projectile from its damage source. Recover it only for our receivers. */
@Pseudo
@Mixin(targets = {"rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile",
        "rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile"}, remap = false)
public abstract class CannonReceiverMixin {
    @Inject(method = "getEntityDamage(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/damagesource/DamageSource;",
            at = @At("RETURN"), cancellable = true)
    private void sablelife$identifyShell(Entity target, CallbackInfoReturnable<DamageSource> result) {
        var source = result.getReturnValue();
        if (target instanceof EntityHitbox && source != null && source.getDirectEntity() == null)
            result.setReturnValue(new ExternalProjectileDamageSource(source, (Entity)(Object)this));
    }
}
