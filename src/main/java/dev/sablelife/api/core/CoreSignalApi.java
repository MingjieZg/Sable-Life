package dev.sablelife.api.core;

import dev.sablelife.ownership.LoadedCoreIndex;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Server-thread access to Sequence / internal wireless channels on an already loaded core. */
public final class CoreSignalApi {
    public static final int MAX_PULSE_TICKS = 12_000;

    private CoreSignalApi() {}

    /**
     * Reads the channel using its one-based number shown in the Wireless Channel panel.
     * Returns 0 if it has no signal or the core or channel is unavailable.
     */
    public static int read(ServerLevel level, UUID creatureId, int channel) {
        if (level == null || creatureId == null || !level.getServer().isSameThread()) return 0;
        var core = LoadedCoreIndex.findLoaded(level, creatureId);
        return core == null ? 0 : core.wireless().addonInternalStrength(channel);
    }

    /**
     * Queues a contribution to the recipient's Sequence / internal channel for the specified
     * number of recipient ticks. Use an addon-owned source ID to identify the producer.
     * Overlapping contributions use the strongest signal and do not insert a falling edge.
     * Returns false for an unavailable recipient, channel, or invalid request.
     */
    public static boolean pulse(ServerLevel level, UUID creatureId, ResourceLocation sourceId,
                                int channel, int strength, int ticks) {
        if (level == null || creatureId == null || sourceId == null || !level.getServer().isSameThread()
                || strength < 1 || strength > 15 || ticks < 1 || ticks > MAX_PULSE_TICKS) return false;
        var core = LoadedCoreIndex.findLoaded(level, creatureId);
        return core != null && core.wireless().queueAddonPulse(sourceId, channel, strength, ticks);
    }
}
