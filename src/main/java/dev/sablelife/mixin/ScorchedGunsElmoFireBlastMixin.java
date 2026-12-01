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
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.ProjectileEntity", remap = false)
public abstract class ScorchedGunsElmoFireBlastMixin {
    @Inject(method = {"createFireExplosion(Lnet/minecraft/world/entity/Entity;FZ)V", "createSoulFireExplosion(Lnet/minecraft/world/entity/Entity;FZ)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;", remap = true),
            require = 2, allow = 2)
    private static void sablelife$fireBurst(Entity charge, float radius, boolean fire, CallbackInfo callback,
                                           @Share("sablelife$fireBurst") LocalRef<DamageSource> phase) {
        if (charge.level() instanceof ServerLevel level) {
            phase.set(ScorchedGunsFireDamage.begin(level, charge.position(), radius, 4, level.damageSources().inFire()));
        }
    }

    @WrapOperation(method = {"createFireExplosion(Lnet/minecraft/world/entity/Entity;FZ)V", "createSoulFireExplosion(Lnet/minecraft/world/entity/Entity;FZ)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true),
            require = 2, allow = 2)
    private static boolean sablelife$fireReceiver(LivingEntity target, DamageSource source, float damage,
                                                  Operation<Boolean> original,
                                                  @Share("sablelife$fireBurst") LocalRef<DamageSource> phase) {
        return original.call(target, ScorchedGunsFireDamage.receiver(target, source, phase.get()), damage);
    }
}
