package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.BodyExplosionDamage;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.BlazeRodProjectileEntity", remap = false)
public abstract class ScorchedGunsElmoBlazeSplashMixin {
    @WrapOperation(method = "triggerMiniExplosion(Lnet/minecraft/world/phys/Vec3;F)V", at = @At(value = "INVOKE", target =
            "Ltop/ribs/scguns/init/ModDamageTypes$Sources;projectile(Lnet/minecraft/core/RegistryAccess;Ltop/ribs/scguns/entity/projectile/ProjectileEntity;Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/damagesource/DamageSource;"))
    private DamageSource sablelife$splash(RegistryAccess registries, @Coerce Object projectile, LivingEntity shooter,
                                        Operation<DamageSource> original, Vec3 center, float damage) {
        DamageSource source = original.call(registries, projectile, shooter);
        if (((Entity) projectile).level() instanceof ServerLevel server && Float.isFinite(damage) && damage > .5f) {
            BodyExplosionDamage.externalDetonationPhase(server, center, source, 2.5, distance -> {
                float amount = damage * (1 - (float) (distance / 2.5) * .3f);
                return amount > .5f ? amount : 0;
            });
        }
        return source;
    }
}
