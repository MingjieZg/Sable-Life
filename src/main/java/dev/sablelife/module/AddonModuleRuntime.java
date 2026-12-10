package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.module.ModuleBehavior;
import dev.sablelife.api.module.ModuleContext;
import dev.sablelife.api.module.ModuleDefinition.MarkMode;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

final class AddonModuleRuntime {
    private static final class Context implements ModuleContext {
        private final ServerLevel level;
        private final HeartBlockEntity heart;
        private final VirtualModule module;
        private final UUID creatureId;
        private final Vec3 corePosition;
        private final List<Mark> marks;
        private Map<Integer, Integer> outputs;
        private boolean acceptingOutputs = true;

        Context(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 corePosition, List<Mark> marks) {
            this.level = level;
            this.heart = heart;
            this.module = module;
            this.creatureId = heart.creatureId();
            this.corePosition = corePosition;
            this.marks = marks;
        }

        @Override public ServerLevel level() { return level; }
        @Override public UUID moduleId() { return module.id(); }
        @Override public UUID creatureId() { return creatureId; }
        @Override public Vec3 corePosition() { return corePosition; }
        @Override public List<Mark> marks() { return marks; }

        @Override public double option(String key) {
            String field = "addon_" + key;
            if (ModuleFields.find(module.type(), field) == null) {
                throw new IllegalArgumentException("Unknown module option: " + key);
            }
            return module.value(field);
        }

        @Override
        public double coreSetting(ResourceLocation page, String key) {
            return CoreSettingsRegistry.value(heart, page, key);
        }

        @Override
        public String coreChoice(ResourceLocation page, String key) {
            return CoreSettingsRegistry.choice(heart, page, key);
        }

        @Override
        public int internalSignal(int channel) {
            return level.getServer().isSameThread() ? heart.wireless().addonInternalStrength(channel) : 0;
        }

        @Override
        public boolean setInternalSignal(int channel, int strength) {
            if (!acceptingOutputs || !level.getServer().isSameThread() || strength < 0 || strength > 15
                    || !heart.wireless().addonInternalChannel(channel)) return false;
            if (strength == 0) {
                if (outputs != null) outputs.remove(channel);
            } else {
                if (outputs == null) outputs = new HashMap<>();
                outputs.put(channel, strength);
            }
            return true;
        }

        void closeOutputs() { acceptingOutputs = false; }
    }

    private record Active(ModuleBehavior behavior, Context context) {}

    private final HashMap<UUID, Active> active = new HashMap<>();
    private final HashSet<UUID> failed = new HashSet<>();
    private List<VirtualModule> candidates;
    private DatapackModules.Catalog catalog;
    private HeartBlockEntity signalOwner;
    private int revision;
    private int generation;

    void tick(HeartBlockEntity heart, List<VirtualModule> modules, int moduleRevision) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        var currentCatalog = DatapackModules.current();
        if (candidates == null || revision != moduleRevision || catalog != currentCatalog) {
            candidates = modules.stream().filter(module -> ModuleTypes.find(module.type()) != null).toList();
            revision = moduleRevision;
            catalog = currentCatalog;
        }
        int currentGeneration = generation;
        Set<UUID> powered = null;
        Map<UUID, Map<Integer, Integer>> signals = null;
        for (var module : candidates) {
            var definition = ModuleTypes.find(module.type());
            if (!HeartModules.triggered(module, heart)) continue;
            if (powered == null) powered = new HashSet<>();
            powered.add(module.id());
            if (failed.contains(module.id())) continue;
            List<ModuleContext.Mark> marks = definition.markMode() == MarkMode.NONE ? List.of() : module.anchors().stream().map(anchor -> {
                var point = anchor.world(heart, false);
                return new ModuleContext.Mark(point, anchor.world(heart, true).subtract(point).normalize());
            }).toList();
            var context = new Context(level, heart, module,
                    SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter()), marks);
            try {
                var instance = active.get(module.id());
                if (instance == null) {
                    var behavior = Objects.requireNonNull(definition.behaviorFactory().get(), "Addon module behavior");
                    instance = new Active(behavior, context);
                    active.put(module.id(), instance);
                    behavior.onStart(context);
                } else {
                    instance = new Active(instance.behavior(), context);
                    active.put(module.id(), instance);
                }
                if (generation == currentGeneration) instance.behavior().onTick(context);
                if (generation == currentGeneration && context.outputs != null && !context.outputs.isEmpty()) {
                    if (signals == null) signals = new HashMap<>();
                    signals.put(module.id(), context.outputs);
                }
            } catch (RuntimeException | LinkageError exception) {
                LogUtils.getLogger().error("Addon module {} failed for {}", module.type(), module.id(), exception);
                if (generation == currentGeneration) failed.add(module.id());
                stop(active.remove(module.id()));
            } finally {
                context.closeOutputs();
            }
            if (generation != currentGeneration) return;
        }
        if (powered == null) {
            if (!active.isEmpty() || !failed.isEmpty()) stopAll();
            else clearSignals();
            return;
        }
        for (var id : List.copyOf(active.keySet())) {
            if (!powered.contains(id)) stop(active.remove(id));
        }
        if (generation != currentGeneration) return;
        failed.retainAll(powered);
        if (signals != null) {
            heart.wireless().publishAddonModuleSignals(signals);
            signalOwner = heart;
        } else {
            clearSignals();
        }
    }

    void clear() {
        generation++;
        candidates = null;
        stopAll();
    }

    private void stopAll() {
        var previous = List.copyOf(active.values());
        active.clear();
        failed.clear();
        clearSignals();
        previous.forEach(AddonModuleRuntime::stop);
    }

    private void clearSignals() {
        if (signalOwner == null) return;
        signalOwner.wireless().clearAddonModuleSignals();
        signalOwner = null;
    }

    private static void stop(Active instance) {
        if (instance == null) return;
        instance.context().closeOutputs();
        try {
            instance.behavior().onStop(instance.context());
        } catch (RuntimeException | LinkageError exception) {
            LogUtils.getLogger().error("Stopping addon module {} failed", instance.context().moduleId(), exception);
        }
    }
}
