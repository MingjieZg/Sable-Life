package dev.sablelife.example;

import com.mojang.logging.LogUtils;
import dev.sablelife.api.core.OwnerChangedEvent;
import dev.sablelife.api.core.OwnershipApi;
import dev.sablelife.api.core.OwnershipResult;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Optional server-side example. No dependence on Sable Life implementation classes. */
@Mod("sablelife_ownership_demo")
public final class OwnershipDemo {
    public OwnershipDemo() {
        try {
            // Older base mods may not expose the API. Avoid linking handlers until it is present.
            var loader = OwnershipDemo.class.getClassLoader();
            var api = Class.forName("dev.sablelife.api.core.OwnershipApi", false, loader);
            var identity = Class.forName("dev.sablelife.api.core.OwnerIdentity", false, loader);
            api.getMethod("trySetOwner", net.minecraft.server.level.ServerLevel.class, java.util.UUID.class,
                    identity, ServerPlayer.class, ServerPlayer.class, boolean.class, ResourceLocation.class);
            api.getMethod("getOwner", net.minecraft.server.level.ServerLevel.class, java.util.UUID.class);
            Handlers.register();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            LogUtils.getLogger().warn("Sable Life Ownership API unavailable. Demo inactive.", unavailable);
        }
    }

    private static final class Handlers {
        private static final ResourceLocation REASON =
                ResourceLocation.fromNamespaceAndPath("sablelife_ownership_demo", "claim");

        static void register() {
            NeoForge.EVENT_BUS.addListener(Handlers::changed);
            NeoForge.EVENT_BUS.addListener(Handlers::commands);
        }

        private static void commands(RegisterCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("ownership_demo")
                    .then(Commands.argument("core", UuidArgument.uuid()).executes(ctx -> {
                        var actor = ctx.getSource().getPlayerOrException();
                        var level = actor.serverLevel();
                        var id = UuidArgument.getUuid(ctx, "core");
                        var expected = OwnershipApi.getOwner(level, id);
                        var result = expected == null ? OwnershipResult.UNAVAILABLE
                                : OwnershipApi.trySetOwner(level, id, expected, actor, actor, false, REASON);
                        if (!result.success()) {
                            ctx.getSource().sendFailure(Component.translatableWithFallback(
                                    "ownership_demo.denied", "Could not claim core (%s)", result.name()));
                            return 0;
                        }
                        return 1;
                    })));
        }

        private static void changed(OwnerChangedEvent event) {
            var change = event.change();
            if (!REASON.equals(change.reason()) || change.initiator() == null) return;
            var actor = change.level().getServer().getPlayerList().getPlayer(change.initiator());
            if (actor != null) actor.sendSystemMessage(Component.translatableWithFallback(
                    "ownership_demo.changed", "You are now this core's owner."));
        }
    }
}
