package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.ExternalProjectileDamageSource;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.ShotballProjectileEntity", remap = false)
public abstract class ScorchedGunsShotballMixin implements ScorchedGunsHits.DirectRound, ExternalProjectileDamageSource.RepeatedImpact {
    @Shadow private float currentDamageMultiplier;
    @Shadow public abstract float getDamage();

    @Inject(method = "handleBlockCollision(Lnet/minecraft/world/phys/BlockHitResult;)V", at = @At("HEAD"), require = 1)
    private void sablelife$hitBody(BlockHitResult hit, CallbackInfo callback) {
        // The native block callback uses this amount before advancing the bounce multiplier.
        ScorchedGunsHits.body((Entity) (Object) this, hit, getDamage() * currentDamageMultiplier);
    }

    @WrapOperation(method = "handleEntityCollision(Ltop/ribs/scguns/entity/projectile/ProjectileEntity$EntityResult;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true),
            require = 1, allow = 1)
    private boolean sablelife$hitReceiver(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        var resolved = ScorchedGunsHits.receiver((Entity) (Object) this, target, source, true);
        return original.call(target, resolved, damage);
    }

}
