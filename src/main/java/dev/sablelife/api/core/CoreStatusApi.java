package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.LoadedCoreIndex;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Read-only status of a loaded core on the logical server thread. */
public final class CoreStatusApi {
    public enum State { DORMANT, ALIVE, DYING, DEAD, CONTROL }

    /** Redstone Cores report CONTROL with zero health and zero maximum health. */
    public record Snapshot(UUID creatureId, Core coreType, State state, float health, float maxHealth,
                           boolean operational, Vec3 position, @Nullable UUID factionId) {}

    private CoreStatusApi() {}

    /** Returns the current snapshot, or null if the core is unavailable. The position is in world coordinates. */
    public static @Nullable Snapshot read(ServerLevel level, UUID creatureId) {
        var core = loadedCore(level, creatureId);
        if (core == null) return null;
        var health = core.health();
        boolean control = core.isControlCore();
        var type = control ? Core.REDSTONE : core.isSurvivalCore() ? Core.SURVIVAL : Core.HEART;
        var state = control ? State.CONTROL : switch (health.state()) {
            case DORMANT -> State.DORMANT;
            case ALIVE -> State.ALIVE;
            case DYING -> State.DYING;
            case DEAD -> State.DEAD;
        };
        return new Snapshot(creatureId, type, state, control ? 0 : health.current(),
                control ? 0 : health.maximum(), core.operational(),
                SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()), CoreRelations.effectiveFaction(core));
    }

    static @Nullable HeartBlockEntity loadedCore(@Nullable ServerLevel level, @Nullable UUID creatureId) {
        if (level == null || creatureId == null || !level.getServer().isSameThread()) return null;
        return LoadedCoreIndex.findLoaded(level, creatureId);
    }
}
