package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;

/** Server game-bus notification after a new Override lease has taken effect. */
public final class CoreOverrideSucceededEvent extends Event {
    private final ServerLevel level;
    private final UUID creatureId;
    private final Core coreType;
    private final Vec3 position;
    private final UUID playerId;
    private final long expiresAt;

    public CoreOverrideSucceededEvent(ServerLevel level, UUID creatureId, Core coreType, Vec3 position,
                                      UUID playerId, long expiresAt) {
        this.level = level;
        this.creatureId = creatureId;
        this.coreType = coreType;
        this.position = position;
        this.playerId = playerId;
        this.expiresAt = expiresAt;
    }

    public ServerLevel level() { return level; }
    public UUID creatureId() { return creatureId; }
    public Core coreType() { return coreType; }
    /** The world-space center of the core block. */
    public Vec3 position() { return position; }
    public UUID playerId() { return playerId; }
    /** Lease expiry in game ticks on the server overworld's clock. */
    public long expiresAt() { return expiresAt; }
}
