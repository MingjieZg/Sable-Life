package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.BodyExplosionDamage;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.HeGrenadeRoundEntity", remap = false)
public abstract class ScorchedGunsHeGrenadeMixin {
    @WrapOperation(method = "applyExplosionDamage(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;FFLnet/minecraft/world/entity/Entity;)V",
            at = @At(value = "INVOKE", target = "Ltop/ribs/scguns/init/ModDamageTypes$Sources;projectile(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/damagesource/DamageSource;"))
    private DamageSource sablelife$blast(RegistryAccess registries, Entity direct, Entity shooter,
                                       Operation<DamageSource> original, Level level, Vec3 center, float radius, float damage) {
        DamageSource source = original.call(registries, direct, shooter);
        if (level instanceof ServerLevel server && Float.isFinite(damage) && damage > 0) {
            BodyExplosionDamage.externalDetonationPhase(server, center, source, radius * 2.0,
                    distance -> distance <= radius ? damage : damage * (1 - (float) ((distance - radius) / radius)));
        }
        return source;
    }
}
