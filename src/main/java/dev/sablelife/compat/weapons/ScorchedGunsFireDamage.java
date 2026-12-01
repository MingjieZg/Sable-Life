package dev.sablelife.compat.weapons;

import dev.sablelife.combat.BodyExplosionDamage;
import dev.sablelife.combat.EntityHitbox;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Isolate each native instantaneous fire burst from Minecraft's shared fire damage source. */
public final class ScorchedGunsFireDamage {
    public static DamageSource begin(ServerLevel level, Vec3 center, float radius, float damage, DamageSource nativeSource) {
        if (!Float.isFinite(radius) || radius <= 0) return null;
        var source = new DamageSource(nativeSource.typeHolder(), nativeSource.getDirectEntity(), nativeSource.getEntity(),
                nativeSource.sourcePositionRaw());
        BodyExplosionDamage.externalDetonationPhase(level, center, source, radius, distance -> damage * (1 - distance / radius));
        return source;
    }

    public static DamageSource receiver(LivingEntity target, DamageSource nativeSource, DamageSource phase) {
        return target instanceof EntityHitbox && phase != null && phase.typeHolder().equals(nativeSource.typeHolder())
                ? phase : nativeSource;
    }

    private ScorchedGunsFireDamage() {}
}
