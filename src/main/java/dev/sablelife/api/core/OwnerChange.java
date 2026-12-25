package dev.sablelife.api.core;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Server-thread snapshot. A missing initiator represents an automated module action. */
public record OwnerChange(ServerLevel level, UUID creatureId, OwnerIdentity previous, OwnerIdentity next,
                          @Nullable UUID previousFaction, @Nullable UUID nextFaction,
                          @Nullable UUID initiator, @Nullable UUID moduleId,
                          Source source, ResourceLocation reason) {
    public enum Source { MANUAL, ADDON, CHAT, INTERACTION, NEAREST, DAMAGE, SPECIFIED, CLEAR }
}
