package dev.sablelife.compat.weapons;

import static dev.sablelife.compat.weapons.WeaponMixinContract.hasCall;
import static dev.sablelife.compat.weapons.WeaponMixinContract.method;
import static dev.sablelife.compat.weapons.WeaponMixinContract.previousInstruction;
import static dev.sablelife.compat.weapons.WeaponMixinContract.uniqueCall;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

final class ScorchedGunsSpecialContracts {
    private static final String BASE = "top/ribs/scguns/entity/projectile/ProjectileEntity";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity";
    private static final String VEC3 = "Lnet/minecraft/world/phys/Vec3;";
    private static final String ENTITY_HIT = "(L" + ENTITY + ";" + VEC3.repeat(3) + "Z)V";
    private static final String HURT = "(Lnet/minecraft/world/damagesource/DamageSource;F)Z";

    private ScorchedGunsSpecialContracts() {}

    static boolean matches(String hook, ClassNode node) {
        if (!BASE.equals(node.superName)) return false;
        return switch (hook) {
            case "ScorchedGunsLightningMixin" -> lightning(node);
            case "ScorchedGunsShatterMixin" -> shatter(node);
            default -> false;
        };
    }

    private static boolean lightning(ClassNode node) {
        return node.name.equals("top/ribs/scguns/entity/projectile/LightningProjectileEntity")
                && node.fields.stream().anyMatch(f -> f.name.equals("currentDamage") && f.desc.equals("F")
                    && (f.access & Opcodes.ACC_STATIC) == 0)
                && node.fields.stream().anyMatch(f -> f.name.equals("hitEntities") && f.desc.equals("Ljava/util/Set;")
                    && (f.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == Opcodes.ACC_FINAL)
                && node.methods.stream().anyMatch(m -> method(m, "onHitEntity", ENTITY_HIT, false)
                    && previousInstruction(uniqueCall(m, LIVING, "hurt", HURT)) instanceof FieldInsnNode damage
                    && damage.getOpcode() == Opcodes.GETFIELD && damage.owner.equals(node.name)
                    && damage.name.equals("currentDamage") && damage.desc.equals("F")
                    && hasCall(m, "java/util/Set", "add", "(Ljava/lang/Object;)Z"));
    }

    private static boolean shatter(ClassNode node) {
        String rayDamage = "(L" + ENTITY + ";" + VEC3 + "F)V";
        return node.name.equals("top/ribs/scguns/entity/projectile/ShatterRoundProjectileEntity")
                && node.methods.stream().anyMatch(m -> method(m, "onHitEntity", ENTITY_HIT, false)
                    && hasCall(m, BASE, "onHitEntity", ENTITY_HIT))
                && node.methods.stream().anyMatch(m -> {
                    if (!method(m, "traceShrapnelRay", "(" + VEC3.repeat(2) + "FI)V", false)) return false;
                    var clip = uniqueCall(m, "net/minecraft/world/level/Level", "clip",
                            "(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;");
                    var entityHit = uniqueCall(m, node.name, "damageEntityWithShrapnel", rayDamage);
                    if (clip == null || entityHit == null) return false;
                    for (var next = entityHit.getNext(); next != null && next != clip; next = next.getNext()) {
                        if (next instanceof JumpInsnNode skip && skip.getOpcode() == Opcodes.IFNE
                                && m.instructions.indexOf(skip.label) > m.instructions.indexOf(clip)) return true;
                    }
                    return false;
                })
                && node.methods.stream().anyMatch(m -> {
                    if (!method(m, "damageEntityWithShrapnel", rayDamage, false)
                            || uniqueCall(m, ENTITY, "hurt", HURT) == null) return false;
                    for (var instruction : m.instructions) {
                        if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                                && field.owner.equals(ENTITY) && field.name.equals("invulnerableTime") && field.desc.equals("I")
                                && previousInstruction(field) instanceof MethodInsnNode min
                                && min.owner.equals("java/lang/Math") && min.name.equals("min") && min.desc.equals("(II)I")
                                && previousInstruction(min).getOpcode() == Opcodes.ICONST_3) return true;
                    }
                    return false;
                });
    }
}
