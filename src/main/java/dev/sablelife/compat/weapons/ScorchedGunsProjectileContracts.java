package dev.sablelife.compat.weapons;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Native collision and damage shapes for stock Scorched Guns projectile variants. */
public final class ScorchedGunsProjectileContracts {
    private static final String PACKAGE = "top/ribs/scguns/";
    private static final String ROUNDS = PACKAGE + "entity/projectile/";
    private static final String BASE = ROUNDS + "ProjectileEntity";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String BLOCK = "Lnet/minecraft/world/phys/BlockHitResult;";
    private static final String OSBORNE = ROUNDS + "OsborneSlugProjectileEntity";
    private static final String PENETRATION_BLOCK = "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;";
    private static final String HIT_TYPE = "net/minecraft/world/phys/HitResult$Type";
    private static final String DAMAGE = "Lnet/minecraft/world/damagesource/DamageSource;";
    private static final String HURT = "(" + DAMAGE + "F)Z";
    private static final String GUN_SOURCE = "(Lnet/minecraft/core/RegistryAccess;L" + BASE + ";L" + LIVING + ";)" + DAMAGE;
    private static final String ENTITY_HIT = "(L" + ENTITY + ";" + VEC + VEC + VEC + "Z)V";
    private static final String BLOCK_HIT = "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;DDD)V";
    private static final String NATIVE_HIT = "(Lnet/minecraft/world/phys/HitResult;" + VEC + VEC + ")V";
    private static final String SHOTBALL = ROUNDS + "ShotballProjectileEntity";
    private static final String THROWN_BASE = PACKAGE + "entity/throwable/ThrowableItemEntity";
    private static final String THROWN_BALL = PACKAGE + "entity/throwable/ThrowableShotballEntity";
    private static final String VANILLA_THROWABLE = "net/minecraft/world/entity/projectile/ThrowableProjectile";
    private static final String SHOTBALL_ENTITY = "(L" + BASE + "$EntityResult;)V";
    private static final String SHOTBALL_SPLASH = "(L" + ENTITY + ";" + VEC + "F)V";

    private static final Set<String> INHERITED = Set.of(
            "BasicBulletProjectileEntity", "HardenedBulletProjectileEntity", "BuckshotProjectileEntity",
            "HogRoundProjectileEntity", "FlechetteProjectileEntity", "NeedleProjectileEntity",
            "FrogDartProjectileEntity", "ShulkshotProjectileEntity", "SyringeProjectileEntity", "BlazeRodProjectileEntity");
    private static final Map<String, Integer> CUSTOM_DAMAGE = Map.ofEntries(
            Map.entry("AdvancedRoundProjectileEntity", 1), Map.entry("GibbsRoundProjectileEntity", 1),
            Map.entry("BeowulfProjectileEntity", 2), Map.entry("RamrodProjectileEntity", 2), Map.entry("FireRoundEntity", 1),
            Map.entry("SculkCellEntity", 2), Map.entry("BearPackShellProjectileEntity", 2), Map.entry("OsborneSlugProjectileEntity", 2),
            Map.entry("KrahgRoundProjectileEntity", 2), Map.entry("BlazeRodProjectileEntity", 1),
            Map.entry("PlasmaProjectileEntity", 2), Map.entry("MicroJetEntity", 2));
    private static final Map<String, Integer> CUSTOM_FLIGHT = Map.of(
            "BearPackShellProjectileEntity", 1, "OsborneSlugProjectileEntity", 1,
            "KrahgRoundProjectileEntity", 2, "BlazeRodProjectileEntity", 1);

    public static boolean matches(String hook, ClassNode node, Function<String, byte[]> classes) {
        if (hook.equals("ScorchedGunsThrowableShotballMixin")) return throwableShotball(node, classes);
        if (!BASE.equals(node.superName) || !node.name.startsWith(ROUNDS)
                || !WeaponMixinContract.inspect("ScorchedGunsProjectileMixin", BASE, classes).compatible()) return false;
        String name = node.name.substring(ROUNDS.length());
        return switch (hook) {
            case "ScorchedGunsDirectRoundMixin" -> INHERITED.contains(name) && inheritsImpact(node);
            case "ScorchedGunsCustomRoundMixin" -> customDamage(node, name);
            case "ScorchedGunsCustomFlightMixin" -> customFlight(node, name);
            case "ScorchedGunsKrahgHurtResetMixin" -> name.equals("KrahgRoundProjectileEntity")
                    && customDamage(node, name) && resetsVictim(method(node, "onHitEntity", ENTITY_HIT));
            case "ScorchedGunsShotballMixin" -> SHOTBALL.equals(node.name) && shotball(node);
            case "ScorchedGunsShotballSplashMixin" -> SHOTBALL.equals(node.name) && shotball(node) && shotballSplash(node);
            default -> false;
        };
    }

    private static boolean inheritsImpact(ClassNode node) {
        if (method(node, "onHit", NATIVE_HIT) != null) return false;
        var tick = method(node, "tick", "()V");
        var entity = method(node, "onHitEntity", ENTITY_HIT);
        var block = method(node, "onHitBlock", BLOCK_HIT);
        return (tick == null || calls(tick, BASE, "tick", "()V") == 1 && calls(tick, node.name, "onHitBlock", BLOCK_HIT) == 0)
                && (entity == null || calls(entity, BASE, "onHitEntity", ENTITY_HIT) == 1 && calls(entity, ENTITY, "hurt", HURT) == 0)
                && (block == null || calls(block, BASE, "onHitBlock", BLOCK_HIT) == 1);
    }

    private static boolean customDamage(ClassNode node, String name) {
        Integer expected = CUSTOM_DAMAGE.get(name);
        var nativeHit = method(node, "onHitEntity", ENTITY_HIT);
        return expected != null && method(node, "onHit", NATIVE_HIT) == null
                && nativeHit != null && sourceCount(nativeHit) == 1 && calls(nativeHit, ENTITY, "hurt", HURT) == expected;
    }

    private static boolean customFlight(ClassNode node, String name) {
        Integer expected = CUSTOM_FLIGHT.get(name);
        var tick = method(node, "tick", "()V");
        if (expected == null || !customDamage(node, name) || tick == null || tick.localVariables == null) return false;
        int hits = 0;
        for (var instruction : tick.instructions) {
            if (!customFlightAnchor(node.name, instruction)) continue;
            int callPosition = tick.instructions.indexOf(instruction);
            boolean hasOriginalHit = tick.localVariables.stream().anyMatch(local -> local.index == 3 && local.desc.equals(BLOCK)
                    && tick.instructions.indexOf(local.start) <= callPosition
                    && tick.instructions.indexOf(local.end) > callPosition);
            if (!hasOriginalHit || OSBORNE.equals(node.name) && !osbornePenetrationGate(tick, instruction)) return false;
            hits++;
        }
        return hits == expected;
    }

    private static boolean customFlightAnchor(String owner, AbstractInsnNode instruction) {
        if (!OSBORNE.equals(owner)) return call(instruction, owner, "onHitBlock", BLOCK_HIT);
        return call(instruction, owner, "canBreakBlock", "(" + PENETRATION_BLOCK + ")Z")
                || call(instruction, owner, "canBreakBlock", "(Lnet/minecraft/world/level/Level;" + PENETRATION_BLOCK + ")Z");
    }

    private static boolean osbornePenetrationGate(MethodNode tick, AbstractInsnNode anchor) {
        if (!(next(anchor) instanceof JumpInsnNode penetration) || penetration.getOpcode() != Opcodes.IFNE) return false;
        int anchorPosition = tick.instructions.indexOf(anchor);
        int successPosition = tick.instructions.indexOf(penetration.label);
        if (successPosition <= anchorPosition) return false;
        boolean stopsOnSolid = false;
        for (var instruction = penetration.getNext(); instruction != penetration.label; instruction = instruction.getNext())
            stopsOnSolid |= instruction.getOpcode() == Opcodes.RETURN;
        if (!stopsOnSolid) return false;
        for (var instruction : tick.instructions) {
            if (instruction == anchor) break;
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC
                    && field.owner.equals(HIT_TYPE) && field.name.equals("MISS") && field.desc.equals("L" + HIT_TYPE + ";")
                    && next(field) instanceof JumpInsnNode miss && miss.getOpcode() == Opcodes.IF_ACMPEQ
                    && tick.instructions.indexOf(miss.label) > anchorPosition) return true;
        }
        return false;
    }

    private static boolean shotball(ClassNode node) {
        var collisions = method(node, "handleCustomCollisions", "(" + VEC + VEC + ")V");
        var block = method(node, "handleBlockCollision", "(" + BLOCK + ")V");
        var entity = method(node, "handleEntityCollision", SHOTBALL_ENTITY);
        var getDamage = method(node, "getDamage", "()F");
        return collisions != null && calls(collisions, SHOTBALL, "handleBlockCollision", "(" + BLOCK + ")V") == 1
                && calls(collisions, SHOTBALL, "handleEntityCollision", SHOTBALL_ENTITY) == 1
                && block != null && usesNativeShotballMultiplier(block)
                && getDamage != null && node.fields.stream().anyMatch(field -> field.name.equals("currentDamageMultiplier") && field.desc.equals("F"))
                && entity != null && sourceCount(entity) == 1 && calls(entity, ENTITY, "hurt", HURT) == 1 && resetsVictim(entity);
    }

    private static boolean usesNativeShotballMultiplier(MethodNode block) {
        for (var instruction : block.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                    && field.owner.equals(SHOTBALL) && field.name.equals("currentDamageMultiplier") && field.desc.equals("F")
                    && next(field).getOpcode() == Opcodes.FMUL
                    && call(previous(previous(field)), SHOTBALL, "getDamage", "()F")) return true;
        }
        return false;
    }

    private static boolean throwableShotball(ClassNode node, Function<String, byte[]> classes) {
        if (!THROWN_BALL.equals(node.name) || !THROWN_BASE.equals(node.superName)) return false;
        var parentBytes = classes.apply(THROWN_BASE);
        if (parentBytes == null) return false;
        var parent = new ClassNode();
        new ClassReader(parentBytes).accept(parent, 0);
        var tick = method(parent, "tick", "()V");
        var hit = method(node, "onHit", "(Lnet/minecraft/world/phys/HitResult;)V");
        return VANILLA_THROWABLE.equals(parent.superName) && tick != null
                && calls(tick, VANILLA_THROWABLE, "tick", "()V") == 1
                && method(node, "getCurrentDamage", "()F") != null && hit != null
                && !hasGenericDamageGetter(parent) && !hasGenericDamageGetter(node)
                && calls(hit, "net/minecraft/world/level/Level", "getBlockState",
                        "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;") == 1
                && calls(hit, THROWN_BALL, "spawnDeathParticles", "(" + VEC + ")V") == 2
                && calls(hit, "net/minecraft/world/damagesource/DamageSources", "thrown",
                        "(L" + ENTITY + ";L" + ENTITY + ";)" + DAMAGE) == 2
                && calls(hit, ENTITY, "hurt", HURT) == 2;
    }

    private static boolean hasGenericDamageGetter(ClassNode node) {
        return node.methods.stream().anyMatch(method -> method.name.equals("getDamage") && method.desc.startsWith("()")
                || method.name.equals("getBaseDamage") && method.desc.startsWith("()")
                || method.name.equals("resolveDamage") && method.desc.startsWith("(" + VEC + ")"));
    }

    private static boolean shotballSplash(ClassNode node) {
        var collision = method(node, "handleEntityCollision", SHOTBALL_ENTITY);
        var splash = method(node, "applySplashKnockback", SHOTBALL_SPLASH);
        return collision != null && splash != null && calls(collision, SHOTBALL, "applySplashKnockback", SHOTBALL_SPLASH) == 1
                && sourceCount(splash) == 1 && calls(splash, LIVING, "hurt", HURT) == 1;
    }

    private static boolean resetsVictim(MethodNode method) {
        if (method == null) return false;
        for (var instruction : method.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                    && field.owner.equals(ENTITY) && field.name.equals("invulnerableTime") && field.desc.equals("I")
                    && previous(field).getOpcode() == Opcodes.ICONST_0) return true;
        }
        return false;
    }

    private static int sourceCount(MethodNode method) {
        return calls(method, PACKAGE + "init/ModDamageTypes$Sources", "projectile", GUN_SOURCE);
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        return node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(descriptor)
                && (m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_STATIC)) == 0).findFirst().orElse(null);
    }

    private static int calls(MethodNode method, String owner, String name, String descriptor) {
        int matches = 0;
        for (var instruction : method.instructions) {
            if (call(instruction, owner, name, descriptor)) matches++;
        }
        return matches;
    }

    private static boolean call(AbstractInsnNode instruction, String owner, String name, String descriptor) {
        return instruction instanceof MethodInsnNode call && call.owner.equals(owner)
                && call.name.equals(name) && call.desc.equals(descriptor);
    }

    private static AbstractInsnNode previous(AbstractInsnNode instruction) {
        var previous = instruction.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        return previous;
    }

    private static AbstractInsnNode next(AbstractInsnNode instruction) {
        var next = instruction.getNext();
        while (next != null && next.getOpcode() < 0) next = next.getNext();
        return next;
    }

    private ScorchedGunsProjectileContracts() {}
}
