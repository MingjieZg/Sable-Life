package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.ownership.BodyOwnership;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Temporary order for the core's movement, steering and opted-in attacks. */
public final class CommandTarget {
    public static final int TARGET_ALIGNMENT = 1;
    public static final int AUTO_FACING = 2;
    public static final int LINEAR_MOVEMENT = 4;
    public static final int WEAPON_TARGETING = 8;
    // Keep 16 unused: opcode 20 was reserved in the original two-byte settings packet.
    public static final int TARGET_SENSOR = 32;
    // Orders and wands without an explicit mask keep their original steering defaults.
    public static final int ALL_MODULES = TARGET_ALIGNMENT | AUTO_FACING | LINEAR_MOVEMENT;
    public static final int SUPPORTED_MODULES = ALL_MODULES | WEAPON_TARGETING | TARGET_SENSOR;

    // The last input is retained for callers displaying the most recent command.
    private Order target;
    private Order waypoint;
    private boolean waypointLast;

    public UUID sensorTarget(ServerLevel level) {
        return targetId(level, TARGET_SENSOR);
    }

    private HeartBlockEntity overrideCore;
    private UUID overridePlayer;

    public record Aim(Vec3 point, String name) {}

    public record Order(LivingEntity entity, BlockPos destination, UUID lifeId, long expires, int enabledModulesMask) {
        public Order(LivingEntity entity, BlockPos destination, UUID lifeId, long expires) {
            this(entity, destination, lifeId, expires, ALL_MODULES);
        }

        public Order(LivingEntity entity, BlockPos destination, long expires) {
            this(entity, destination, null, expires);
        }

        public Aim resolve(ServerLevel level, boolean includeCreative) {
            if (destination != null) {
                if (!level.hasChunkAt(destination)) return null;
                return new Aim(destination.getCenter(), destination.toShortString());
            }
            if (lifeId != null) {
                var target = activeLife(level, lifeId);
                if (target == null) return null;
                var point = SableBodyProbe.toWorld(level, target.getBlockPos().getCenter());
                return new Aim(point, target.displayName().getString());
            }
            if (entity == null || entity.level() != level || !entity.isAlive() || entity.isSpectator()
                    || entity instanceof Player player && player.isCreative() && !includeCreative) return null;
            var point = SableBodyProbe.toWorld(level, entity.getBoundingBox().getCenter());
            return new Aim(point, entity.getName().getString());
        }
    }

    private static HeartBlockEntity activeLife(ServerLevel level, UUID lifeId) {
        var target = BodyOwnership.get(level).loadedHeart(level, lifeId);
        return target != null && target.health().state() == HeartState.ALIVE ? target : null;
    }

    public void entity(LivingEntity target, long expires) {
        entity(target, expires, ALL_MODULES);
    }

    public void entity(LivingEntity target, long expires, int enabledModulesMask) {
        setTarget(new Order(target, null, null, expires, enabledModulesMask));
    }

    public void destination(BlockPos point, long expires) {
        destination(point, expires, ALL_MODULES);
    }

    public void destination(BlockPos point, long expires, int enabledModulesMask) {
        waypoint = new Order(null, point.immutable(), null, expires, enabledModulesMask & ALL_MODULES);
        waypointLast = true;
    }

    private void setTarget(Order next) {
        target = next;
        overrideCore = null;
        overridePlayer = null;
        waypointLast = false;
    }

    public void life(UUID target, long expires) {
        life(target, expires, ALL_MODULES);
    }

    public void life(UUID target, long expires, int enabledModulesMask) {
        setTarget(new Order(null, null, target, expires, enabledModulesMask));
    }

    /** Binds an entity-only order to the current override operator. */
    public void limitToOverride(HeartBlockEntity core, UUID player) {
        overrideCore = core;
        overridePlayer = player;
    }

    public Order current(ServerLevel level) {
        expireWaypoint(level);
        if (target != null && !valid(level, target)) setTarget(null);
        return waypointLast && waypoint != null || target == null ? waypoint : target;
    }

    private void expireWaypoint(ServerLevel level) {
        if (waypoint != null && waypoint.expires() <= level.getGameTime()) waypoint = null;
    }

    private boolean valid(ServerLevel level, Order order) {
        if (order.expires() <= level.getGameTime()
                || order.entity() != null && (order.entity().level() != level
                    || order.entity().isDeadOrDying() || order.entity().isRemoved())) return false;
        var targetCore = order.lifeId() == null ? null : activeLife(level, order.lifeId());
        if (order.lifeId() != null && targetCore == null) return false;
        if (overrideCore == null) return true;
        var lease = CoreOverride.active(overrideCore);
        if (lease == null || !lease.player().equals(overridePlayer)) return false;
        if (targetCore != null) return !CoreRelations.allies(overrideCore, targetCore);
        return order.entity() != null && CoreRelations.targetAllowed(level, overrideCore.creatureId(), order.entity());
    }

    public Order current(ServerLevel level, int moduleMask) {
        expireWaypoint(level);
        if (waypoint != null && (waypoint.enabledModulesMask() & moduleMask) != 0) return waypoint;
        if (target == null || (target.enabledModulesMask() & moduleMask) == 0) return null;
        if (!valid(level, target)) setTarget(null);
        return target;
    }

    Order movementDestination(ServerLevel level) {
        expireWaypoint(level);
        return waypoint != null && (waypoint.enabledModulesMask() & LINEAR_MOVEMENT) != 0 ? waypoint : null;
    }

    private UUID targetId(ServerLevel level, int mask) {
        var active = current(level, mask);
        if (active == null) return null;
        return active.entity() == null ? active.lifeId() : active.entity().getUUID();
    }

    public UUID weaponTarget(ServerLevel level) {
        return targetId(level, WEAPON_TARGETING);
    }

    public void clear() {
        setTarget(null);
        waypoint = null;
    }
}
