package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = {
        "top.ribs.scguns.entity.projectile.AdvancedRoundProjectileEntity",
        "top.ribs.scguns.entity.projectile.GibbsRoundProjectileEntity",
        "top.ribs.scguns.entity.projectile.BeowulfProjectileEntity",
        "top.ribs.scguns.entity.projectile.RamrodProjectileEntity",
        "top.ribs.scguns.entity.projectile.FireRoundEntity",
        "top.ribs.scguns.entity.projectile.SculkCellEntity",
        "top.ribs.scguns.entity.projectile.BearPackShellProjectileEntity",
        "top.ribs.scguns.entity.projectile.OsborneSlugProjectileEntity",
        "top.ribs.scguns.entity.projectile.KrahgRoundProjectileEntity",
        "top.ribs.scguns.entity.projectile.BlazeRodProjectileEntity",
        "top.ribs.scguns.entity.projectile.PlasmaProjectileEntity",
        "top.ribs.scguns.entity.projectile.MicroJetEntity"
}, remap = false)
public abstract class ScorchedGunsCustomRoundMixin implements ScorchedGunsHits.DirectRound {
    @WrapOperation(method = "onHitEntity(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true),
            require = 1, allow = 2)
    private boolean sablelife$hitReceiver(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        var projectile = (Entity) (Object) this;
        boolean independent = !projectile.getClass().getName().equals("top.ribs.scguns.entity.projectile.KrahgRoundProjectileEntity")
                || projectile instanceof ScorchedGunsHits.NativeHurtReset;
        var resolved = ScorchedGunsHits.receiver(projectile, target, source, independent);
        return original.call(target, resolved, damage);
    }
}
