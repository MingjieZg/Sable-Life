package dev.sablelife.compat.nightfall;

import com.mojang.logging.LogUtils;
import dev.sablelife.compat.OptionalMod;
import dev.sablelife.compat.epicfight.EpicFightMixinPlugin;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Selects independently compatible native strike and deferred skill hooks without loading optional mod classes. */
public final class NightfallMixinPlugin implements IMixinConfigPlugin {
    private static final String AVALON = "com/merlin204/avalon/epicfight/animations/AvalonAttackAnimation";
    private static final String AVALON_PHASE = AVALON + "$AvalonPhase";
    private static final String SCAN = "com/hm/efn/animations/types/ScanAttackAnimation";
    private static final String JUDGMENT = "com/hm/efn/util/yamato/DMC_V_JC_Server";
    private static final String PATCH_OWNER = "yesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch";
    private static final String PATCH = "L" + PATCH_OWNER + ";";
    private static final String ATTACK = "yesman/epicfight/api/animation/types/AttackAnimation";
    private static final String PHASE = ATTACK + "$Phase";
    private static final String STATE = "Lyesman/epicfight/api/animation/types/EntityState;";
    private static final String ENTITY = "Lnet/minecraft/world/entity/Entity;";
    private static final String LIVING = "Lnet/minecraft/world/entity/LivingEntity;";
    private static final String SOURCE = "Lyesman/epicfight/world/damagesource/EpicFightDamageSource;";
    private static final String BEGIN = "(" + PATCH + ")V";
    private static final String END = "(" + PATCH + "Lyesman/epicfight/api/asset/AssetAccessor;Z)V";
    private static final String COLLISION = "(" + PATCH + "FF" + STATE + STATE + "L" + PHASE + ";)V";
    private static final String COLLIDERS = "(" + PATCH + "L" + ATTACK + ";FFF)Ljava/util/List;";
    private static final String HIT = "(" + SOURCE + ENTITY + "Lnet/minecraft/world/InteractionHand;)Lyesman/epicfight/api/utils/AttackResult;";
    private static final String CUT_DAMAGE = "(" + PATCH + ENTITY + "Lyesman/epicfight/api/animation/AnimationManager$AnimationAccessor;FF)V";

    @Override public List<String> getMixins() {
        var version = OptionalMod.version("efn");
        if (version.isEmpty() || !EpicFightMixinPlugin.supported()) return List.of();
        var mixins = new ArrayList<String>();
        if (avalon()) {
            mixins.add("NightfallAvalonAttackMixin");
            mixins.add("NightfallAvalonPhaseMixin");
        } else LogUtils.getLogger().info("Sable Life skipped Nightfall {} Avalon compatibility: unsupported native strike interface", version);
        if (judgmentCut()) {
            mixins.add("NightfallJudgmentCutScanMixin");
            mixins.add("NightfallJudgmentCutServerMixin");
        } else LogUtils.getLogger().info("Sable Life skipped Nightfall {} Judgment Cut End compatibility: unsupported deferred attack interface", version);
        return mixins;
    }

    private static boolean avalon() {
        var animation = read("epic_fight_avalon", AVALON);
        var phase = read("epic_fight_avalon", AVALON_PHASE);
        var strike = method(animation, "hurtCollidingEntities", COLLISION);
        return field(animation, "damageMulti") && field(phase, "phaseDamageMulti")
                && method(animation, "begin", BEGIN) != null && method(animation, "end", END) != null
                && method(phase, "resetAttackRecord", BEGIN) != null
                && calls(strike, PHASE, "getCollidingEntities", COLLIDERS) == 1
                && calls(strike, PATCH_OWNER, "isTargetInvulnerable", "(" + ENTITY + ")Z") == 1
                && calls(strike, PATCH_OWNER, "attack", HIT) == 1;
    }

    private static boolean judgmentCut() {
        var scanner = read("efn", SCAN);
        var damage = read("efn", JUDGMENT);
        var hit = method(damage, "HurtEntity", CUT_DAMAGE);
        return method(scanner, "begin", BEGIN) != null && method(scanner, "end", END) != null
                && calls(method(scanner, "ScanTarget", COLLISION), PHASE, "getCollidingEntities", COLLIDERS) == 1
                && method(damage, "postAttack", BEGIN) != null
                && method(damage, "getCutRate", "()D") != null && method(damage, "getHealthPercentage", "()D") != null
                && calls(method(damage, "lambda$postAttack$1", "(" + PATCH + LIVING + ")V"), JUDGMENT, "HurtEntity", CUT_DAMAGE) == 1
                && calls(hit, "net/minecraft/world/entity/LivingEntity", "getMaxHealth", "()F") == 1
                && calls(hit, JUDGMENT, "isBoss", "(" + LIVING + ")Z") == 2;
    }

    static ClassNode read(String mod, String name) {
        var bytes = OptionalMod.classBytes(mod, name);
        if (bytes == null) return null;
        try {
            var node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    private static boolean field(ClassNode node, String name) {
        return node != null && node.fields.stream().anyMatch(field -> field.name.equals(name) && field.desc.equals("F"));
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        if (node == null) return null;
        for (var method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor) && method.instructions.size() > 0) return method;
        }
        return null;
    }

    private static int calls(MethodNode method, String owner, String name, String descriptor) {
        if (method == null) return 0;
        int count = 0;
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals(owner)
                    && call.name.equals(name) && call.desc.equals(descriptor)) count++;
        }
        return count;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) { return true; }
    @Override public void acceptTargets(Set<String> own, Set<String> other) {}
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
