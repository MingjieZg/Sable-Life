package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.weapons.ScorchedGunsHits;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Pseudo
@Mixin(targets = "top.ribs.scguns.effect.CustomExplosion", remap = false)
public abstract class ScorchedGunsCustomExplosionMixin implements BodyDamageBridge.BlastProfile {
    @Unique private static final ResourceKey<DamageType> sablelife$bullet = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("scguns", "bullet"));
    @Shadow @Final Entity source;
    @Shadow @Final float radius;
    @Unique private DamageSource sablelife$phaseSource;

    // The NONE branch constructs a new bullet source for each recipient. Share one equivalent
    // source for Sable Life's body and proxies while leaving ordinary native hurt calls intact.
    @WrapOperation(method = "explode()V", at = @At(value = "INVOKE", target =
            "Lnet/neoforged/neoforge/event/EventHooks;onExplosionDetonate(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/Explosion;Ljava/util/List;D)V"))
    private void sablelife$beginPhase(Level level, Explosion explosion, List<Entity> entities, double range,
                                      Operation<Void> original) {
        if (level instanceof ServerLevel server && source instanceof ScorchedGunsHits.ProjectileAccess projectile) {
            var type = server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(sablelife$bullet);
            if (type.isPresent()) sablelife$phaseSource = new DamageSource(type.get(), source, projectile.getShooter());
        }
        original.call(level, explosion, entities, range);
    }

    @WrapOperation(method = "explode()V", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$sharePhase(Entity target, DamageSource nativeSource, float damage, Operation<Boolean> original) {
        boolean samePhase = target instanceof EntityHitbox && sablelife$phaseSource != null
                && nativeSource.is(sablelife$bullet) && nativeSource.getDirectEntity() == source
                && nativeSource.getEntity() == sablelife$phaseSource.getEntity();
        return original.call(target, samePhase ? sablelife$phaseSource : nativeSource, damage);
    }

    @Inject(method = "explode()V", at = @At("RETURN"))
    private void sablelife$endPhase(CallbackInfo callback) {
        sablelife$phaseSource = null;
    }

    @Override
    public double sablelife$blastRange() {
        return radius * 2.0;
    }

    @Override
    public float sablelife$blastDamage(double distance) {
        double range = sablelife$blastRange();
        if (range <= 0 || distance > range) return 0;
        double impact = 1 - distance / range;
        double curve = (impact * impact + impact) / 2 * range;
        return sablelife$phaseSource == null ? (float) (7 * curve + 1) : Math.min(7, (float) (4 * curve + 1) * 2);
    }

    @Override
    public DamageSource sablelife$blastSource(DamageSource fallback) {
        return sablelife$phaseSource == null ? fallback : sablelife$phaseSource;
    }
}
