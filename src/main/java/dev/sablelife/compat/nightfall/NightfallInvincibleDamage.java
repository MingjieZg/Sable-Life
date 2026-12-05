package dev.sablelife.compat.nightfall;

import com.mojang.logging.LogUtils;
import dev.sablelife.compat.ModVersion;
import dev.sablelife.compat.OptionalMod;
import java.lang.reflect.Method;
import java.util.function.Function;
import net.minecraft.world.entity.player.Player;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

/** Reuses Invincible's active damage modifier for a real Nightfall combo whose target is a structure. */
public final class NightfallInvincibleDamage {
    private static final String MOD = "invincible";
    private static final String INNATE = "com/hm/efn/skill/EFNWeaponInnateBase";
    private static final String ROOT = "com/p1nero/invincible/";
    private static final String SKILL = ROOT + "skill/AbstractInvincibleSkill";
    private static final String ATTACHMENTS = ROOT + "attachment/InvincibleAttachments";
    private static final String ATTACHED_PLAYER = ROOT + "attachment/InvinciblePlayer";
    private static final String GET_PLAYER = "(Lnet/minecraft/world/entity/player/Player;)L" + ATTACHED_PLAYER + ";";
    private static final String MODIFIER = "Lyesman/epicfight/api/utils/math/ValueModifier;";
    private static final String GET_MODIFIER = "()" + MODIFIER;
    private static final String SOURCE = "yesman/epicfight/world/damagesource/EpicFightDamageSource";
    private static final String APPLY_MODIFIER = "(" + MODIFIER + ")L" + SOURCE + ";";
    private static final String CONTAINER = "Lyesman/epicfight/skill/SkillContainer;";
    private static final String LISTENER = "Lyesman/epicfight/api/event/EntityEventListener;";
    private static final String PRE = "Lyesman/epicfight/api/event/types/entity/DealDamageEvent$Pre;";
    private static final String EVENT_HOOK = "yesman/epicfight/api/event/EpicFightEventHooks$Entity";
    private static volatile boolean failed;

    private record Access(Class<?> innate, Method getPlayer, Method getModifier) {}

    private static final class Binding {
        private static final Access ACCESS = bind();
    }

    private NightfallInvincibleDamage() {}

    public static boolean supported() {
        return !failed && Binding.ACCESS != null;
    }

    public static void attach(ServerPlayerPatch patch, EpicFightDamageSource source) {
        var animation = source.getAnimation();
        if (animation == null || animation.registryName() == null || !animation.registryName().getNamespace().equals("efn")
                || !supported()) return;
        var player = patch.getOriginal();
        if (source.getEntity() != player || !patch.isEpicFightMode() || player.isSpectator()) return;
        var slot = patch.getSkill(SkillSlots.WEAPON_INNATE);
        var skill = slot.getSkill();
        var access = Binding.ACCESS;
        if (!access.innate.isInstance(skill) || !skill.getRegistryName().getNamespace().equals("efn")) return;
        var item = player.getMainHandItem();
        if (EpicFightCapabilities.getItemStackCapability(item).getInnateSkill(patch, item) != skill) return;

        try {
            var attached = access.getPlayer.invoke(null, player);
            if (attached != null && access.getModifier.invoke(attached) instanceof ValueModifier modifier) {
                source.attachDamageModifier(modifier);
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            failed = true;
            LogUtils.getLogger().warn("Sable Life skipped the Nightfall combo damage modifier after an Invincible API failure", failure);
        }
    }

    private static Access bind() {
        var version = OptionalMod.version(MOD);
        if (version.isEmpty() || OptionalMod.version("efn").isEmpty()) return null;
        if (!matches(version, name -> OptionalMod.classBytes(name.equals(INNATE) ? "efn" : MOD, name))) {
            LogUtils.getLogger().info("Sable Life skipped the Nightfall combo damage modifier for Invincible {}: unsupported native damage interface", version);
            return null;
        }
        try {
            var loader = NightfallInvincibleDamage.class.getClassLoader();
            var innate = Class.forName(INNATE.replace('/', '.'), false, loader);
            var attached = Class.forName(ATTACHED_PLAYER.replace('/', '.'), false, loader);
            var attachments = Class.forName(ATTACHMENTS.replace('/', '.'), false, loader);
            var nativeSkill = Class.forName(SKILL.replace('/', '.'), false, loader);
            if (!nativeSkill.isAssignableFrom(innate)) return null;
            return new Access(innate, attachments.getMethod("getPlayer", Player.class), attached.getMethod("getDamageMultiplier"));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            LogUtils.getLogger().warn("Sable Life skipped the Nightfall combo damage modifier for Invincible {}", version, failure);
            return null;
        }
    }

    static boolean matches(String version, Function<String, byte[]> classes) {
        if (!ModVersion.atLeast(version, "21.15")) return false;
        var attachment = method(classes, ATTACHMENTS, "getPlayer", GET_PLAYER);
        var modifier = method(classes, ATTACHED_PLAYER, "getDamageMultiplier", GET_MODIFIER);
        var pre = method(classes, SKILL, "onDealDamageEventPre", "(" + PRE + CONTAINER + ")V");
        var register = method(classes, SKILL, "onInitiate", "(" + CONTAINER + LISTENER + ")V");
        if (classes.apply(INNATE) == null || attachment == null || (attachment.access & Opcodes.ACC_STATIC) == 0
                || modifier == null || (modifier.access & Opcodes.ACC_STATIC) != 0 || pre == null || register == null) return false;
        boolean registered = false;
        for (var instruction : register.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC
                    && field.owner.equals(EVENT_HOOK) && field.name.equals("DELIVER_DAMAGE_PRE")) registered = true;
        }
        if (!registered) return false;
        boolean readPlayer = false;
        boolean readModifier = false;
        int applies = 0;
        for (var instruction : pre.instructions) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(ATTACHMENTS) && call.name.equals("getPlayer") && call.desc.equals(GET_PLAYER)) readPlayer = true;
            if (call.owner.equals(ATTACHED_PLAYER) && call.name.equals("getDamageMultiplier")
                    && call.desc.equals(GET_MODIFIER) && readPlayer) readModifier = true;
            if (call.owner.equals(SOURCE) && call.name.equals("attachDamageModifier") && call.desc.equals(APPLY_MODIFIER)) {
                if (!readModifier) return false;
                applies++;
            }
        }
        return applies == 1;
    }

    private static MethodNode method(Function<String, byte[]> classes, String owner, String name, String descriptor) {
        var bytes = classes.apply(owner);
        if (bytes == null) return null;
        try {
            var node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (!node.name.equals(owner)) return null;
            for (var method : node.methods) {
                if (method.name.equals(name) && method.desc.equals(descriptor) && (method.access & Opcodes.ACC_PUBLIC) != 0
                        && method.instructions.size() != 0) return method;
            }
        } catch (RuntimeException malformed) {
            return null;
        }
        return null;
    }
}
