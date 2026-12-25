package dev.sablelife.combat;

import dev.sablelife.module.ArmorRules.HitType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

/** Shared classification at settlement, after body/receiver deduplication. */
public enum ImpactKind {
    MELEE("immuneMelee","dodgeMelee"), PROJECTILE("immuneProjectile","dodgeProjectile"),
    EXPLOSION("immuneExplosion","dodgeExplosion"), OTHER("immuneOther",null);

    public final String timer, dodge;
    ImpactKind(String timer,String dodge){this.timer=timer;this.dodge=dodge;}

    public static ImpactKind classify(DamageSource source, Entity attacker, HitType hint, long tick){
        if(source!=null){
            if(EntityHitboxes.explosion(source,tick))return EXPLOSION;
            var type=EntityHitboxes.hitType(source,tick);
            if(type!=HitType.OTHER)hint=type;
        }
        if(hint==HitType.MELEE)return MELEE;
        if(hint==HitType.PROJECTILE || attacker instanceof Projectile)return PROJECTILE;
        return OTHER;
    }
}
