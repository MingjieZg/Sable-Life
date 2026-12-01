package dev.sablelife.compat.weapons;

import com.mojang.logging.LogUtils;
import dev.sablelife.combat.BodyCombat;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Resolves SG2's target-independent damage for its already selected block hit. */
public final class ScorchedGunsBeamMelee {
    private static final String ROOT = "top.ribs.scguns.";

    private record BeamStats(Method projectile, Method base, Method modified, Method accelerator, Method heavyShot,
                             Method hotBarrel, Method criticalChance, Method criticalMultiplier,
                             ModConfigSpec.DoubleValue globalMultiplier, Method damageSource) {
        static BeamStats bind(Class<?> gun, boolean elmo) throws ReflectiveOperationException {
            ClassLoader loader = gun.getClassLoader();
            Class<?> modifiers = load(loader, "util.GunModifierHelper");
            Class<?> enchants = load(loader, "util.GunEnchantmentHelper");
            Class<?> sources = load(loader, "init.ModDamageTypes$Sources");
            Method projectile = gun.getMethod("getProjectile");
            Class<?> projectileType = projectile.getReturnType();
            Method nativeSource = elmo
                    ? sources.getMethod("projectile", RegistryAccess.class, Entity.class, Entity.class, Vec3.class)
                    : sources.getMethod("projectile", RegistryAccess.class,
                            load(loader, "entity.projectile.ProjectileEntity"), LivingEntity.class);
            Object common = load(loader, "Config").getField("COMMON").get(null);
            Object gameplay = common.getClass().getField("gameplay").get(common);
            return new BeamStats(projectile, projectileType.getMethod("getDamage"),
                    modifiers.getMethod("getModifiedDamage", ItemStack.class, gun, float.class),
                    enchants.getMethod("getAcceleratorDamage", ItemStack.class, float.class),
                    enchants.getMethod("getHeavyShotDamage", ItemStack.class, float.class),
                    enchants.getMethod("getHotBarrelDamage", Player.class, ItemStack.class, float.class),
                    elmo ? projectileType.getMethod("getCriticalChance") : null,
                    elmo ? projectileType.getMethod("getCritDamageMultiplier") : null,
                    (ModConfigSpec.DoubleValue) gameplay.getClass().getField("globalDamageMultiplier").get(gameplay),
                    nativeSource);
        }

        float amount(ServerPlayer shooter, Object gun, double multiplier) throws ReflectiveOperationException {
            ItemStack weapon = shooter.getMainHandItem();
            Object shot = projectile.invoke(gun);
            float amount = number(base, shot);
            amount = number(modified, null, weapon, gun, amount);
            amount = number(accelerator, null, weapon, amount);
            amount = number(heavyShot, null, weapon, amount);
            amount = number(hotBarrel, null, shooter, weapon, amount);
            if (criticalChance != null && ThreadLocalRandom.current().nextFloat() < number(criticalChance, shot)) {
                amount *= number(criticalMultiplier, shot);
            }
            amount = criticalChance != null ? amount * (float) multiplier : (float) (amount * multiplier);
            return amount * globalMultiplier.get().floatValue();
        }

        DamageSource source(ServerPlayer shooter) throws ReflectiveOperationException {
            var registry = shooter.serverLevel().registryAccess();
            return (DamageSource) (criticalChance != null
                    ? damageSource.invoke(null, registry, null, shooter, shooter.position())
                    : damageSource.invoke(null, registry, null, shooter));
        }
    }

    private record MeleeStats(Method gun, Method general, Method meleeDamage, Method bonus) {
        static MeleeStats bind(Class<?> item) throws ReflectiveOperationException {
            Method gun = item.getMethod("getModifiedGun", ItemStack.class);
            Method general = gun.getReturnType().getMethod("getGeneral");
            Class<?> modifiers = load(item.getClassLoader(), "util.GunModifierHelper");
            return new MeleeStats(gun, general, general.getReturnType().getMethod("getMeleeDamage"),
                    modifiers.getMethod("getAdditionalDamage", ItemStack.class, boolean.class));
        }

        float amount(ServerPlayer shooter, ItemStack weapon) throws ReflectiveOperationException {
            Object modifiedGun = gun.invoke(weapon.getItem(), weapon);
            Object settings = general.invoke(modifiedGun);
            float attributeDamage = (float) shooter.getAttributeValue(Attributes.ATTACK_DAMAGE);
            return attributeDamage + number(bonus, null, weapon, true) + number(meleeDamage, settings);
        }
    }

    private static final ClassValue<Optional<BeamStats>> ELMO_BEAM = beamStats(true);
    private static final ClassValue<Optional<BeamStats>> SADEAST_BEAM = beamStats(false);

    private static ClassValue<Optional<BeamStats>> beamStats(boolean elmo) {
        return new ClassValue<>() {
            @Override protected Optional<BeamStats> computeValue(Class<?> type) {
                try {
                    return Optional.of(BeamStats.bind(type, elmo));
                } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                    LogUtils.getLogger().warn("Sable Life skipped SG2 beam body damage: {}", failure.toString());
                    return Optional.empty();
                }
            }
        };
    }

    private static final ClassValue<Optional<MeleeStats>> MELEE = new ClassValue<>() {
        @Override protected Optional<MeleeStats> computeValue(Class<?> type) {
            try {
                return Optional.of(MeleeStats.bind(type));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                LogUtils.getLogger().warn("Sable Life skipped SG2 melee body damage: {}", failure.toString());
                return Optional.empty();
            }
        }
    };

    public static void beamBody(ServerPlayer shooter, HitResult hit, Object gun, double multiplier, boolean elmo) {
        if (!(hit instanceof BlockHitResult block) || eligibleCore(shooter, block) == null
                || !Double.isFinite(multiplier) || multiplier <= 0) return;
        BeamStats stats = (elmo ? ELMO_BEAM : SADEAST_BEAM).get(gun.getClass()).orElse(null);
        if (stats == null) return;
        DamageSource source;
        float amount;
        try {
            source = stats.source(shooter);
            amount = stats.amount(shooter, gun, multiplier);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // An optional adapter error must not stop the mod's native effects.
            return;
        }
        BodyDamageBridge.continuousRangedBody(source, block, amount);
    }

    public static void meleeBody(ServerPlayer shooter, ItemStack weapon, HitResult hit) {
        if (!(hit instanceof BlockHitResult block)) return;
        HeartBlockEntity core = eligibleCore(shooter, block);
        if (core == null) return;
        MeleeStats stats = MELEE.get(weapon.getItem().getClass()).orElse(null);
        if (stats == null) return;
        float amount;
        try {
            amount = stats.amount(shooter, weapon);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // The native swing retains its cooldown and effects.
            return;
        }
        BodyDamageBridge.melee(shooter, core, block.getBlockPos(), block.getLocation(), amount);
    }

    private static HeartBlockEntity eligibleCore(ServerPlayer shooter, BlockHitResult hit) {
        if (hit.getType() != HitResult.Type.BLOCK || !shooter.isAlive() || shooter.isSpectator()) return null;
        var core = BodyCombat.findDamageHeart(shooter.serverLevel(), hit.getBlockPos());
        return core != null && !core.isRemoved() && !core.isControlCore() && core.health().state() == HeartState.ALIVE
                && !EntityHitboxes.blocksStructure(core) ? core : null;
    }

    private static Class<?> load(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(ROOT + name, false, loader);
    }

    private static float number(Method method, Object receiver, Object... args) throws ReflectiveOperationException {
        return ((Number) method.invoke(receiver, args)).floatValue();
    }

    private ScorchedGunsBeamMelee() {}
}
