package dev.sablelife.api.moveset;

import dev.sablelife.api.module.ModuleDefinition.Core;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Registers optional per-move conditions. Register the same definitions on both physical sides during addon initialization. */
public final class MoveSetConditionRegistry {
    public static final int MAX_ID_LENGTH = 64;
    private static final ConcurrentSkipListMap<ResourceLocation, Definition> CONDITIONS = new ConcurrentSkipListMap<>();

    /** The callback runs during move selection on the logical server thread. Keep it fast and free of side effects. */
    public record Definition(ResourceLocation id, String titleKey, String helpKey, Set<Core> cores,
                             Predicate<Context> test) {
        public Definition {
            Objects.requireNonNull(id);
            Objects.requireNonNull(titleKey);
            Objects.requireNonNull(helpKey);
            cores = Set.copyOf(cores);
            Objects.requireNonNull(test);
            if (id.toString().length() > MAX_ID_LENGTH || titleKey.isBlank() || cores.isEmpty())
                throw new IllegalArgumentException("Invalid move condition definition: " + id);
        }
    }

    /** Use the creature ID with the existing core query APIs to read the current game state. */
    public record Context(ServerLevel level, UUID creatureId, Core coreType, UUID moveSetId, UUID moveId) {}

    public static void register(Definition condition) {
        Objects.requireNonNull(condition);
        if (CONDITIONS.putIfAbsent(condition.id(), condition) != null)
            throw new IllegalArgumentException("Move condition already registered: " + condition.id());
    }

    public static @Nullable Definition find(ResourceLocation id) {
        return CONDITIONS.get(id);
    }

    public static List<Definition> conditions(Core core) {
        return CONDITIONS.values().stream().filter(condition -> condition.cores().contains(core)).toList();
    }

    private MoveSetConditionRegistry() {}
}
