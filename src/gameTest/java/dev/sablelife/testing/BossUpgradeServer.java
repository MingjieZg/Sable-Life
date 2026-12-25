package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleArena;
import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.BossEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Kept independent of the new classes so the original published JAR can create the test save. */
@EventBusSubscriber(modid="sablelife_tests")
public final class BossUpgradeServer {
    private static int ticks;
    private static HeartBlockEntity core;
    private static final Path POSITION=Path.of("boss-pos.txt");
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) throws Exception {
        String mode=System.getProperty("sablelife.bossServer","");
        if(!java.util.Set.of("legacy","upgrade","reload").contains(mode))return;
        var server=event.getServer();
        var world=server.overworld();
        ++ticks;
        if(ticks==5){
            world.setChunkForced(0,0,true);
            if(mode.equals("legacy")){
                if(Files.exists(POSITION)) throw new AssertionError("Already initialized");
                core=ReleaseNetworkServer.make(world,new BlockPos(6,99,6),false);
                Files.writeString(POSITION,Long.toString(core.getBlockPos().asLong()));
            }
        }
        if(ticks==150) {
            var pos=BlockPos.of(Long.parseLong(Files.readString(POSITION)));
            core=(HeartBlockEntity)world.getBlockEntity(pos);
            var user=TestActors.creative(world);
            user.setPos(ModuleArena.corePosition(core));
            if(mode.equals("legacy") && (!core.editCore(user,"bossbar",1,"") ||
                    !core.editCore(user,"bossbarColor",1,"")))throw new AssertionError("Legacy color");
            if(!core.showBossBar() || core.bossBarColor()!=BossEvent.BossBarColor.BLUE ||
                    core.copyConfiguration().contains("BossAppearance"))throw new AssertionError("Legacy data mismatch");
            core.setChanged();
            System.out.println("BOSS_SAVE "+mode+" blue + enabled, vanilla retained");
        }
        if(ticks==170)server.halt(false);
    }
}
