package dev.sablelife.mixin;

import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.ExternalProjectileDamageSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.throwable.ThrowableShotballEntity", remap = false)
public abstract class ScorchedGunsThrowableShotballMixin implements ExternalProjectileDamageSource.RepeatedImpact {
    @Unique private static final ResourceLocation SABLELIFE_SHOTBALL =
            ResourceLocation.fromNamespaceAndPath("scguns", "throwable_shotball");

    @Shadow public abstract float getCurrentDamage();

    @Inject(method = "onHit(Lnet/minecraft/world/phys/HitResult;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", remap = true),
            require = 1, allow = 1)
    private void sablelife$bouncingHit(HitResult hit, CallbackInfo callback) {
        var ball = (Projectile) (Object) this;
        double speed = ball.getDeltaMovement().length();
        if (speed > .1) sablelife$hitBody(ball, hit, getCurrentDamage() * Math.min(1F, (float) (speed / 1.5)));
    }

    @Inject(method = "onHit(Lnet/minecraft/world/phys/HitResult;)V", at = @At(value = "INVOKE",
            target = "Ltop/ribs/scguns/entity/throwable/ThrowableShotballEntity;spawnDeathParticles(Lnet/minecraft/world/phys/Vec3;)V", ordinal = 1),
            require = 1, allow = 1)
    private void sablelife$finalHit(HitResult hit, CallbackInfo callback) {
        sablelife$hitBody((Projectile) (Object) this, hit, getCurrentDamage());
    }

    @Unique
    private static void sablelife$hitBody(Projectile ball, HitResult hit, float damage) {
        if (!(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK
                || !(ball.level() instanceof ServerLevel level)
                || !SABLELIFE_SHOTBALL.equals(BuiltInRegistries.ENTITY_TYPE.getKey(ball.getType()))
                || !ball.getClass().getName().equals("top.ribs.scguns.entity.throwable.ThrowableShotballEntity")) return;
        var source = level.damageSources().thrown(ball, ball.getOwner());
        BodyDamageBridge.externalProjectile(new ExternalProjectileDamageSource(source, ball), block, damage);
    }
}
