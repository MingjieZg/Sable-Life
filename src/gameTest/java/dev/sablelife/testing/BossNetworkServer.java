package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleArena;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid="sablelife_tests")
public final class BossNetworkServer {
    private static int age,t;
    private static HeartBlockEntity ordinary,survival;
    private static void verify(boolean success,String label) {
        if(!success)throw new AssertionError(label);
        System.out.println("BOSS_NET "+label);
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if(!"multi".equals(System.getProperty("sablelife.bossServer")))return;
        if(++age>6000)throw new AssertionError("Network timeout "+t);
        var server=event.getServer();
        var world=server.overworld();
        var a=server.getPlayerList().getPlayerByName("BossCheckA");
        var b=server.getPlayerList().getPlayerByName("BossCheckB");
        if(a==null || b==null)return;
        if(++t==1) {
            world.setChunkForced(0,0,true);
            ordinary=ReleaseNetworkServer.make(world,new BlockPos(5,99,5),false);
            survival=ReleaseNetworkServer.make(world,new BlockPos(12,99,5),true);
            for(var p:java.util.List.of(a,b)){
                p.setGameMode(GameType.CREATIVE);
                p.connection.teleport(6,102,6,0,0);
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
            }
        }
        if(t==100) {
            ordinary=(HeartBlockEntity)world.getBlockEntity(ordinary.getBlockPos());
            survival=(HeartBlockEntity)world.getBlockEntity(survival.getBlockPos());
            ordinary.editCore(a,"bossbar",1,"");
            ordinary.tryActivate(a);
            ordinary.openSettings(a,1);
            ordinary.openSettings(b,1);
        }
        if(t==120)b.setGameMode(GameType.SPECTATOR);
        if(t==155){
            verify(!ordinary.copyConfiguration().contains("BossAppearance"),"spectator and invalid data rejected");
            b.setGameMode(GameType.CREATIVE);
            b.getAbilities().flying=true;
            b.onUpdateAbilities();
        }
        if(t==245){
            verify(ordinary.copyConfiguration().getString("BossAppearance").contains("copper:jade"),"custom edit and replay rejection");
            a.closeContainer();
            b.closeContainer();
            b.setGameMode(GameType.SURVIVAL);
            var at=ModuleArena.corePosition(survival);
            b.connection.teleport(at.x,at.y+2,at.z,0,0);
            survival.openSettings(b,1);
        }
        if(t==330) {
            verify(survival.copyConfiguration().getString("BossAppearance").contains("copper:jade"),"ordinary survival player copied across cores");
            b.closeContainer();
            ordinary.editCore(a,"bossbar",0,"");
        }
        if(t==400)server.halt(false);
    }
}
