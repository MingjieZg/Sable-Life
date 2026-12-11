package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.sablelife.combat.BodyExplosionDamage;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.ShotballProjectileEntity", remap = false)
public abstract class ScorchedGunsShotballSplashMixin {
    @Shadow public abstract float getDamage();

    @Inject(method = "applySplashKnockback(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;F)V",
            at = @At("HEAD"), require = 1)
    private void sablelife$submitSplash(Entity primary, Vec3 center, float force, CallbackInfo callback,
                                        @Share("sablelife$shotballSplash") LocalRef<DamageSource> phase) {
        var projectile = (Entity) (Object) this;
        if (!(projectile.level() instanceof ServerLevel level) || !ScorchedGunsHits.stockRound(projectile)) return;
        float amount = getDamage() * .15F;
        if (!Float.isFinite(amount) || amount <= 0) return;
        var source = ScorchedGunsHits.bulletSource(level, projectile);
        if (source == null) return;
        phase.set(source);
        var excludedCore = primary instanceof EntityHitbox box && box.core() != null ? box.core().creatureId() : null;
        // The native five-block knockback envelope delivers damage only within three blocks.
        BodyExplosionDamage.externalDetonationPhase(level, center, source, 3, distance -> amount * (1 - distance / 5), excludedCore);
    }

    @WrapOperation(method = "applySplashKnockback(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true),
            require = 1, allow = 1)
    private boolean sablelife$splashReceiver(LivingEntity target, DamageSource source, float damage, Operation<Boolean> original,
                                             @Local(argsOnly = true) Entity primary,
                                             @Share("sablelife$shotballSplash") LocalRef<DamageSource> phase) {
        if (target instanceof EntityHitbox secondary && phase.get() != null) {
            if (primary instanceof EntityHitbox direct && direct.core() != null && direct.core() == secondary.core()) return false;
            source = phase.get();
        }
        return original.call(target, source, damage);
    }
}
