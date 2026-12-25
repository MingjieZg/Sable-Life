package dev.sablelife.testing;

import dev.sablelife.boss.BossDesign;
import dev.sablelife.client.BossOverlayClient;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class BossLifecycleClient {
    private static final boolean ENABLED="lifecycle".equals(System.getProperty("sablelife.bossTest"));
    private static final String NAME="bar-lifecycle-"+System.currentTimeMillis();
    private static final List<BlockPos> positions=new ArrayList<>();
    private static int step,age,delay,rounds,coexist,foreignCanceled;
    private static volatile boolean ready;
    private static int cycle;
    private static final List<HeartBlockEntity> wave=new ArrayList<>();
    private static BossDesign design;
    private static volatile UUID foreign;
    private static volatile boolean cancel;
    private static ServerBossEvent external;

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void otherHud(CustomizeGuiOverlayEvent.BossEventProgress event) {
        if(ENABLED && cancel && !event.getBossEvent().getId().equals(foreign)){
            event.setCanceled(true);
            foreignCanceled++;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void verifyVanilla(CustomizeGuiOverlayEvent.BossEventProgress event) {
        if(!ENABLED || !event.getBossEvent().getId().equals(foreign))return;
        if(event.isCanceled())throw new AssertionError("Overrode unrelated event");
        coexist++;
    }
    private static Map<?,?> map(Class<?> c,String field)throws Exception{
        var f=c.getDeclaredField(field);f.setAccessible(true);
        return (Map<?,?>)f.get(null);
    }
    private static int textures()throws Exception {
        return map(Class.forName("dev.sablelife.client.BossTextures"),"CACHE").size();
    }
    private static void views(int n)throws Exception {
        var m=map(BossOverlayClient.class,"VIEWS");
        if(m.size()!=n || m.containsKey(foreign))throw new AssertionError("Expected "+n+" bars, got "+m.size()+" step "+step);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event)throws Exception {
        if(!ENABLED)return;
        if(++age>6500)throw new AssertionError("Timed out "+step);
        var mc=Minecraft.getInstance();
        if(mc.getOverlay()!=null || --delay>0)return;
        if(step==0){
            if(mc.screen==null)return;
            step++;
            mc.options.pauseOnLostFocus=false;
            mc.options.framerateLimit().set(90);
            mc.options.renderDistance().set(6);
            mc.options.guiScale().set(2);mc.resizeDisplay();
            design=BossDesign.decode(Files.readString(Path.of("copper.json")));
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel(NAME,
                new LevelSettings(NAME,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(1234,false,false),access->access.registryOrThrow(Registries.WORLD_PRESET)
                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
            return;
        }
        if(step==7) {
            if(mc.level!=null || !(mc.screen instanceof TitleScreen))return;
            views(0);
            if(textures()!=0)throw new AssertionError("Leaked textures");
            mc.createWorldOpenFlows().openWorld(NAME,()->mc.setScreen(new TitleScreen()));
            step++;delay=80;return;
        }
        var server=mc.getSingleplayerServer();
        if(server==null || mc.level==null || mc.player==null || mc.screen!=null)return;
        var world=server.overworld();
        var p=server.getPlayerList().getPlayers().getFirst();
        delay=32;
        switch(step){
            case 1 -> server.execute(()->{
                p.getAbilities().flying=true;p.onUpdateAbilities();
                p.teleportTo(world,7,105,7,0,0);
                world.setChunkForced(0,0,true);
                external=new ServerBossEvent(Component.literal("External"),BossEvent.BossBarColor.BLUE,BossEvent.BossBarOverlay.NOTCHED_6);
                foreign=external.getId();
                external.addPlayer(p);
                for(int i=0;i<3;i++){
                    var heart=ReleaseNetworkServer.make(world,new BlockPos(4+i*7,99,4),false);
                    positions.add(heart.getBlockPos());
                    if(i==2){
                        p.teleportTo(world,110,105,7,0,0);
                        heart.openSettings(p,1);
                        var far=(HeartSettingsMenu)p.containerMenu;
                        if(far.applyBossDesign(p,far.snapshot().getUUID("BossRevision"),design.encode()))
                            throw new AssertionError("Out-of-range editing permitted");
                        p.closeContainer();
                        System.out.println("BOSS_LIFE out-of-range denied");
                    }
                    var loc=dev.sablelife.module.ModuleArena.corePosition(heart);
                    p.teleportTo(world,loc.x,loc.y+2,loc.z,0,0);
                    heart.openSettings(p,1);
                    var menu=(HeartSettingsMenu)p.containerMenu;
                    if(!menu.applyBossDesign(p,menu.snapshot().getUUID("BossRevision"),design.encode()))throw new AssertionError("Edit");
                    p.closeContainer();
                    heart.editCore(p,"bossbar",1,"");
                    heart.tryActivate(p);
                }
                p.teleportTo(world,7,105,7,0,0);
                ready=true;
            });
            case 2 -> {
                if(!ready)return;
                views(3);
                if(coexist==0 || textures()!=5)throw new AssertionError("Coexistence or textures "+coexist+" "+textures());
                cancel=true;
            }
            case 3 -> {
                if(foreignCanceled==0)throw new AssertionError("Other HUD did not intercept");
                cancel=false;
                server.execute(()->p.teleportTo(world,120,104,7,0,0));
            }
            case 4 -> {
                views(0);
                server.execute(()->p.teleportTo(world,7,105,7,0,0));
            }
            case 5 -> {
                views(3);
                System.out.println("BOSS_LIFE distance, other event, cancellation, textures passed");
                server.execute(()->external.removeAllPlayers());
            }
            case 6 -> {
                mc.level.disconnect();
                mc.disconnect(new TitleScreen());
            }
            case 8 -> {delay=70;}
            case 9 -> {
                views(3);
                if(textures()!=5) throw new AssertionError("Reload lost textures");
                System.out.println("BOSS_LIFE world reload "+(++rounds)+" passed");
                if(rounds<3)step=5;
            }
            case 10 -> {
                server.execute(()->p.teleportTo(Objects.requireNonNull(server.getLevel(Level.NETHER)),6,100,5,0,0));
                delay=80;
            }
            case 11 -> {
                if(mc.level.dimension()!=Level.NETHER)return;
                views(0);
                server.execute(()->p.teleportTo(world,7,105,7,0,0));
                delay=80;
            }
            case 12 -> {
                if(mc.level.dimension()!=Level.OVERWORLD)return;
                views(3);
                server.execute(()->{
                    for(int i=0;i<3;i++) {
                        var heart=(HeartBlockEntity)world.getBlockEntity(positions.get(i));
                        if(!design.encode().equals(heart.copyConfiguration().getString("BossAppearance")))throw new AssertionError("Design changed");
                        if(i==0)heart.resetForCreative(p);
                        else heart.health().hurt(heart.health().maximum());
                    }
                });
            }
            case 13 -> {
                views(0);
                System.out.println("BOSS_LIFE dimension return, release and death passed");
            }
            case 14 -> {
                var y=145+cycle*5;
                ready=false;
                server.execute(()->{
                    wave.clear();
                    for(int i=0;i<4;i++){
                        var at=new BlockPos(4+7*(i%2),y,4+7*(i/2));
                        p.teleportTo(world,at.getX()+.5,y+2,at.getZ()+.5,0,0);
                        var heart=ReleaseNetworkServer.make(world,at,false);
                        heart.openSettings(p,1);
                        var menu=(HeartSettingsMenu)p.containerMenu;
                        if(!menu.applyBossDesign(p,menu.snapshot().getUUID("BossRevision"),design.encode()))
                            throw new AssertionError("Wave edit");
                        p.closeContainer();
                        heart.editCore(p,"bossbar",1,"");
                        heart.tryActivate(p);
                        wave.add(heart);
                    }
                    ready=true;
                });
            }
            case 15 -> {
                if(!ready)return;
                views(4);
                if(textures()!=5)throw new AssertionError("Texture cache grew");
                server.execute(()->wave.forEach(heart->heart.health().hurt(heart.health().maximum())));
            }
            case 16 -> {
                views(0);
                if(++cycle<12){step=13;delay=3;}
                else {
                    System.out.println("BOSS_LIFE 48 spawns and deaths, clean views and five cached layers passed");
                    mc.stop();
                }
            }
        }
        step++;
    }
}
