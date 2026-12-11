package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.ProjectileEntity", remap = false)
public abstract class ScorchedGunsProjectileMixin implements ScorchedGunsHits.ProjectileAccess {
    @Shadow public abstract float getDamage();
    @Shadow public abstract LivingEntity getShooter();

    // Both ports have already accepted the hit. The Neoforged port has also handled its shield result.
    @Inject(method = "onHit(Lnet/minecraft/world/phys/HitResult;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)V", at = {
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/ProjectileEntity;pushPhysicsStructure(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)V"),
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/ProjectileEntity;beginBlockHit(Lnet/minecraft/world/phys/BlockHitResult;)V")
    }, require = 1, allow = 1)
    private void sablelife$hitBody(HitResult hit, Vec3 start, Vec3 end, CallbackInfo callback) {
        if (hit instanceof BlockHitResult block)
            ScorchedGunsHits.body((Entity) (Object) this, block);
    }

    @WrapOperation(method = "onHitEntity(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$identifyReceiverHit(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        return original.call(target, ScorchedGunsHits.receiver((Entity) (Object) this, target, source, true), damage);
    }
}
