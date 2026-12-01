package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.weapons.ScorchedGunsBeamMelee;
import dev.sablelife.compat.weapons.ScorchedGunsBeamMeleeContracts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.common.network.ServerPlayHandler", remap = false)
public abstract class ScorchedGunsSadeastBeamMixin {
    @Inject(method = ScorchedGunsBeamMeleeContracts.SADEAST_BEAM_DAMAGE, at = @At("HEAD"))
    private static void sablelife$hitBody(ServerPlayer shooter, HitResult hit, @Coerce Object gun, double multiplier,
                                          CallbackInfo callback) {
        ScorchedGunsBeamMelee.beamBody(shooter, hit, gun, multiplier, false);
    }

    @WrapOperation(method = ScorchedGunsBeamMeleeContracts.SADEAST_BEAM_DAMAGE,
            at = @At(value = "INVOKE", target = ScorchedGunsBeamMeleeContracts.HURT, remap = true))
    private static boolean sablelife$nativeBeamCadence(Entity target, DamageSource source, float amount,
                                                      Operation<Boolean> original) {
        return original.call(target, target instanceof EntityHitbox ? BodyDamageBridge.continuousRangedSource(source) : source,
                amount);
    }
}
