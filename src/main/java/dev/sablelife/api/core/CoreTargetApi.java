package dev.sablelife.api.core;

import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.HeartState;
import dev.sablelife.module.ModuleTargets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Server-side core target observations, eligibility checks, and bounded active search. */
public final class CoreTargetApi {
    public static final int MAX_SEARCH_RADIUS = 64;
    public static final int MAX_SEARCH_RESULTS = 32;
    public static final int MAX_SEARCHES_PER_TICK = 4;
    public static final int MAX_SIGHT_CANDIDATES = 64;

    /** A remembered point can remain available after a tracked target moves out of sight. */
    public record SensorTarget(UUID id, Vec3 point, boolean visible) {}

    /** ALL includes players, mobs, and living cores. Returned targets use their concrete category. */
    public enum TargetType { PLAYERS, MOBS, ALL, LIFE_CORES }

    /** Radius is measured in world blocks from the source core to the target's bounding-box center. */
    public record Query(double radius, TargetType type, int maxResults, boolean requireLineOfSight) {
        public Query {
            Objects.requireNonNull(type, "type");
            if (!(radius > 0 && radius <= MAX_SEARCH_RADIUS)) {
                throw new IllegalArgumentException("Radius must be greater than 0 and at most " + MAX_SEARCH_RADIUS);
            }
            if (maxResults < 1 || maxResults > MAX_SEARCH_RESULTS) {
                throw new IllegalArgumentException("Result count must be between 1 and " + MAX_SEARCH_RESULTS);
            }
        }
    }

    public enum Status { READY, UNAVAILABLE, LIMIT_REACHED }

    /** An entity UUID or a creature UUID with its sampled center in world space. */
    public record Target(UUID id, TargetType type, Vec3 position) {}

    public record SearchResult(Status status, List<Target> targets) {
        public SearchResult {
            Objects.requireNonNull(status, "status");
            targets = List.copyOf(targets);
        }
    }

    private CoreTargetApi() {}

    /**
     * Searches the supplied level on its server thread using the loaded, operational source core's
     * acquisition rules and priorities. Results of identical queries are snapshots shared for that tick.
     * The fifth distinct query for a source in one tick returns LIMIT_REACHED. UNAVAILABLE means
     * the source or call context cannot be used, including callbacks made during another search
     * in the same level. A READY result can be empty.
     * When line of sight is required, at most MAX_SIGHT_CANDIDATES ranked candidates are checked.
     * Sight through unloaded terrain is excluded. No sensor tracking or source settings are changed.
     */
    public static SearchResult search(ServerLevel level, UUID sourceCore, Query query) {
        var core = CoreStatusApi.loadedCore(level, sourceCore);
        if (core == null || query == null || !core.operational()) return CoreTargetSearch.UNAVAILABLE;
        return CoreTargetSearch.search(level, core, query);
    }

    /** Reads a selection already sampled by the specified Target Sensor in the current tick. */
    public static @Nullable SensorTarget sensorTarget(ServerLevel level, UUID coreId, UUID sensorId) {
        var core = CoreStatusApi.loadedCore(level, coreId);
        if (core == null || sensorId == null) return null;
        var sample = core.modules().events().cachedSensorAim(core, sensorId);
        if (sample == null) return null;
        var target = level.getEntity(sample.id());
        if (target instanceof LivingEntity living) {
            if (living.isRemoved() || !living.isAlive() || living.isSpectator()) return null;
        } else {
            var targetCore = CoreStatusApi.loadedCore(level, sample.id());
            if (targetCore == null || targetCore.health().state() != HeartState.ALIVE) return null;
        }
        return new SensorTarget(sample.id(), sample.point(), sample.visible());
    }

    /** Checks effective Sable Life factions for two loaded cores, including an active override. */
    public static boolean alliedCores(ServerLevel level, UUID firstId, UUID secondId) {
        var first = CoreStatusApi.loadedCore(level, firstId);
        var second = CoreStatusApi.loadedCore(level, secondId);
        return first != null && second != null && (first == second || CoreRelations.allies(first, second));
    }

    /** Applies the shared core target eligibility rules to a known creature ID, before range and sight. */
    public static boolean canTargetCore(ServerLevel level, UUID sourceId, UUID targetId) {
        var source = CoreStatusApi.loadedCore(level, sourceId);
        var target = CoreStatusApi.loadedCore(level, targetId);
        return source != null && target != null && source != target && target.health().state() == HeartState.ALIVE
                && !CoreRelations.allies(source, target);
    }

    /** Applies shared type and relation rules to a loaded entity, before range, sight and module filters. */
    public static boolean canTargetEntity(ServerLevel level, UUID sourceId, UUID entityId) {
        var source = CoreStatusApi.loadedCore(level, sourceId);
        return source != null && entityId != null && level.getEntity(entityId) instanceof LivingEntity target
                && !target.isRemoved() && ModuleTargets.matches(target, 2)
                && CoreRelations.targetAllowed(level, sourceId, target);
    }
}
