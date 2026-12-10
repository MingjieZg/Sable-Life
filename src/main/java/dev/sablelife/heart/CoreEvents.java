package dev.sablelife.heart;

import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/** Dispatches committed lifecycle notifications without propagating addon failures into core operations. */
final class CoreEvents {
    private CoreEvents() {}

    static void post(Event event, UUID creatureId) {
        try {
            NeoForge.EVENT_BUS.post(event);
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().error("{} listener failed for {}", event.getClass().getSimpleName(), creatureId, failure);
        }
    }
}
