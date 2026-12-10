package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.Nullable;

/** Server game-bus notification after an assembled core becomes alive and takes ownership of its body. */
public final class CoreActivatedEvent extends Event {
    private final ServerLevel level;
    private final UUID creatureId;
    private final Core coreType;
    private final Vec3 position;
    private final @Nullable UUID playerId;

    public CoreActivatedEvent(ServerLevel level, UUID creatureId, Core coreType, Vec3 position,
                              @Nullable UUID playerId) {
        this.level = level;
        this.creatureId = creatureId;
        this.coreType = coreType;
        this.position = position;
        this.playerId = playerId;
    }

    public ServerLevel level() { return level; }
    public UUID creatureId() { return creatureId; }
    public Core coreType() { return coreType; }
    /** The world-space center of the core block. */
    public Vec3 position() { return position; }
    /** The activating player, or null for automatic activation such as a blueprint respawn. */
    public @Nullable UUID playerId() { return playerId; }
}
