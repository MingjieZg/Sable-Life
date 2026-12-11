package dev.sablelife.mixin;

import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/** ELMO's RocketExplosion uses its own source in the native hurt loop. */
@Pseudo
@Mixin(targets = "top.ribs.scguns.effect.RocketExplosion", remap = false)
public abstract class ScorchedGunsRocketSourceMixin {
    @Shadow @Final private DamageSource explosionDamageSource;

    public DamageSource sablelife$blastSource(DamageSource fallback) {
        return explosionDamageSource;
    }
}
