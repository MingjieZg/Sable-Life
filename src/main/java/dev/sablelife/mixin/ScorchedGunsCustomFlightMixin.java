package dev.sablelife.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
        "top.ribs.scguns.entity.projectile.BearPackShellProjectileEntity",
        "top.ribs.scguns.entity.projectile.OsborneSlugProjectileEntity",
        "top.ribs.scguns.entity.projectile.KrahgRoundProjectileEntity",
        "top.ribs.scguns.entity.projectile.BlazeRodProjectileEntity"
}, remap = false)
public abstract class ScorchedGunsCustomFlightMixin {
    // Osborne can stop at a real impact without entering its terrain-penetration callback.
    @Inject(method = "tick()V", at = {
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/BearPackShellProjectileEntity;onHitBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;DDD)V"),
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/OsborneSlugProjectileEntity;canBreakBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)Z"),
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/OsborneSlugProjectileEntity;canBreakBlock(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)Z"),
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/KrahgRoundProjectileEntity;onHitBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;DDD)V"),
            @At(value = "INVOKE", target = "Ltop/ribs/scguns/entity/projectile/BlazeRodProjectileEntity;onHitBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;DDD)V")
    }, require = 1, allow = 2)
    private void sablelife$hitBlock(CallbackInfo callback, @Local(index = 3) BlockHitResult hit) {
        ScorchedGunsHits.body((Entity) (Object) this, hit);
    }
}
