package dev.sablelife.mixin;

import dev.sablelife.combat.BodyDamageBridge;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "top.ribs.scguns.world.ProjectileExplosion", remap = false)
public abstract class ScorchedGunsProjectileExplosionMixin implements BodyDamageBridge.BlastProfile {
    @Shadow @Final private float size;
    @Shadow @Final private DamageSource damageSource;

    @Override
    public double sablelife$blastRange() {
        return size * 2.0;
    }

    @Override
    public float sablelife$blastDamage(double distance) {
        double range = sablelife$blastRange();
        if (range <= 0 || distance > range) return 0;
        double impact = 1 - distance / range;
        return (int) ((impact * impact + impact) / 2 * 7 * range + 1);
    }

    @Override
    public DamageSource sablelife$blastSource(DamageSource fallback) {
        return damageSource;
    }
}
