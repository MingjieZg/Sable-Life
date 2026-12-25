package dev.sablelife.mixin;

import dev.sablelife.module.ChatControl;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ordinary player chat only. NeoForge cancellation and asynchronous filtering precede this method. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ChatBroadcastMixin {
    @Shadow public ServerPlayer player;

    @Inject(method="broadcastChatMessage", at=@At("RETURN"))
    private void sablelife$delivered(PlayerChatMessage message, CallbackInfo ci) {
        if (message.sender().equals(player.getUUID()) && message.filterMask().isEmpty())
            ChatControl.chat(player, message.decoratedContent().getString());
    }
}
