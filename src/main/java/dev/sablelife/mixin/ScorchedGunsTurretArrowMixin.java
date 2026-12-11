package dev.sablelife.mixin;

import dev.sablelife.combat.BodyDamageBridge;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.turret.TurretProjectileEntity", remap = false)
public abstract class ScorchedGunsTurretArrowMixin implements BodyDamageBridge.ProjectileProfile {
    @Override
    public float sablelife$projectileDamage() {
        if (!getClass().getName().equals("top.ribs.scguns.entity.projectile.turret.TurretProjectileEntity"))
            return Float.NaN;
        float damage = (float) ((AbstractArrow) (Object) this).getBaseDamage();
        return Float.isFinite(damage) ? damage : 0;
    }
}
