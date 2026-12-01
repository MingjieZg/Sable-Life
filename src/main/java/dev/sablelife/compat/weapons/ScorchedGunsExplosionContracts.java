package dev.sablelife.compat.weapons;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.function.Function;

import static dev.sablelife.compat.weapons.WeaponMixinContract.exitsBeforeHit;
import static dev.sablelife.compat.weapons.WeaponMixinContract.hasCall;
import static dev.sablelife.compat.weapons.WeaponMixinContract.method;
import static dev.sablelife.compat.weapons.WeaponMixinContract.nextInstruction;
import static dev.sablelife.compat.weapons.WeaponMixinContract.previousInstruction;
import static dev.sablelife.compat.weapons.WeaponMixinContract.read;
import static dev.sablelife.compat.weapons.WeaponMixinContract.uniqueCall;

final class ScorchedGunsExplosionContracts {
    private static final String SG = "top/ribs/scguns/";
    private static final String PROJECTILE = SG + "entity/projectile/ProjectileEntity";
    private static final String ROUNDS = SG + "entity/projectile/";
    private static final String PROJECTILE_EXPLOSION = SG + "world/ProjectileExplosion";
    private static final String ROCKET = SG + "effect/RocketExplosion";
    private static final String CUSTOM = SG + "effect/CustomExplosion";
    private static final String EXPLOSION = "net/minecraft/world/level/Explosion";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity";
    private static final String VEC3 = "Lnet/minecraft/world/phys/Vec3;";
    private static final String SMALL_SPLASH = "(" + VEC3 + "F)V";
    private static final String REGISTRIES = "Lnet/minecraft/core/RegistryAccess;";
    private static final String SG_DAMAGE_SOURCES = SG + "init/ModDamageTypes$Sources";
    private static final String DAMAGE_SOURCE = "Lnet/minecraft/world/damagesource/DamageSource;";
    private static final String HURT = "(" + DAMAGE_SOURCE + "F)Z";
    private static final String EVENT_HOOKS = "net/neoforged/neoforge/event/EventHooks";
    private static final String DETONATE = "(L" + LEVEL + ";L" + EXPLOSION + ";Ljava/util/List;D)V";
    private static final String EXPLOSION_START = "(L" + LEVEL + ";L" + EXPLOSION + ";)Z";
    private static final String FIND_LIVING = "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;";

    static boolean matches(String hook, ClassNode node, Function<String, byte[]> classes) {
        return switch (hook) {
            case "ScorchedGunsProjectileExplosionMixin" -> projectileExplosion(node);
            case "ScorchedGunsRocketExplosionMixin" -> rocket(node, classes);
            case "ScorchedGunsRocketSourceMixin" -> rocket(node, classes)
                    && finalField(node, "explosionDamageSource", DAMAGE_SOURCE);
            case "ScorchedGunsCustomExplosionMixin" -> custom(node, classes);
            case "ScorchedGunsPlasmaSplashMixin" -> plasmaSplash(node);
            case "ScorchedGunsElmoBlazeSplashMixin" -> blazeSplash(node);
            case "ScorchedGunsHeGrenadeMixin" -> grenade(node, "HeGrenadeRoundEntity", "createHeGrenadeExplosion", "FF");
            case "ScorchedGunsBouncyGrenadeMixin" -> grenade(node, "BouncyGrenadeRoundEntity", "createBouncyGrenadeExplosion", "F");
            case "ScorchedGunsElmoFireBlastMixin" -> elmoFireBlast(node);
            case "ScorchedGunsElmoFireGrenadeMixin" -> elmoFireGrenade(node);
            case "ScorchedGunsSadeastHellfireMixin" -> sadeastHellfire(node);
            default -> false;
        };
    }

    private static boolean projectileExplosion(ClassNode node) {
        if (node == null || !PROJECTILE_EXPLOSION.equals(node.name) || !EXPLOSION.equals(node.superName)
                || !finalField(node, "size", "F") || !finalField(node, "damageSource", DAMAGE_SOURCE)) return false;
        var explode = instanceMethod(node, "explode", "()V");
        var hurt = afterDetonate(explode);
        if (hurt == null || !loadsField(explode, node.name, "size", "F")) return false;
        var castToFloat = previousInstruction(hurt);
        return hasOpcode(castToFloat, Opcodes.I2F) && hasOpcode(previousInstruction(castToFloat), Opcodes.D2I)
                && loadsField(explode, node.name, "damageSource", DAMAGE_SOURCE);
    }

    private static boolean rocket(ClassNode node, Function<String, byte[]> classes) {
        if (!ROCKET.equals(node.name) || !PROJECTILE_EXPLOSION.equals(node.superName)
                || !finalField(node, "explosionRadius", "F") || !finalField(node, "customDamage", "F")) return false;
        var base = read(PROJECTILE_EXPLOSION, classes);
        var explode = instanceMethod(node, "explode", "()V");
        var hurt = afterDetonate(explode);
        if (!projectileExplosion(base) || hurt == null || !loadsField(explode, node.name, "explosionRadius", "F")
                || !loadsField(explode, node.name, "customDamage", "F")
                || !hasCall(explode, node.name, "applyBlastProtection", "(L" + LIVING + ";F)F")) return false;

        var nativeSource = previousInstruction(previousInstruction(hurt));
        if (finalField(node, "explosionDamageSource", DAMAGE_SOURCE)) {
            return reads(nativeSource, node.name, "explosionDamageSource", DAMAGE_SOURCE);
        }
        var inherited = uniqueCall(explode, node.name, "getExplosionDamageSource", "()" + DAMAGE_SOURCE);
        var getter = instanceMethod(base, "getExplosionDamageSource", "()" + DAMAGE_SOURCE);
        return inherited != null && nativeSource == inherited
                && getter != null && simpleGetter(getter, base.name, "damageSource", DAMAGE_SOURCE);
    }

    private static boolean custom(ClassNode node, Function<String, byte[]> classes) {
        if (node == null || !CUSTOM.equals(node.name) || !EXPLOSION.equals(node.superName)
                || !finalField(node, "source", "L" + ENTITY + ";") || !finalField(node, "radius", "F")) return false;
        var explode = instanceMethod(node, "explode", "()V");
        var hurt = afterDetonate(explode);
        if (hurt == null || !hasCall(explode, EXPLOSION, "explode", "()V")
                || !hasCall(explode, PROJECTILE, "getOwner", "()L" + ENTITY + ";")) return false;
        var cap = uniqueCall(explode, "java/lang/Math", "min", "(FF)F");
        var factory = uniqueCall(explode, SG_DAMAGE_SOURCES, "projectile",
                "(" + REGISTRIES + "L" + PROJECTILE + ";L" + LIVING + ";)" + DAMAGE_SOURCE);
        if (cap == null || !(previousInstruction(cap) instanceof LdcInsnNode constant)
                || !Float.valueOf(7).equals(constant.cst) || factory == null
                || factory != previousInstruction(previousInstruction(hurt))) return false;

        var projectile = read(PROJECTILE, classes);
        if (!WeaponMixinContract.inspect("ScorchedGunsProjectileMixin", PROJECTILE, classes).compatible()) return false;
        return simpleGetter(instanceMethod(projectile, "getOwner", "()L" + ENTITY + ";"),
                    PROJECTILE, "shooter", "L" + LIVING + ";")
                && simpleGetter(instanceMethod(projectile, "getShooter", "()L" + LIVING + ";"),
                    PROJECTILE, "shooter", "L" + LIVING + ";");
    }

    private static boolean plasmaSplash(ClassNode node) {
        if (!(ROUNDS + "PlasmaProjectileEntity").equals(node.name) || !PROJECTILE.equals(node.superName)) return false;
        var splash = instanceMethod(node, "applySplashDamage", SMALL_SPLASH);
        var expired = instanceMethod(node, "onExpired", "()V");
        return expired != null && hasCall(expired, node.name, "applySplashDamage", SMALL_SPLASH) && smallSplash(node, splash, 2);
    }

    private static boolean blazeSplash(ClassNode node) {
        if (!(ROUNDS + "BlazeRodProjectileEntity").equals(node.name) || !PROJECTILE.equals(node.superName)) return false;
        var splash = instanceMethod(node, "triggerMiniExplosion", SMALL_SPLASH);
        var impact = instanceMethod(node, "onHitEntity", "(L" + ENTITY + ";" + VEC3 + VEC3 + VEC3 + "Z)V");
        return impact != null && hasCall(impact, node.name, "triggerMiniExplosion", SMALL_SPLASH) && smallSplash(node, splash, 2.5);
    }

    private static boolean smallSplash(ClassNode node, MethodNode splash, double radius) {
        return splash != null && nativeSplash(splash, LIVING, PROJECTILE, LIVING)
                && hasCall(splash, node.name, "applyProjectileProtection", "(L" + LIVING + ";F)F")
                && constant(splash, radius) && constant(splash, .3f) && constant(splash, .5f);
    }

    private static boolean grenade(ClassNode node, String round, String nativeMethod, String floats) {
        if (!(ROUNDS + round).equals(node.name) || !PROJECTILE.equals(node.superName)) return false;
        String descriptor = "(L" + LEVEL + ";" + VEC3 + "FFL" + ENTITY + ";)V";
        var damage = instanceMethod(node, "applyExplosionDamage", descriptor);
        var explode = instanceMethod(node, nativeMethod, "(L" + ENTITY + ";" + floats + ")V");
        return damage != null && explode != null && hasCall(explode, node.name, "applyExplosionDamage", descriptor)
                && nativeSplash(damage, ENTITY, ENTITY, ENTITY)
                && hasCall(damage, SG + "util/ExplosionHelper", "ignoresExplosion", "(L" + ENTITY + ";)Z")
                && hasCall(damage, node.name, "applyBlastProtection", "(L" + LIVING + ";F)F");
    }

    private static boolean nativeSplash(MethodNode method, String receiver, String direct, String attacker) {
        if (hasCall(method, EVENT_HOOKS, "onExplosionDetonate", DETONATE)) return false;
        var source = uniqueCall(method, SG_DAMAGE_SOURCES, "projectile",
                "(" + REGISTRIES + "L" + direct + ";L" + attacker + ";)" + DAMAGE_SOURCE);
        var hurt = uniqueCall(method, receiver, "hurt", HURT);
        if (source == null || hurt == null || method.instructions.indexOf(source) >= method.instructions.indexOf(hurt)) return false;
        return nextInstruction(source) instanceof VarInsnNode store && store.getOpcode() == Opcodes.ASTORE
                && previousInstruction(previousInstruction(hurt)) instanceof VarInsnNode load
                && load.getOpcode() == Opcodes.ALOAD && store.var == load.var;
    }

    private static boolean elmoFireBlast(ClassNode node) {
        String descriptor = "(L" + ENTITY + ";FZ)V";
        return PROJECTILE.equals(node.name)
                && fireBurst(declaredMethod(node, "createFireExplosion", descriptor, true), "inFire", 4, true)
                && fireBurst(declaredMethod(node, "createSoulFireExplosion", descriptor, true), "inFire", 4, true);
    }

    private static boolean elmoFireGrenade(ClassNode node) {
        return (ROUNDS + "FireGrenadeRoundEntity").equals(node.name) && PROJECTILE.equals(node.superName)
                && fireBurst(instanceMethod(node, "applyFireDamageAndPlacement", "(L" + LEVEL + ";" + VEC3 + "FL" + ENTITY + ";)V"),
                    "inFire", 3, false);
    }

    private static boolean sadeastHellfire(ClassNode node) {
        return (SG + "entity/throwable/ThrowableHellfireBombEntity").equals(node.name)
                && fireBurst(declaredMethod(node, "createSoulFireExplosion", "(L" + ENTITY + ";F)V", true), "onFire", 4, true);
    }

    private static boolean fireBurst(MethodNode burst, String fireSource, double peak, boolean afterTerrain) {
        if (burst == null || !constant(burst, peak)) return false;
        var query = uniqueCall(burst, LEVEL, "getEntitiesOfClass", FIND_LIVING);
        var ignite = uniqueCall(burst, LIVING, "igniteForSeconds", "(F)V");
        var hurt = uniqueCall(burst, LIVING, "hurt", HURT);
        var source = uniqueCall(burst, "net/minecraft/world/damagesource/DamageSources", fireSource, "()" + DAMAGE_SOURCE);
        if (query == null || ignite == null || hurt == null || source == null
                || burst.instructions.indexOf(query) >= burst.instructions.indexOf(ignite)
                || burst.instructions.indexOf(ignite) >= burst.instructions.indexOf(source)
                || previousInstruction(previousInstruction(hurt)) != source) return false;

        var finish = uniqueCall(burst, EXPLOSION, "finalizeExplosion", "(Z)V");
        if (!afterTerrain) return finish == null;
        var start = uniqueCall(burst, EVENT_HOOKS, "onExplosionStart", EXPLOSION_START);
        return finish != null && exitsBeforeHit(burst, start, query)
                && burst.instructions.indexOf(start) < burst.instructions.indexOf(finish)
                && burst.instructions.indexOf(finish) < burst.instructions.indexOf(query);
    }

    private static MethodNode instanceMethod(ClassNode node, String name, String descriptor) {
        return declaredMethod(node, name, descriptor, false);
    }

    private static MethodNode declaredMethod(ClassNode node, String name, String descriptor, boolean isStatic) {
        return node == null ? null : node.methods.stream().filter(candidate -> method(candidate, name, descriptor, isStatic))
                .findFirst().orElse(null);
    }

    private static AbstractInsnNode afterDetonate(MethodNode explode) {
        if (explode == null) return null;
        var detonate = uniqueCall(explode, EVENT_HOOKS, "onExplosionDetonate", DETONATE);
        var hurt = uniqueCall(explode, ENTITY, "hurt", HURT);
        return detonate != null && hurt != null && explode.instructions.indexOf(detonate) < explode.instructions.indexOf(hurt)
                ? hurt : null;
    }

    private static boolean finalField(ClassNode node, String name, String descriptor) {
        return node.fields.stream().anyMatch(field -> name.equals(field.name) && descriptor.equals(field.desc)
                && (field.access & (Opcodes.ACC_FINAL | Opcodes.ACC_STATIC)) == Opcodes.ACC_FINAL);
    }

    private static boolean loadsField(MethodNode method, String owner, String name, String descriptor) {
        for (var instruction : method.instructions) if (reads(instruction, owner, name, descriptor)) return true;
        return false;
    }

    private static boolean constant(MethodNode method, Number value) {
        for (var instruction : method.instructions) if (instruction instanceof LdcInsnNode ldc && value.equals(ldc.cst)) return true;
        return false;
    }

    private static boolean simpleGetter(MethodNode method, String owner, String name, String descriptor) {
        if (method == null || method.instructions.size() == 0) return false;
        var first = method.instructions.getFirst();
        if (first.getOpcode() < 0) first = nextInstruction(first);
        if (!hasOpcode(first, Opcodes.ALOAD)) return false;
        var get = nextInstruction(first);
        return reads(get, owner, name, descriptor) && hasOpcode(nextInstruction(get), Opcodes.ARETURN);
    }

    private static boolean reads(AbstractInsnNode instruction, String owner, String name, String descriptor) {
        return instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                && owner.equals(field.owner) && name.equals(field.name) && descriptor.equals(field.desc);
    }

    private static boolean hasOpcode(AbstractInsnNode instruction, int opcode) {
        return instruction != null && instruction.getOpcode() == opcode;
    }

    private ScorchedGunsExplosionContracts() {}
}
