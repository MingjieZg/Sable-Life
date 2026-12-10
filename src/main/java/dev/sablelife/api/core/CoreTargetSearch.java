package dev.sablelife.api.core;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleTargets;
import dev.sablelife.sense.SensorGeometry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static dev.sablelife.api.core.CoreTargetApi.*;

final class CoreTargetSearch {
    static final SearchResult UNAVAILABLE = new SearchResult(Status.UNAVAILABLE, List.of());
    private static final SearchResult LIMIT_REACHED = new SearchResult(Status.LIMIT_REACHED, List.of());
    private static final Map<ServerLevel, SearchTick> SEARCHES = new WeakHashMap<>();

    private static final class SearchTick {
        final long tick;
        final Map<UUID, Map<Query, SearchResult>> results = new HashMap<>();
        boolean searching;

        SearchTick(long tick) {
            this.tick = tick;
        }
    }

    private CoreTargetSearch() {}

    static SearchResult search(ServerLevel level, HeartBlockEntity core, Query query) {
        var tick = currentTick(level);
        if (tick.searching) return UNAVAILABLE;
        var results = tick.results.computeIfAbsent(core.creatureId(), ignored -> new HashMap<>());
        var cached = results.get(query);
        if (cached != null) return cached;
        if (results.size() >= MAX_SEARCHES_PER_TICK) return LIMIT_REACHED;

        // Life target wrappers can synchronously notify addon listeners during construction.
        tick.searching = true;
        try {
            var result = new SearchResult(Status.READY, acquire(level, core, query));
            results.put(query, result);
            return result;
        } finally {
            tick.searching = false;
        }
    }

    private static SearchTick currentTick(ServerLevel level) {
        synchronized (SEARCHES) {
            long tick = level.getGameTime();
            var current = SEARCHES.get(level);
            if (current == null || current.tick != tick) {
                current = new SearchTick(tick);
                SEARCHES.put(level, current);
            }
            return current;
        }
    }

    private static List<Target> acquire(ServerLevel level, HeartBlockEntity core, Query query) {
        var origin = SableBodyProbe.toWorld(level, core.getBlockPos().getCenter());
        double radius = query.radius();
        double radiusSquared = radius * radius;
        var box = new AABB(origin, origin).inflate(radius);
        var positions = new HashMap<LivingEntity, Vec3>();
        var type = query.type();
        var candidates = ModuleTargets.query(level, core.creatureId(), box, entity -> {
            if (entity.isRemoved() || (type != TargetType.ALL && type != typeOf(entity))
                    || !ModuleTargets.matches(entity, 2)) return false;
            var center = entity.getBoundingBox().getCenter();
            var point = entity instanceof ModuleTargets.LifeTarget ? center : SableBodyProbe.toWorld(level, center);
            if (!(origin.distanceToSqr(point) <= radiusSquared)) return false;
            positions.put(entity, point);
            return true;
        }, type != TargetType.LIFE_CORES, type == TargetType.ALL || type == TargetType.LIFE_CORES);
        if (candidates.isEmpty()) return List.of();
        candidates.sort(ModuleTargets.comparator(core, entity -> origin.distanceToSqr(positions.get(entity)))
                .thenComparing(LivingEntity::getUUID));

        var ownBodies = query.requireLineOfSight() && core.isControlCore()
                ? Set.copyOf(SableBodyProbe.inspect(level, core.getBlockPos()).connectedBodies()) : Set.<UUID>of();
        var targets = new ArrayList<Target>(Math.min(query.maxResults(), candidates.size()));
        int count = Math.min(candidates.size(), query.requireLineOfSight() ? MAX_SIGHT_CANDIDATES : query.maxResults());
        for (int index = 0; index < count && targets.size() < query.maxResults(); index++) {
            var entity = candidates.get(index);
            var point = positions.get(entity);
            var targetType = typeOf(entity);
            var id = entity.getUUID();
            if (!query.requireLineOfSight() || SensorGeometry.visibleIfLoaded(level, core.creatureId(), origin,
                    point, targetType == TargetType.LIFE_CORES ? id : null, ownBodies)) {
                targets.add(new Target(id, targetType, point));
            }
        }
        return targets;
    }

    private static TargetType typeOf(LivingEntity entity) {
        if (entity instanceof Player) return TargetType.PLAYERS;
        return entity instanceof ModuleTargets.LifeTarget ? TargetType.LIFE_CORES : TargetType.MOBS;
    }
}
