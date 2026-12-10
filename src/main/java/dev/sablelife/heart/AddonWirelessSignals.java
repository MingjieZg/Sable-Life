package dev.sablelife.heart;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Runtime-only producers sampled at the start of each receiving core tick. Keys use channel indices. */
final class AddonWirelessSignals {
    private record Pulse(ResourceLocation source, int channel, int strength) {}

    private final Map<Pulse, Integer> pendingPulses = new HashMap<>();
    private final Map<Pulse, Long> pulses = new HashMap<>();
    private Map<UUID, Map<Integer, Integer>> modules = Map.of();
    private @Nullable Map<UUID, Map<Integer, Integer>> pendingModules;
    private Map<Integer, Integer> strengths = Map.of();
    private long tick;

    void pulse(ResourceLocation source, int channel, int strength, int ticks) {
        pendingPulses.merge(new Pulse(source, channel, strength), ticks, Math::max);
    }

    void stageModuleSignals(Map<UUID, Map<Integer, Integer>> outputs) {
        pendingModules = outputs.equals(modules) ? null : Map.copyOf(outputs);
    }

    void tick() {
        tick++;
        boolean changed = pulses.values().removeIf(end -> end <= tick);
        if (!pendingPulses.isEmpty()) {
            pendingPulses.forEach((pulse, ticks) -> pulses.merge(pulse, tick + ticks, Math::max));
            pendingPulses.clear();
            changed = true;
        }
        if (pendingModules != null) {
            modules = pendingModules;
            pendingModules = null;
            changed = true;
        }
        if (changed) rebuild();
    }

    int strength(int channel) {
        return strengths.getOrDefault(channel, 0);
    }

    void addContributions(int channel, Map<UUID, Integer> result) {
        if (modules.isEmpty() || !strengths.containsKey(channel)) return;
        modules.forEach((id, signals) -> {
            int strength = signals.getOrDefault(channel, 0);
            if (strength > 0) result.merge(id, strength, Math::max);
        });
    }

    void clearModuleSignals() {
        pendingModules = null;
        if (modules.isEmpty()) return;
        modules = Map.of();
        rebuild();
    }

    void removeChannel(int channel) {
        pendingPulses.keySet().removeIf(pulse -> pulse.channel() == channel);
        pulses.keySet().removeIf(pulse -> pulse.channel() == channel);
        modules = withoutChannel(modules, channel);
        if (pendingModules != null) pendingModules = withoutChannel(pendingModules, channel);
        rebuild();
    }

    boolean empty() {
        return pendingPulses.isEmpty() && pulses.isEmpty() && modules.isEmpty()
                && (pendingModules == null || pendingModules.isEmpty());
    }

    private void rebuild() {
        if (pulses.isEmpty() && modules.isEmpty()) {
            strengths = Map.of();
            return;
        }
        var next = new HashMap<Integer, Integer>();
        for (var pulse : pulses.keySet()) next.merge(pulse.channel(), pulse.strength(), Math::max);
        modules.values().forEach(values -> values.forEach((channel, strength) ->
                next.merge(channel, strength, Math::max)));
        strengths = next;
    }

    private static Map<UUID, Map<Integer, Integer>> withoutChannel(
            Map<UUID, Map<Integer, Integer>> outputs, int channel) {
        if (outputs.values().stream().noneMatch(values -> values.containsKey(channel))) return outputs;
        var remaining = new HashMap<UUID, Map<Integer, Integer>>();
        outputs.forEach((id, values) -> {
            if (!values.containsKey(channel)) {
                remaining.put(id, values);
            } else if (values.size() > 1) {
                var next = new HashMap<>(values);
                next.remove(channel);
                remaining.put(id, Map.copyOf(next));
            }
        });
        return Map.copyOf(remaining);
    }
}
