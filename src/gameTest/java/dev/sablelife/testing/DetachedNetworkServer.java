package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Isolated localhost check, with two actual clients and a second server start. */
@EventBusSubscriber(modid="sablelife_tests")
public final class DetachedNetworkServer {
    private static HeartBlockEntity standard,survival;
    private static int age,ready;
    private static boolean finished;
    private static final Path SAVE=Path.of("detachment-check.txt");

    private static void check(boolean ok,String message) {
        if(!ok) throw new IllegalStateException(message);
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if(!Boolean.getBoolean("sablelife.detachNetServer") || finished) return;
        var server=event.getServer();
        var world=server.overworld();
        try {
            check(++age<5200,"Timeout at "+ready);
            if(ready==0 && Files.exists(SAVE)) {
                if(age<150) return;
                var pos=BlockPos.of(Long.parseLong(Files.readString(SAVE)));
                if(!(world.getBlockEntity(pos) instanceof HeartBlockEntity loaded)) return;
                var cut=loaded.modules().all().getFirst();
                check(loaded.limbCleanup().mode()==2 && cut.value("partBreakRelease")==1
                        && cut.anchors().size()==1,"Server restart lost settings");
                System.out.println("DETACH_NET restart passed");
                finished=true;
                server.halt(false);
                return;
            }
            var clients=server.getPlayerList().getPlayers();
            if(clients.size()!=2) return;
            if(++ready==80) {
                for(var p:clients) {
                    check(p.getGameProfile().getName().startsWith("DetachTest")
                            && !(p instanceof net.neoforged.neoforge.common.util.FakePlayer),"Wrong client");
                    p.setGameMode(GameType.CREATIVE);
                }
                world.setChunkForced(0,0,true);
                standard=ReleaseNetworkServer.make(world,new BlockPos(4,100,4),false);
                survival=ReleaseNetworkServer.make(world,new BlockPos(12,100,4),true);
            }
            if(ready==130) {
                standard=(HeartBlockEntity)world.getBlockEntity(standard.getBlockPos());
                survival=(HeartBlockEntity)world.getBlockEntity(survival.getBlockPos());
                for(var heart:java.util.List.of(standard,survival)) {
                    var cut=heart.modules().add("part_break");
                    cut.anchors(java.util.List.of(ModuleAnchor.create(heart,heart.getBlockPos().east(),Direction.UP)));
                    cut.edit("partBreakMode",1,"");
                    heart.modules().changed();
                    heart.setChanged();
                }
                for(var p:clients) {
                    var at=ModuleArena.corePosition(standard);
                    p.connection.teleport(at.x,at.y+1,at.z,0,0);
                    p.getAbilities().flying=true;
                    p.onUpdateAbilities();
                    standard.openSettings(p,6);
                    if(p.getGameProfile().getName().endsWith("B")) p.setGameMode(GameType.SPECTATOR);
                }
                System.out.println("DETACH_NET both connected");
            }
            if(ready==198) check(standard.limbCleanup().mode()==1,"Spectator edited core");
            if(ready==270) {
                check(standard.limbCleanup().mode()==2,"Global setting not received");
                System.out.println("DETACH_NET core edit and spectator denial passed");
                for(var p:clients) {
                    p.setGameMode(GameType.CREATIVE);
                    standard.openDashboard(p);
                }
            }
            if(ready==420) {
                check(standard.modules().all().getFirst().value("partBreakRelease")==1,"Missing edit or stale override");
                System.out.println("DETACH_NET module edit and stale denial passed");
                for(var p:clients) {
                    p.closeContainer();
                    if(p.getGameProfile().getName().endsWith("B")) p.setGameMode(GameType.SURVIVAL);
                    var at=ModuleArena.corePosition(survival);
                    p.connection.teleport(at.x,at.y+1,at.z,0,0);
                    survival.openDashboard(p);
                }
            }
            if(ready==565) {
                var cut=survival.modules().all().getFirst();
                check(cut.value("partBreakRelease")==0 && cut.value("partBreakThreshold")==27,"Survival policy failed");
                System.out.println("DETACH_NET survival ordinary edit and release denial passed");
                Files.writeString(SAVE,Long.toString(standard.getBlockPos().asLong()));
                finished=true;
                server.halt(false);
            }
        } catch(Exception failure) {
            System.out.println("DETACH_NET failed "+failure);
            finished=true;
            server.halt(false);
        }
    }
}
