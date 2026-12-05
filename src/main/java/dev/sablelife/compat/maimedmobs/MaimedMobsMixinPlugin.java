package dev.sablelife.compat.maimedmobs;

import dev.sablelife.compat.OptionalMod;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class MaimedMobsMixinPlugin implements IMixinConfigPlugin {
    public static final String TARGET = "io.github.vidarrcrib.createlanterns.dismember.injury.Smashes";
    public static final String METHOD = "smashable";
    public static final String DESCRIPTOR = "(Lnet/minecraft/world/entity/LivingEntity;)Z";

    @Override public List<String> getMixins() {
        byte[] bytecode = OptionalMod.classBytes("maimedmobs", TARGET.replace('.', '/'));
        if (bytecode == null) return List.of();

        try {
            var target = new ClassNode();
            new ClassReader(bytecode).accept(target, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (var method : target.methods) {
                int flags = Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE;
                if (method.name.equals(METHOD) && method.desc.equals(DESCRIPTOR)
                        && (method.access & flags) == Opcodes.ACC_STATIC) {
                    return List.of("MaimedMobsSmashableMixin");
                }
            }
        } catch (RuntimeException ignored) {
            // An unreadable optional dependency cannot provide the expected interface.
        }
        return List.of();
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) { return true; }
    @Override public void acceptTargets(Set<String> own, Set<String> other) {}
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
