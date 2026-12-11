package dev.sablelife.mixin;

import dev.sablelife.combat.BodyDamageBridge;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "top.ribs.scguns.effect.RocketExplosion", remap = false)
public abstract class ScorchedGunsRocketExplosionMixin implements BodyDamageBridge.BlastProfile {
    @Shadow @Final private float explosionRadius;
    @Shadow @Final private float customDamage;

    @Override
    public double sablelife$blastRange() {
        return explosionRadius * 2.0;
    }

    @Override
    public float sablelife$blastDamage(double distance) {
        if (explosionRadius <= 0 || distance >= sablelife$blastRange()) return 0;
        if (distance <= explosionRadius) return customDamage;
        return customDamage * (1 - (float) ((distance - explosionRadius) / explosionRadius));
    }
}
