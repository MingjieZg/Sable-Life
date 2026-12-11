package dev.sablelife.module;

import java.util.Map;
import java.util.HashMap;

/** Independent producers share channels without erasing each other's signals. */
public final class ProgramSignals {
    private final Map<String, Map<Integer, Integer>> sources = new HashMap<>();
    public void set(String source, Map<Integer, Integer> values) {
        if (values.isEmpty()) sources.remove(source); else sources.put(source, Map.copyOf(values));
    }
    /** Invalidating one channel must not erase another channel from the same producer. */
    public void removeChannel(int channel) {
        var iterator = sources.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!entry.getValue().containsKey(channel)) continue;
            var remaining = new HashMap<>(entry.getValue());
            remaining.remove(channel);
            if (remaining.isEmpty()) iterator.remove(); else entry.setValue(Map.copyOf(remaining));
        }
    }
    public Map<Integer, Integer> combined() {
        var result = new HashMap<Integer, Integer>();
        sources.values().forEach(values -> values.forEach((channel, power) -> result.merge(channel, power, Math::max)));
        return Map.copyOf(result);
    }
    public void clear() { sources.clear(); }
}
