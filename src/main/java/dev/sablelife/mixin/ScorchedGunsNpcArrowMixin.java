package dev.sablelife.mixin;

import dev.sablelife.combat.BodyDamageBridge;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "top.ribs.scguns.entity.projectile.EnemyProjectileEntity",
        "top.ribs.scguns.entity.projectile.BrassBoltEntity"
}, remap = false)
public abstract class ScorchedGunsNpcArrowMixin implements BodyDamageBridge.ProjectileProfile {
    @Override
    public float sablelife$projectileDamage() {
        String type = getClass().getName();
        if (!type.equals("top.ribs.scguns.entity.projectile.EnemyProjectileEntity")
                && !type.equals("top.ribs.scguns.entity.projectile.BrassBoltEntity")) return Float.NaN;
        double damage = ((AbstractArrow) (Object) this).getBaseDamage();
        return Double.isFinite(damage) ? Mth.ceil(damage) : 0;
    }
}
