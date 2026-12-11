package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.turret.TurretProjectileEntity", remap = false)
public abstract class ScorchedGunsTurretShatterMixin {
    @ModifyExpressionValue(method = "traceShrapnelRay(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;", remap = true))
    private BlockHitResult sablelife$shrapnelBlock(BlockHitResult hit, Vec3 start, Vec3 end, float damage) {
        if (hit.getType() == HitResult.Type.BLOCK) {
            var arrow = (AbstractArrow) (Object) this;
            BodyDamageBridge.continuousRangedBody(arrow.damageSources().arrow(arrow, arrow.getOwner()), hit, damage);
        }
        return hit;
    }

    @WrapOperation(method = "traceShrapnelRay(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$shrapnelReceiver(Entity target, DamageSource source, float damage,
            Operation<Boolean> original) {
        if (target instanceof EntityHitbox && source.getDirectEntity() == (Object) this) {
            source = BodyDamageBridge.continuousRangedSource(source);
        }
        return original.call(target, source, damage);
    }
}
