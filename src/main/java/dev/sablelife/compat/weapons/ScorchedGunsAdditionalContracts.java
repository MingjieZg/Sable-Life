package dev.sablelife.compat.weapons;

import static dev.sablelife.compat.weapons.WeaponMixinContract.method;
import static dev.sablelife.compat.weapons.WeaponMixinContract.nextInstruction;
import static dev.sablelife.compat.weapons.WeaponMixinContract.previousInstruction;
import static dev.sablelife.compat.weapons.WeaponMixinContract.uniqueCall;

import java.util.function.Function;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Verify stock AbstractArrow impact and damage behavior before attaching an optional damage profile. */
final class ScorchedGunsAdditionalContracts {
    private static final String PROJECTILES = "top/ribs/scguns/entity/projectile/";
    private static final String TURRET = PROJECTILES + "turret/TurretProjectileEntity";
    private static final String ARROW = "net/minecraft/world/entity/projectile/AbstractArrow";
    private static final String DAMAGE_SOURCES = "net/minecraft/world/damagesource/DamageSources";
    private static final String DAMAGE_SOURCE = "Lnet/minecraft/world/damagesource/DamageSource;";
    private static final String ARROW_SOURCE = "(L" + ARROW + ";Lnet/minecraft/world/entity/Entity;)" + DAMAGE_SOURCE;
    private static final String HURT = "(" + DAMAGE_SOURCE + "F)Z";

    static boolean matches(String hook, ClassNode node, Function<String, byte[]> classes) {
        return switch (hook) {
            case "ScorchedGunsPenetratorMixin" -> penetrator(node);
            case "ScorchedGunsTurretShatterMixin" -> turretShatter(node);
            default -> nativeArrow(hook, node);
        };
    }

    private static boolean nativeArrow(String hook, ClassNode node) {
        boolean roundUp = hook.equals("ScorchedGunsNpcArrowMixin");
        boolean target = switch (hook) {
            case "ScorchedGunsTurretArrowMixin" -> node.name.equals(TURRET);
            case "ScorchedGunsNpcArrowMixin" -> node.name.equals(PROJECTILES + "EnemyProjectileEntity")
                    || node.name.equals(PROJECTILES + "BrassBoltEntity");
            default -> false;
        };
        return target && ARROW.equals(node.superName)
                && delegatesToArrow(node, "tick", "()V")
                && delegatesToArrow(node, "onHit", "(Lnet/minecraft/world/phys/HitResult;)V")
                && delegatesToArrow(node, "onHitBlock", "(Lnet/minecraft/world/phys/BlockHitResult;)V")
                && node.methods.stream().anyMatch(impact -> method(impact, "onHitEntity",
                        "(Lnet/minecraft/world/phys/EntityHitResult;)V", false)
                        && nativeDamage(impact, node.name, roundUp));
    }

    private static boolean delegatesToArrow(ClassNode node, String name, String descriptor) {
        return node.methods.stream().anyMatch(candidate -> {
            if (!method(candidate, name, descriptor, false)) return false;
            var call = uniqueCall(candidate, ARROW, name, descriptor);
            return call != null && call.getOpcode() == Opcodes.INVOKESPECIAL;
        });
    }

    private static boolean nativeDamage(MethodNode impact, String owner, boolean roundUp) {
        var base = uniqueCall(impact, owner, "getBaseDamage", "()D");
        var source = uniqueCall(impact, DAMAGE_SOURCES, "arrow", ARROW_SOURCE);
        var hurt = uniqueCall(impact, "net/minecraft/world/entity/LivingEntity", "hurt", HURT);
        if (base == null || source == null || hurt == null) return false;

        AbstractInsnNode conversion = nextInstruction(base);
        AbstractInsnNode operand = previousInstruction(hurt);
        if (conversion == null || operand == null) return false;
        int stores, loads;
        if (roundUp) {
            if (!(conversion instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESTATIC
                    || !call.owner.equals("net/minecraft/util/Mth") || !call.name.equals("ceil")
                    || !call.desc.equals("(D)I") || operand.getOpcode() != Opcodes.I2F) return false;
            operand = previousInstruction(operand);
            stores = Opcodes.ISTORE;
            loads = Opcodes.ILOAD;
        } else {
            if (conversion.getOpcode() != Opcodes.D2F) return false;
            stores = Opcodes.FSTORE;
            loads = Opcodes.FLOAD;
        }
        return nextInstruction(conversion) instanceof VarInsnNode store && store.getOpcode() == stores
                && operand instanceof VarInsnNode load && load.getOpcode() == loads && load.var == store.var
                && previousInstruction(load) == source && impact.instructions.indexOf(store) < impact.instructions.indexOf(source);
    }

    private static boolean penetrator(ClassNode node) {
        String position = "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;";
        return node.name.equals("top/ribs/scguns/blockentity/PenetratorBlockEntity")
                && node.methods.stream().anyMatch(detonation -> method(detonation, "explode",
                        position + "Lnet/minecraft/world/level/block/state/BlockState;)V", false)
                        && uniqueCall(detonation, node.name, "applyDamageToEntities", position + ")V") != null)
                && node.methods.stream().anyMatch(damage -> method(damage, "applyDamageToEntities",
                        position + ")V", false)
                        && nativePenetratorBox(damage));
    }

    private static boolean nativePenetratorBox(MethodNode damage) {
        var entities = uniqueCall(damage, "net/minecraft/world/level/Level", "getEntities",
                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;");
        var source = uniqueCall(damage, DAMAGE_SOURCES, "explosion",
                "(Lnet/minecraft/world/level/Explosion;)" + DAMAGE_SOURCE);
        var hurt = uniqueCall(damage, "net/minecraft/world/entity/Entity", "hurt", HURT);
        if (entities == null || source == null || hurt == null
                || !(previousInstruction(entities) instanceof MethodInsnNode area)
                || !area.owner.equals("net/minecraft/world/phys/AABB") || !area.name.equals("<init>")
                || !area.desc.equals("(DDDDDD)V") || previousInstruction(source).getOpcode() != Opcodes.ACONST_NULL
                || !(nextInstruction(source) instanceof VarInsnNode sourceStore) || sourceStore.getOpcode() != Opcodes.ASTORE
                || !(previousInstruction(hurt) instanceof VarInsnNode amount) || amount.getOpcode() != Opcodes.FLOAD
                || !(previousInstruction(amount) instanceof VarInsnNode nativeSource)
                || nativeSource.getOpcode() != Opcodes.ALOAD || nativeSource.var != sourceStore.var) return false;
        var instructions = damage.instructions;
        if (instructions.indexOf(entities) >= instructions.indexOf(source)
                || instructions.indexOf(source) >= instructions.indexOf(hurt)) return false;
        for (var instruction = source.getNext(); instruction != hurt; instruction = instruction.getNext()) {
            if (instruction instanceof LdcInsnNode constant && Float.valueOf(9).equals(constant.cst)
                    && nextInstruction(constant) instanceof VarInsnNode store
                    && store.getOpcode() == Opcodes.FSTORE && store.var == amount.var) return true;
        }
        return false;
    }

    private static boolean turretShatter(ClassNode node) {
        if (!node.name.equals(TURRET) || !node.superName.equals(ARROW)) return false;
        String vector = "Lnet/minecraft/world/phys/Vec3;";
        String rayDescriptor = "(" + vector + vector + "F)V";
        return node.methods.stream().anyMatch(fire -> method(fire, "fireShrapnel", "(" + vector + ")V", false)
                        && uniqueCall(fire, TURRET, "traceShrapnelRay", rayDescriptor) != null)
                && node.methods.stream().anyMatch(ray -> method(ray, "traceShrapnelRay", rayDescriptor, false)
                        && nativeShatterRay(ray));
    }

    private static boolean nativeShatterRay(MethodNode ray) {
        var hurt = uniqueCall(ray, "net/minecraft/world/entity/Entity", "hurt", HURT);
        var source = uniqueCall(ray, DAMAGE_SOURCES, "arrow", ARROW_SOURCE);
        var clip = uniqueCall(ray, "net/minecraft/world/level/Level", "clip",
                "(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;");
        var cap = uniqueCall(ray, "java/lang/Math", "min", "(II)I");
        if (hurt == null || source == null || clip == null || cap == null
                || !(previousInstruction(hurt) instanceof VarInsnNode amount) || amount.getOpcode() != Opcodes.FLOAD
                || amount.var != 3 || previousInstruction(amount) != source
                || previousInstruction(cap).getOpcode() != Opcodes.ICONST_3
                || !(nextInstruction(cap) instanceof FieldInsnNode reset) || reset.getOpcode() != Opcodes.PUTFIELD
                || !reset.owner.equals("net/minecraft/world/entity/Entity") || !reset.name.equals("invulnerableTime")
                || !reset.desc.equals("I")) return false;

        var instructions = ray.instructions;
        // The terrain clip and entity hit are exclusive branches of the same native ray.
        for (var instruction : instructions) {
            if (!(instruction instanceof JumpInsnNode noTarget) || noTarget.getOpcode() != Opcodes.IFNULL
                    || instructions.indexOf(noTarget) >= instructions.indexOf(hurt)
                    || instructions.indexOf(hurt) >= instructions.indexOf(cap)
                    || instructions.indexOf(cap) >= instructions.indexOf(noTarget.label)
                    || instructions.indexOf(noTarget.label) >= instructions.indexOf(clip)) continue;
            for (var after = reset.getNext(); after != noTarget.label; after = after.getNext()) {
                if (after instanceof JumpInsnNode tail && tail.getOpcode() == Opcodes.GOTO
                        && instructions.indexOf(clip) < instructions.indexOf(tail.label)) return true;
            }
        }
        return false;
    }

    private ScorchedGunsAdditionalContracts() {}
}
