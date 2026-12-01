package dev.sablelife.combat;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

/** A native damage source with the external projectile restored as the direct entity. */
public final class ExternalProjectileDamageSource extends DamageSource {
    public interface ImpactBonus {
        float sablelife$impactBonus();
    }

    /** The projectile can deliver new damage on later ticks according to its native attack timing. */
    public interface RepeatedImpact {}

    private final boolean independentImpact;

    public ExternalProjectileDamageSource(DamageSource original, Entity projectile) {
        this(original, projectile, false);
    }

    private ExternalProjectileDamageSource(DamageSource original, Entity projectile, boolean independentImpact) {
        super(original.typeHolder(), projectile, original.getEntity());
        this.independentImpact = independentImpact;
    }

    /** The native weapon clears the victim's hurt window between separate projectiles. */
    public static ExternalProjectileDamageSource independentImpact(DamageSource original, Entity projectile) {
        return new ExternalProjectileDamageSource(original, projectile, true);
    }

    boolean independentImpact() {
        return independentImpact;
    }

    static boolean identifiesProjectile(DamageSource source) {
        return source instanceof ExternalProjectileDamageSource || source.getDirectEntity() instanceof Projectile;
    }

    static boolean singleImpact(DamageSource source) {
        return identifiesProjectile(source) && !(source.getDirectEntity() instanceof RepeatedImpact);
    }

    public static float withImpactBonus(Entity projectile, float damage) {
        return projectile instanceof ImpactBonus bonus ? damage + bonus.sablelife$impactBonus() : damage;
    }
}
