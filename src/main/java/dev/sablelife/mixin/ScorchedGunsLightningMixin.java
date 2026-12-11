package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import java.util.Set;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.LightningProjectileEntity", remap = false)
public abstract class ScorchedGunsLightningMixin implements ScorchedGunsHits.NativeBlockDamage {
    @Shadow private float currentDamage;
    @Shadow @Final private Set<Integer> hitEntities;

    @Override
    public float sablelife$nativeBlockDamage() {
        return currentDamage;
    }

    @WrapOperation(method = "onHitEntity(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$arcImpact(LivingEntity target, DamageSource source, float damage, Operation<Boolean> original) {
        // The first strike goes through the base projectile's hurt reset. Scheduled bounces use vanilla resistance.
        source = ScorchedGunsHits.receiver((Entity) (Object) this, target, source, hitEntities.size() <= 2);
        return original.call(target, source, damage);
    }
}
