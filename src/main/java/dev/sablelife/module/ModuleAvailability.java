package dev.sablelife.module;

import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.compat.sablecollision.EntityPassThroughMixinPlugin;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.RedstoneCorePolicy;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.stream.Stream;

/** Core capabilities are a hard boundary; server switches may only narrow them. */
public final class ModuleAvailability {
    public static boolean enabled(boolean redstoneCore,String type){
        type=TargetHealthSensor.canonical(type);
        if (!compatible(type)) return false;
        var addon = ModuleTypes.find(type);
        if (addon != null) {
            var core = redstoneCore ? Core.REDSTONE : Core.HEART;
            return addon.cores().contains(core) && SableLifeServerConfig.addonModuleEnabled(type, core);
        }
        return (redstoneCore?RedstoneCorePolicy.TYPES:VirtualModule.AVAILABLE_TYPES).contains(type)
                &&SableLifeServerConfig.moduleEnabled(redstoneCore,type);
    }
    public static boolean enabled(HeartBlockEntity heart,String type){
        type=TargetHealthSensor.canonical(type);
        if (!heart.isSurvivalCore()) return enabled(heart.isControlCore(), type);
        if (!compatible(type)) return false;
        var addon = ModuleTypes.find(type);
        if (addon != null) return addon.cores().contains(Core.SURVIVAL) && SableLifeServerConfig.addonModuleEnabled(type, Core.SURVIVAL);
        return SableLifeServerConfig.survivalModuleEnabled(type);
    }
    public static boolean enabled(HeartBlockEntity heart,VirtualModule module){return module!=null&&enabled(heart,module.type());}
    public static List<String> available(HeartBlockEntity heart){
        return types(VirtualModule.AVAILABLE_TYPES).filter(type->enabled(heart,type)).toList();
    }
    public static final int BUILTIN_CAPACITY = 256;

    /** Legacy first word. Built-in IDs retain their published order. */
    public static long mask(HeartBlockEntity heart) {
        return Policy.word(0, VirtualModule.AVAILABLE_TYPES.size(), i -> enabled(heart, VirtualModule.AVAILABLE_TYPES.get(i)));
    }

    /** Reuse the four words per core. The first sample initializes the baseline, even for bit 63 alone. */
    static final class Policy {
        private final long[] words = new long[BUILTIN_CAPACITY / Long.SIZE];
        private boolean initialized;

        private static long word(int first, int size, IntPredicate enabled) {
            int end = Math.min(first + Long.SIZE, size);
            long bits = 0;
            for (int i = first; i < end; i++) {
                if (enabled.test(i)) bits |= 1L << (i - first);
            }
            return bits;
        }

        boolean changed(HeartBlockEntity heart) {
            var types = VirtualModule.AVAILABLE_TYPES;
            return changed(types.size(), i -> enabled(heart, types.get(i)));
        }

        boolean changed(int count, IntPredicate enabled) {
            if (count > BUILTIN_CAPACITY) throw new IllegalStateException("Built-in module capacity exceeded");
            boolean changed = false;
            for (int first = 0; first < count; first += Long.SIZE) {
                int slot = first / Long.SIZE;
                long current = word(first, count, enabled);
                changed |= words[slot] != current;
                words[slot] = current;
            }
            boolean previous = initialized;
            initialized = true;
            return previous && changed;
        }
    }
    public static List<String> available(boolean redstoneCore){
        return types(redstoneCore?RedstoneCorePolicy.TYPES:VirtualModule.AVAILABLE_TYPES).filter(t->enabled(redstoneCore,t)).toList();
    }
    public static boolean authorable(String type) {
        return compatible(type) && (VirtualModule.AVAILABLE_TYPES.contains(type) || ModuleTypes.find(type) != null);
    }
    private static boolean compatible(String type) {
        return !VirtualModule.ENTITY_PASS_THROUGH.equals(type) || EntityPassThroughMixinPlugin.supported();
    }
    private static Stream<String> types(List<String> builtIn) {
        return Stream.concat(builtIn.stream(), ModuleTypes.extensionIds());
    }
    private ModuleAvailability(){}
}
