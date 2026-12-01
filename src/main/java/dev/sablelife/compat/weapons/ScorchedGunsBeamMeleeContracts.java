package dev.sablelife.compat.weapons;

import java.util.function.Function;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Check the native timing and accepted-contact anchors of the opt-in SG2 adapters. */
public final class ScorchedGunsBeamMeleeContracts {
    private static final String SG = "top/ribs/scguns/";
    private static final String PLAYER = "Lnet/minecraft/server/level/ServerPlayer;";
    private static final String PLAYER_ENTITY = "Lnet/minecraft/world/entity/player/Player;";
    private static final String ITEM_STACK = "Lnet/minecraft/world/item/ItemStack;";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String HIT = "Lnet/minecraft/world/phys/HitResult;";
    private static final String BLOCK_HIT = "Lnet/minecraft/world/phys/BlockHitResult;";
    private static final String ENTITY_HIT = "Lnet/minecraft/world/phys/EntityHitResult;";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String LIVING = "Lnet/minecraft/world/entity/LivingEntity;";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String GUN = "L" + SG + "common/Gun;";
    private static final String BEAM_INFO = SG + "client/handler/BeamHandler$BeamInfo";
    private static final String MELEE_HANDLER = SG + "client/handler/MeleeAttackHandler";
    private static final String BEAM_DESC = "(" + PLAYER + HIT + GUN + "D)V";
    private static final String MELEE_TRACE_DESC = "(" + PLAYER_ENTITY + ITEM_STACK + ")" + HIT;
    private static final String HURT_DESC = "(Lnet/minecraft/world/damagesource/DamageSource;F)Z";
    private static final String CLIP_DESC = "(Lnet/minecraft/world/level/ClipContext;)" + BLOCK_HIT;
    private static final String BEAM_RAY = "(L" + LEVEL + ";" + VEC + VEC + "L" + ENTITY + ";";

    public static final String ELMO_BEAM_DAMAGE = "handleBeamDamage" + BEAM_DESC;
    public static final String ELMO_ENTITY_DAMAGE = "handleEntityDamage(" + PLAYER + ENTITY_HIT + GUN + "D)V";
    public static final String SADEAST_BEAM_DAMAGE = "handleBeamEffects" + BEAM_DESC;
    public static final String HURT = "L" + ENTITY + ";hurt" + HURT_DESC;
    public static final String BEAM_TRACE = "getBeamHitResult" + BEAM_RAY + "D)" + HIT;
    public static final String MELEE_ATTACK = "performMeleeAttack(" + PLAYER + ")V";
    public static final String MELEE_TRACE = "L" + MELEE_HANDLER + ";rayTraceBlocks" + MELEE_TRACE_DESC;

    public static boolean matches(String hook, ClassNode node, Function<String, byte[]> classes) {
        return switch (hook) {
            case "ScorchedGunsElmoBeamMixin" -> beam(node, true);
            case "ScorchedGunsSadeastBeamMixin" -> beam(node, false);
            case "ScorchedGunsBeamTraceMixin" -> beamTrace(node);
            case "ScorchedGunsMeleeMixin" -> melee(node, classes);
            default -> false;
        };
    }

    private static boolean beamTrace(ClassNode node) {
        var trace = find(node, BEAM_TRACE);
        if (trace == null || trace.localVariables == null) return false;
        var clip = WeaponMixinContract.uniqueCall(trace, LEVEL, "clip", CLIP_DESC);
        if (clip == null) return false;
        // Sadeast chooses between vanilla, transformed Sable, and shield hits before the first block local is stored.
        var nearest = WeaponMixinContract.uniqueCall(trace, node.name, "nearestBlockHit",
                "(" + VEC + BLOCK_HIT + "[" + BLOCK_HIT + ")" + BLOCK_HIT);
        var store = WeaponMixinContract.nextInstruction(nearest == null ? clip : nearest);
        if (!(store instanceof VarInsnNode slot) || slot.getOpcode() != Opcodes.ASTORE
                || !WeaponMixinContract.hasCall(trace, "net/minecraft/world/phys/BlockHitResult", "getLocation", "()" + VEC)
                || !WeaponMixinContract.hasCall(trace, SG + "common/network/ServerPlayHandler", "rayTraceEntities",
                        "(L" + LEVEL + ";L" + ENTITY + ";" + VEC + VEC + ")" + ENTITY_HIT)) return false;
        var firstBlockLocal = trace.localVariables.stream().filter(local -> local.desc.equals(BLOCK_HIT)).findFirst();
        return firstBlockLocal.isPresent() && firstBlockLocal.get().index == slot.var
                && WeaponMixinContract.previousInstruction(firstBlockLocal.get().start) == slot;
    }

    private static boolean beam(ClassNode node, boolean elmo) {
        var pulse = find(node, "handleBeamWeapon(" + PLAYER + ITEM_STACK + GUN + ")V");
        var damage = find(node, elmo ? ELMO_BEAM_DAMAGE : SADEAST_BEAM_DAMAGE);
        var receiver = elmo ? find(node, ELMO_ENTITY_DAMAGE) : damage;
        if (pulse == null || damage == null || receiver == null || !beamCadence(pulse, node.name, damage.name)) return false;
        if (elmo && WeaponMixinContract.uniqueCall(damage, node.name, receiver.name, receiver.desc) == null) return false;
        var hurt = WeaponMixinContract.uniqueCall(receiver, ENTITY, "hurt", HURT_DESC);
        if (hurt == null) return false;
        for (var instruction = hurt.getNext(); instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                    && field.owner.equals(ENTITY) && field.name.equals("invulnerableTime") && field.desc.equals("I")
                    && WeaponMixinContract.previousInstruction(field).getOpcode() == Opcodes.ICONST_0) return true;
        }
        return false;
    }

    private static boolean beamCadence(MethodNode pulse, String owner, String damage) {
        var dispatch = WeaponMixinContract.uniqueCall(pulse, owner, damage, BEAM_DESC);
        if (dispatch == null || !WeaponMixinContract.hasCall(pulse, "java/lang/System", "currentTimeMillis", "()J")) return false;
        FieldInsnNode read = null;
        FieldInsnNode update = null;
        for (var instruction : pulse.instructions) {
            if (!(instruction instanceof FieldInsnNode field) || !field.owner.equals(BEAM_INFO)
                    || !field.name.equals("lastDamageTime") || !field.desc.equals("J")) continue;
            if (field.getOpcode() == Opcodes.GETFIELD && read == null) read = field;
            else if (field.getOpcode() == Opcodes.PUTFIELD && update == null) update = field;
            else return false;
        }
        int hit = pulse.instructions.indexOf(dispatch);
        if (read == null || update == null || pulse.instructions.indexOf(read) >= hit
                || pulse.instructions.indexOf(update) <= hit) return false;
        for (var instruction = read.getNext(); instruction != dispatch; instruction = instruction.getNext()) {
            if (instruction instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFLT) {
                return pulse.instructions.indexOf(jump.label) > pulse.instructions.indexOf(update);
            }
        }
        return false;
    }

    private static boolean melee(ClassNode node, Function<String, byte[]> classes) {
        var swing = find(node, MELEE_ATTACK);
        var trace = find(node, "rayTraceBlocks" + MELEE_TRACE_DESC);
        if (swing == null || trace == null) return false;
        var fallback = WeaponMixinContract.uniqueCall(swing, node.name, "rayTraceBlocks", MELEE_TRACE_DESC);
        var cooldown = WeaponMixinContract.uniqueCall(swing, node.name, "isMeleeOnCooldown",
                "(" + PLAYER_ENTITY + ITEM_STACK + ")Z");
        var target = WeaponMixinContract.uniqueCall(swing, node.name, "findTargetWithinReach",
                "(" + PLAYER_ENTITY + ITEM_STACK + ")" + LIVING);
        if (fallback == null || target == null || !WeaponMixinContract.exitsBeforeHit(swing, cooldown, fallback)
                || swing.instructions.indexOf(target) >= swing.instructions.indexOf(fallback)
                || !WeaponMixinContract.hasCall(trace, LEVEL, "clip", CLIP_DESC)) return false;
        var modifiers = WeaponMixinContract.read(SG + "util/GunModifierHelper", classes);
        return modifiers != null && find(modifiers, "getAdditionalDamage(" + ITEM_STACK + "Z)F") != null;
    }

    private static MethodNode find(ClassNode node, String signature) {
        for (var method : node.methods) {
            if ((method.name + method.desc).equals(signature)
                    && WeaponMixinContract.method(method, method.name, method.desc, true)) return method;
        }
        return null;
    }

    private ScorchedGunsBeamMeleeContracts() {}
}
