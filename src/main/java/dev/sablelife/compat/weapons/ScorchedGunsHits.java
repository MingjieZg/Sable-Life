package dev.sablelife.compat.weapons;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.combat.BodyDamageBridge;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.combat.ExternalProjectileDamageSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Map;
import java.util.Set;

public final class ScorchedGunsHits {
    private static final String PROJECTILE_PACKAGE = "top.ribs.scguns.entity.projectile.";
    private static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("scguns", "bullet"));
    private static final Set<String> BLAST_ONLY_BLOCK = Set.of(
            PROJECTILE_PACKAGE + "ShatterRoundProjectileEntity",
            PROJECTILE_PACKAGE + "PlasmaProjectileEntity",
            PROJECTILE_PACKAGE + "MicroJetEntity");
    private static final Map<String, String> STOCK_ROUNDS = Map.ofEntries(
            Map.entry("basic_bullet_projectile", PROJECTILE_PACKAGE + "BasicBulletProjectileEntity"),
            Map.entry("hardened_bullet_projectile", PROJECTILE_PACKAGE + "HardenedBulletProjectileEntity"),
            Map.entry("buckshot_projectile", PROJECTILE_PACKAGE + "BuckshotProjectileEntity"),
            Map.entry("hog_round_projectile", PROJECTILE_PACKAGE + "HogRoundProjectileEntity"),
            Map.entry("flechette_projectile", PROJECTILE_PACKAGE + "FlechetteProjectileEntity"),
            Map.entry("needle_projectile", PROJECTILE_PACKAGE + "NeedleProjectileEntity"),
            Map.entry("frog_dart_projectile", PROJECTILE_PACKAGE + "FrogDartProjectileEntity"),
            Map.entry("shulkshot_projectile", PROJECTILE_PACKAGE + "ShulkshotProjectileEntity"),
            Map.entry("syringe_projectile", PROJECTILE_PACKAGE + "SyringeProjectileEntity"),
            Map.entry("blaze_rod_projectile", PROJECTILE_PACKAGE + "BlazeRodProjectileEntity"),
            Map.entry("advanced_round_projectile", PROJECTILE_PACKAGE + "AdvancedRoundProjectileEntity"),
            Map.entry("gibbs_round_projectile", PROJECTILE_PACKAGE + "GibbsRoundProjectileEntity"),
            Map.entry("beowulf_projectile", PROJECTILE_PACKAGE + "BeowulfProjectileEntity"),
            Map.entry("ramrod_projectile", PROJECTILE_PACKAGE + "RamrodProjectileEntity"),
            Map.entry("fire_round_projectile", PROJECTILE_PACKAGE + "FireRoundEntity"),
            Map.entry("sculk_cell", PROJECTILE_PACKAGE + "SculkCellEntity"),
            Map.entry("bearpack_shell_projectile", PROJECTILE_PACKAGE + "BearPackShellProjectileEntity"),
            Map.entry("osborne_slug_projectile", PROJECTILE_PACKAGE + "OsborneSlugProjectileEntity"),
            Map.entry("krahg_round_projectile", PROJECTILE_PACKAGE + "KrahgRoundProjectileEntity"),
            Map.entry("shotball_projectile", PROJECTILE_PACKAGE + "ShotballProjectileEntity"),
            Map.entry("shatter_round_projectile", PROJECTILE_PACKAGE + "ShatterRoundProjectileEntity"),
            Map.entry("plasma_projectile", PROJECTILE_PACKAGE + "PlasmaProjectileEntity"),
            Map.entry("microjet", PROJECTILE_PACKAGE + "MicroJetEntity"));

    public interface ProjectileAccess {
        float getDamage();
        LivingEntity getShooter();
    }

    /** The optional class was checked for a native path that accepts direct impact damage. */
    public interface DirectRound {}

    /** A verified weapon resolves physical block damage differently from its default shot value. */
    public interface NativeBlockDamage extends DirectRound {
        float sablelife$nativeBlockDamage();
    }

    /** This optional tick implementation clears the native victim hurt window before contact damage. */
    public interface NativeHurtReset {}

    private ScorchedGunsHits() {}

    public static boolean stockRound(Entity projectile) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType());
        if (!"scguns".equals(id.getNamespace())) return false;
        String name = projectile.getClass().getName();
        if ("projectile".equals(id.getPath())) {
            return name.equals(PROJECTILE_PACKAGE + "ProjectileEntity")
                    || projectile instanceof NativeBlockDamage && name.equals(PROJECTILE_PACKAGE + "LightningProjectileEntity");
        }
        return projectile instanceof DirectRound && name.equals(STOCK_ROUNDS.get(id.getPath()));
    }

    public static void body(Entity projectile, BlockHitResult hit) {
        if (BLAST_ONLY_BLOCK.contains(projectile.getClass().getName())) return;
        var level = hitLevel(projectile, hit);
        if (level != null && projectile instanceof ProjectileAccess access) {
            float damage = projectile instanceof NativeBlockDamage special ? special.sablelife$nativeBlockDamage() : access.getDamage();
            body(level, projectile, hit, damage);
        }
    }

    public static void body(Entity projectile, BlockHitResult hit, float damage) {
        var level = hitLevel(projectile, hit);
        if (level != null) body(level, projectile, hit, damage);
    }

    private static ServerLevel hitLevel(Entity projectile, BlockHitResult hit) {
        if (!(projectile.level() instanceof ServerLevel level) || hit.getType() != HitResult.Type.BLOCK
                || !stockRound(projectile)
                || hit.getClass().getName().equals("top.ribs.scguns.compat.ShieldGeneratorCompat$ShieldHitResult")
                || Sable.HELPER.getContaining(level, hit.getBlockPos()) == null) return null;
        return level;
    }

    private static void body(ServerLevel level, Entity projectile, BlockHitResult hit, float damage) {
        if (!Float.isFinite(damage) || damage <= 0) return;
        var source = bulletSource(level, projectile);
        if (source != null) {
            BodyDamageBridge.externalProjectile(ExternalProjectileDamageSource.independentImpact(source, projectile), hit, damage);
        }
    }

    public static DamageSource bulletSource(ServerLevel level, Entity projectile) {
        if (!(projectile instanceof ProjectileAccess access)) return null;
        var damageType = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(BULLET);
        return damageType.isEmpty() ? null : new DamageSource(damageType.get(), projectile, access.getShooter());
    }

    public static DamageSource receiver(Entity projectile, Entity target, DamageSource source, boolean independent) {
        if (!(target instanceof EntityHitbox) || source.getDirectEntity() != projectile || !source.is(BULLET)
                || !stockRound(projectile)) return source;
        return independent ? ExternalProjectileDamageSource.independentImpact(source, projectile)
                : new ExternalProjectileDamageSource(source, projectile);
    }
}
