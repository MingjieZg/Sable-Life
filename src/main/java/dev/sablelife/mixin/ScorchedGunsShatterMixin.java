package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.ShatterRoundProjectileEntity", remap = false)
public abstract class ScorchedGunsShatterMixin implements ScorchedGunsHits.DirectRound {
    @WrapOperation(method = "traceShrapnelRay(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;", remap = true))
    private BlockHitResult sablelife$shrapnelBlock(Level level, ClipContext context, Operation<BlockHitResult> original,
                                                   @Local(argsOnly = true) float damage) {
        // Native shrapnel reaches this clip only when that ray found no earlier entity target.
        var hit = original.call(level, context);
        if (level instanceof ServerLevel server && hit.getType() == HitResult.Type.BLOCK) {
            var source = ScorchedGunsHits.bulletSource(server, (Entity) (Object) this);
            if (source != null) BodyDamageBridge.continuousRangedBody(source, hit, damage);
        }
        return hit;
    }

    @WrapOperation(method = "damageEntityWithShrapnel(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$shrapnelReceiver(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        // Native shrapnel reduces hurt resistance after each ray. Separate rays retain separate damage sources.
        if (target instanceof EntityHitbox && source.getDirectEntity() == (Object) this) {
            source = BodyDamageBridge.continuousRangedSource(source);
        }
        return original.call(target, source, damage);
    }
}
