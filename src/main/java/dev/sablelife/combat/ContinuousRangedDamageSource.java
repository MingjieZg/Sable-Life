package dev.sablelife.combat;

import net.minecraft.world.damagesource.DamageSource;

/** One accepted step of a native ranged weapon with its own repeat interval. */
final class ContinuousRangedDamageSource extends DamageSource {
    ContinuousRangedDamageSource(DamageSource source) {
        super(source.typeHolder(), source.getDirectEntity(), source.getEntity(), source.getSourcePosition());
    }
}
