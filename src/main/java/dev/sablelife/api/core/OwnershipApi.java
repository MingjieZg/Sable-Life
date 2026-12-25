package dev.sablelife.api.core;

import dev.sablelife.heart.OwnershipService;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Server-thread access to a loaded core's permanent follow/protection relation.
 * Requests require an actual online editor. Identifiers and reasons confer no authority.
 * Addons cannot change faction membership through this API.
 */
public final class OwnershipApi {
    private OwnershipApi() {}

    /** Null indicates an unavailable core. An unowned loaded core returns OwnerIdentity.EMPTY. */
    public static @Nullable OwnerIdentity getOwner(ServerLevel level, UUID creatureId) {
        var core = CoreStatusApi.loadedCore(level, creatureId);
        return core == null ? null : core.relations().owner();
    }

    /** Pass a snapshot from getOwner. Replacing a previous owner requires explicit opt-in. */
    public static OwnershipResult trySetOwner(ServerLevel level, UUID creatureId, OwnerIdentity expected,
                                              ServerPlayer editor, ServerPlayer candidate, boolean overwrite,
                                              ResourceLocation reason) {
        return OwnershipService.tryAddon(CoreStatusApi.loadedCore(level, creatureId), expected,
                editor, candidate, false, overwrite, reason);
    }

    /** An explicit clear still requires both an authorized editor and an exact previous identity. */
    public static OwnershipResult tryClearOwner(ServerLevel level, UUID creatureId, OwnerIdentity expected,
                                                ServerPlayer editor, ResourceLocation reason) {
        return OwnershipService.tryAddon(CoreStatusApi.loadedCore(level, creatureId), expected,
                editor, null, true, true, reason);
    }
}
