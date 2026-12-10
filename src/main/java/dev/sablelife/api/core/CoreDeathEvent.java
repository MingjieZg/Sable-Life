package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;

/**
 * Posted on the NeoForge game bus on the server thread after a living core takes lethal damage.
 * This notification includes lethal health adjustments and forced deaths. It fires once per death,
 * before any delayed body removal, and also covers Survival Heart Cores that return to dormancy.
 */
public final class CoreDeathEvent extends Event {
    private final ServerLevel level;
    private final UUID creatureId;
    private final Core coreType;
    private final Vec3 position;

    public CoreDeathEvent(ServerLevel level, UUID creatureId, Core coreType, Vec3 position) {
        this.level = level;
        this.creatureId = creatureId;
        this.coreType = coreType;
        this.position = position;
    }

    public ServerLevel level() {
        return level;
    }

    /** The identity of the creature that died, captured before any reset. */
    public UUID creatureId() {
        return creatureId;
    }

    public Core coreType() {
        return coreType;
    }

    /** The world-space center of the core block at the time of death. */
    public Vec3 position() {
        return position;
    }
}
