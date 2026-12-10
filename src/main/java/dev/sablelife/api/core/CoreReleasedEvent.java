package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;

/** Server game-bus notification after a player explicitly returns a living core to dormancy. */
public final class CoreReleasedEvent extends Event {
    private final ServerLevel level;
    private final UUID creatureId;
    private final Core coreType;
    private final Vec3 position;
    private final UUID playerId;
    private final UUID newCreatureId;

    public CoreReleasedEvent(ServerLevel level, UUID creatureId, Core coreType, Vec3 position,
                             UUID playerId, UUID newCreatureId) {
        this.level = level;
        this.creatureId = creatureId;
        this.coreType = coreType;
        this.position = position;
        this.playerId = playerId;
        this.newCreatureId = newCreatureId;
    }

    public ServerLevel level() { return level; }
    /** The creature ID before release. */
    public UUID creatureId() { return creatureId; }
    public Core coreType() { return coreType; }
    /** The world-space center of the core block at release. */
    public Vec3 position() { return position; }
    public UUID playerId() { return playerId; }
    /** The replacement identity of the dormant core. */
    public UUID newCreatureId() { return newCreatureId; }
}
