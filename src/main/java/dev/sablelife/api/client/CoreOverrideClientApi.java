package dev.sablelife.api.client;

import dev.sablelife.client.OverrideToolClient;
import dev.sablelife.item.OverrideToolItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Read-only client presentation for tools that inherit the native Override interaction. */
@OnlyIn(Dist.CLIENT)
public final class CoreOverrideClientApi {
    /**
     * A server-supplied state with locally interpolated charge progress. The body identifies a Sable
     * structure. The reach flag is a presentation hint and cannot authorize an Override.
     */
    public record View(OverrideToolItem.Phase phase, UUID body, int seconds, int chargeTicks, int elapsedTicks,
                       boolean withinChargeReach, String name) {}

    /**
     * Returns the current visible state on the client main thread, or null when no Override HUD is
     * available. Visibility follows the native held-tool, camera, line-of-sight and range checks.
     * Disabling a tool's default HUD still leaves this snapshot available to its own renderer.
     */
    public static @Nullable View view() {
        return OverrideToolClient.view();
    }

    private CoreOverrideClientApi() {}
}
