package dev.sablelife.testing;

import dev.sablelife.boss.*;
import dev.sablelife.heart.HeartSettingsMenu;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.*;
import java.util.Map;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class BossNetworkClient {
    private static boolean started,connected,seen;
    private static int ticks,container=-1,menuAge;
    private static BossPackets.Edit pending,revoked;
    private static int revokeDelay;
    @SubscribeEvent public static void multiplayer(ClientTickEvent.Post event) throws Exception {
        String role=System.getProperty("sablelife.bossRole");
        if(role==null)return;
        var mc=Minecraft.getInstance();
        if(!started && mc.screen!=null && mc.getOverlay()==null) {
            started=true;
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            String address="127.0.0.1:25489";
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(mc.screen,mc,
                    net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address),
                    new net.minecraft.client.multiplayer.ServerData("Boss networking",address,
                            net.minecraft.client.multiplayer.ServerData.Type.OTHER),false,null);
        }
        if(++ticks>4500 || connected && mc.player==null) {mc.stop();return;}
        if(mc.player==null) return;
        connected=true;
        var menu=mc.player.containerMenu;
        boolean b=role.equals("B");
        var f=dev.sablelife.client.BossOverlayClient.class.getDeclaredField("VIEWS");
        f.setAccessible(true);
        var views=(Map<?,?>)f.get(null);
        if(!views.isEmpty() && !seen) {
            if(views.size()!=1)throw new AssertionError("Unexpected duplicate");
            seen=true;
            System.out.println("BOSS_NET "+role+" custom event received");
        }
        if(seen && views.isEmpty()) {
            seen=false;
            System.out.println("BOSS_NET "+role+" view removed");
        }
        if(revoked!=null && --revokeDelay==0){
            PacketDistributor.sendToServer(revoked);
            System.out.println("BOSS_NET revoked menu submitted");
            revoked=null;
        }
        if(!(menu instanceof HeartSettingsMenu settings))return;
        var data=settings.snapshot();
        if(!data.hasUUID("BossRevision"))return;
        if(container!=menu.containerId){
            container=menu.containerId;menuAge=0;
            pending=new BossPackets.Edit(container,data.getUUID("BossRevision"),
                    BossDesign.decode(Files.readString(Path.of("copper.json"))).encode());
        }
        menuAge++;
        if(menuAge==1 && !b) {
            PacketDistributor.sendToServer(new BossPackets.Edit(container,pending.revision(),"{}"));
            System.out.println("BOSS_NET invalid submitted");
        }
        if(b && !data.getBoolean("SurvivalCore") && menuAge==1){
            revoked=pending;
            revokeDelay=35;
        }
        if(menuAge==(b?1:75) && (!b || data.getBoolean("SurvivalCore"))){
            PacketDistributor.sendToServer(pending);
            System.out.println("BOSS_NET "+role+" submitted survival="+data.getBoolean("SurvivalCore"));
        }
        if(!b && menuAge==100){
            PacketDistributor.sendToServer(new BossPackets.Edit(container,pending.revision(),BossDesign.vanilla(0).encode()));
            System.out.println("BOSS_NET stale sent");
        }
    }
}
