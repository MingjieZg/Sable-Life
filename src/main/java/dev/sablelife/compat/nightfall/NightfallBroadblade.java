package dev.sablelife.compat.nightfall;

import java.util.Arrays;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

final class NightfallBroadblade {
    static final TagKey<DamageType> EXTRA_DAMAGE = TagKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("efn", "efn_broadblade_extra_damage"));
    private static final String SKILL = "com/hm/efn/skill/weapon_innate/BroadBladeInnate";
    private static final String SOURCE = "yesman/epicfight/world/damagesource/EpicFightDamageSource";
    private static final String MODIFIER = "yesman/epicfight/api/utils/math/ValueModifier";
    private static final String PRE = "yesman/epicfight/api/event/types/entity/DealDamageEvent$Pre";

    static void applySingleTarget(ServerPlayerPatch patch, EpicFightDamageSource source) {
        var mainHand = patch.getOriginal().getMainHandItem();
        var innate = EpicFightCapabilities.getItemStackCapability(mainHand).getInnateSkill(patch, mainHand);
        if (innate == null || !innate.getClass().getName().equals(SKILL.replace('/', '.'))
                || !patch.getSkill(SkillSlots.WEAPON_INNATE).hasSkill(innate) || source.is(EXTRA_DAMAGE)) return;
        source.attachDamageModifier(SingleTargetDamage.MODIFIER);
    }

    private static final class SingleTargetDamage {
        private static final ValueModifier MODIFIER = ValueModifier.multiplier(readMultiplier());
    }

    private static float readMultiplier() {
        var node = NightfallMixinPlugin.read("efn", SKILL);
        if (node == null) return 1;
        // Read the native `list.size() == 1 && !source.is(EXTRA_DAMAGE)` branch. A changed listener leaves the normal body strike intact.
        for (var method : node.methods) {
            if (!method.desc.equals("(Lyesman/epicfight/skill/SkillContainer;L" + PRE + ";)V")) continue;
            var code = Arrays.stream(method.instructions.toArray()).filter(instruction -> instruction.getOpcode() >= 0).toList();
            for (int i = 0; i + 16 < code.size(); i++) {
                if (!call(code.get(i), "java/util/List", "size", "()I")
                        || !(code.get(i + 1) instanceof VarInsnNode store) || store.getOpcode() != Opcodes.ISTORE
                        || !(code.get(i + 4) instanceof VarInsnNode load) || load.getOpcode() != Opcodes.ILOAD || load.var != store.var
                        || code.get(i + 5).getOpcode() != Opcodes.ICONST_1
                        || !(code.get(i + 6) instanceof JumpInsnNode countCheck) || countCheck.getOpcode() != Opcodes.IF_ICMPNE
                        || !call(code.get(i + 8), PRE, "getDamageSource", "()L" + SOURCE + ";")
                        || !(code.get(i + 9) instanceof FieldInsnNode tag) || tag.getOpcode() != Opcodes.GETSTATIC
                        || !tag.owner.equals(SKILL) || !tag.name.equals("EFN_BROADBLADE_EXTRA_DAMAGE")
                        || !call(code.get(i + 10), SOURCE, "is", "(Lnet/minecraft/tags/TagKey;)Z")
                        || !(code.get(i + 11) instanceof JumpInsnNode tagCheck) || tagCheck.getOpcode() != Opcodes.IFNE
                        || tagCheck.label != countCheck.label) continue;
                if (!call(code.get(i + 13), PRE, "getDamageSource", "()L" + SOURCE + ";")
                        || !(code.get(i + 14) instanceof LdcInsnNode literal) || !(literal.cst instanceof Float factor)
                        || !call(code.get(i + 15), MODIFIER, "multiplier", "(F)L" + MODIFIER + ";")
                        || !call(code.get(i + 16), SOURCE, "attachDamageModifier", "(L" + MODIFIER + ";)L" + SOURCE + ";")) continue;
                if (Float.isFinite(factor) && factor > 0) return factor;
            }
        }
        return 1;
    }

    private static boolean call(AbstractInsnNode instruction, String owner, String name, String descriptor) {
        return instruction instanceof MethodInsnNode method && method.owner.equals(owner)
                && method.name.equals(name) && method.desc.equals(descriptor);
    }

    private NightfallBroadblade() {}
}
