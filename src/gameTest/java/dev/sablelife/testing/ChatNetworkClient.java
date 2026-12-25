package dev.sablelife.testing;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class ChatNetworkClient {
    private static boolean started, joined;
    private static int ticks;

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("sablelife.chatNetwork")) return;
        var mc=Minecraft.getInstance();
        if (!started && mc.screen!=null && mc.getOverlay()==null) {
            started=true;
            mc.options.pauseOnLostFocus=false;
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            String address="127.0.0.1:25579";
            ConnectScreen.startConnecting(mc.screen,mc,ServerAddress.parseString(address),
                    new ServerData("Chat test",address,ServerData.Type.OTHER),false,null);
        }
        if (mc.player!=null) joined=true;
        if (++ticks>3600 || joined && mc.player==null) mc.stop();
    }

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event) {
        if (!Boolean.getBoolean("sablelife.chatNetwork")) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.getConnection()==null) return;
        String text=event.getMessage().getString();
        if (text.equals("SL_TEST_JOIN")) mc.getConnection().sendChat("Pilot join");
        if (text.equals("SL_TEST_ORDER")) mc.getConnection().sendChat("Pilot，report");
    }
}
