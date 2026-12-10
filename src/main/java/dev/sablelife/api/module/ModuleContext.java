package dev.sablelife.api.module;

import dev.sablelife.api.core.CoreStatusApi;
import dev.sablelife.api.core.CoreTargetApi;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Valid during a module callback. Coordinates are in the world, including Sable transforms. */
public interface ModuleContext {
    ServerLevel level();
    UUID moduleId();
    UUID creatureId();
    Vec3 corePosition();
    List<Mark> marks();

    /** Returns the current value of a declared option, using its unprefixed key. */
    double option(String key);

    /** Reads a registered field on this module's core, using its saved or default value. */
    default double coreSetting(ResourceLocation page, String key) {
        throw new UnsupportedOperationException("This module context does not provide core settings");
    }

    /** Reads the stable selected ID of a registered choice on this module's core. */
    default String coreChoice(ResourceLocation page, String key) {
        throw new UnsupportedOperationException("This module context does not provide core choices");
    }

    /** Reads a status snapshot of this module's core. */
    default @Nullable CoreStatusApi.Snapshot coreStatus() {
        return CoreStatusApi.read(level(), creatureId());
    }

    /** Reads a selection already sampled by the named Target Sensor on this module's core. */
    default @Nullable CoreTargetApi.SensorTarget sensorTarget(UUID sensorModuleId) {
        return CoreTargetApi.sensorTarget(level(), creatureId(), sensorModuleId);
    }

    /** Reads the effective strength of a Sequence / internal channel, numbered from 1 in the UI. */
    default int internalSignal(int channel) { return 0; }

    /**
     * Contributes a strength of 0–15 to a Sequence / internal channel during onStart or onTick.
     * Channels use the displayed 1-based number. Refresh a held signal in each onTick.
     * Contributions become visible on the next core tick, and zero removes this callback's contribution.
     * Returns false if the channel, strength or callback cannot accept the contribution.
     */
    default boolean setInternalSignal(int channel, int strength) { return false; }

    record Mark(Vec3 position, Vec3 normal) {}
}
