package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.sablelife.compat.weapons.ScorchedGunsFireDamage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.FireGrenadeRoundEntity", remap = false)
public abstract class ScorchedGunsElmoFireGrenadeMixin {
    @Inject(method = "applyFireDamageAndPlacement(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;FLnet/minecraft/world/entity/Entity;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;", remap = true))
    private void sablelife$fireBurst(Level level, Vec3 center, float radius, Entity charge, CallbackInfo callback,
                                     @Share("sablelife$fireBurst") LocalRef<DamageSource> phase) {
        if (level instanceof ServerLevel server) {
            phase.set(ScorchedGunsFireDamage.begin(server, center, radius, 3, server.damageSources().inFire()));
        }
    }

    @WrapOperation(method = "applyFireDamageAndPlacement(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;FLnet/minecraft/world/entity/Entity;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$fireReceiver(LivingEntity target, DamageSource source, float damage,
                                           Operation<Boolean> original,
                                           @Share("sablelife$fireBurst") LocalRef<DamageSource> phase) {
        return original.call(target, ScorchedGunsFireDamage.receiver(target, source, phase.get()), damage);
    }
}
