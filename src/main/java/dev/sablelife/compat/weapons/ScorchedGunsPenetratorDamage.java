package dev.sablelife.compat.weapons;

import dev.sablelife.attack.AttackVolume;
import dev.sablelife.combat.BodySphereQuery;
import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.module.ArmorRules;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One native Penetrator detonation can query many overlapping areas. */
public final class ScorchedGunsPenetratorDamage {
    private static final float CORE_DAMAGE = 9;
    private final Set<UUID> hitStructures = new HashSet<>();
    private DamageSource source;

    public DamageSource source(DamageSource nativeSource) {
        if (source == null) source = nativeSource;
        return source;
    }

    public void apply(ServerLevel level, AABB nativeArea, DamageSource nativeSource) {
        var damageSource = source(nativeSource);
        var volume = new AttackVolume(nativeArea.getCenter(), new Vec3(nativeArea.getXsize() / 2, 0, 0),
                new Vec3(0, nativeArea.getYsize() / 2, 0), new Vec3(0, 0, nativeArea.getZsize() / 2));
        for (var hit : BodySphereQuery.queryUnoccludedVolume(level, volume)) {
            var core = hit.core();
            if (EntityHitboxes.blocksStructure(core) || !EntityHitboxes.allowed(core, damageSource)
                    || !hitStructures.add(core.creatureId())) continue;
            if (EntityHitboxes.hybrid(core)) {
                core.modules().damageBoxes.bodyExplosion(core, damageSource, hit.block(), CORE_DAMAGE);
            } else {
                core.damageAt(hit.block(), CORE_DAMAGE, damageSource.getEntity(), ArmorRules.HitType.OTHER, damageSource, null);
            }
        }
    }
}
