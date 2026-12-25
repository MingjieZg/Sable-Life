package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.client.HeartDashboardScreen;
import dev.sablelife.client.HeartSettingsScreen;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class DetachedClientCheck {
    private static boolean started,built;

    private static int menuAge,container=-1;
    private static boolean connected;
    private static ModuleNetworking.Action pending;

    @SubscribeEvent public static void multiplayer(ClientTickEvent.Post event) {
        String role=System.getProperty("sablelife.detachNetClient");
        if(role==null) return;
        var mc=Minecraft.getInstance();
        if(!started && mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen && mc.getOverlay()==null) {
            started=true;
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            String address="127.0.0.1:25483";
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(mc.screen,mc,
                    net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address),
                    new net.minecraft.client.multiplayer.ServerData("Detached parts",address,
                            net.minecraft.client.multiplayer.ServerData.Type.OTHER),false,null);
        }
        if(++ticks>4500 || connected && mc.player==null) {mc.stop();return;}
        if(mc.player==null) return;
        connected=true;
        var menu=mc.player.containerMenu;
        boolean b=role.equals("B");
        if(container!=menu.containerId) {
            menuAge=0;
            pending=null;
            container=menu.containerId;
        }
        if(menu instanceof dev.sablelife.heart.HeartSettingsMenu) {
            if(++menuAge==(b?8:88)) {
                PacketDistributor.sendToServer(new ModuleNetworking.Action(container,0,new UUID(0,0),"core","limbCleanupMode",b?0:2,""));
                System.out.println("DETACH_PACKET "+role+" core");
            }
        } else if(menu instanceof HeartDashboardMenu dashboard) {
            var data=dashboard.snapshot();
            var list=data.getList("Modules",10);
            if(list.isEmpty() || !data.getBoolean("Ready")) return;
            boolean survival=data.getBoolean("SurvivalCore");
            if(menuAge==0) {
                var cut=VirtualModule.load(list.getCompound(0));
                pending=new ModuleNetworking.Action(container,data.getInt("Revision"),cut.id(),"edit",
                        "partBreakRelease",survival || !b ? 1 : 0,"");
            }
            if(++menuAge==(b && !survival ? 78 : 12)) {
                PacketDistributor.sendToServer(pending);
                System.out.println("DETACH_PACKET "+role+" survival="+survival+" revision="+pending.revision());
            }
            if(b && survival && menuAge==40) {
                PacketDistributor.sendToServer(new ModuleNetworking.Action(container,data.getInt("Revision"),pending.module(),
                        "edit","partBreakThreshold",27,""));
                System.out.println("DETACH_PACKET ordinary survival edit");
            }
        }
    }

    private static volatile HeartBlockEntity core;
    private static volatile boolean edited;
    private static int ticks, page, language, waitTicks, modeStep;
    // Start at Release, cycle backward through all options, then forward.
    private static final int[] MODE_SEQUENCE = {2, 1, 0, 2, 0, 1, 2};
    private static final String[] languages = {"en_us","zh_cn","ru_ru"};

    private static Object read(Class<?> type,Object obj,String field) throws ReflectiveOperationException {
        var f=type.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(obj);
    }
    private static void screenshot(Minecraft mc,String id) throws Exception {
        var dir=mc.gameDirectory.toPath().resolve("screenshots");
        java.nio.file.Files.createDirectories(dir);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(dir.resolve("detach-"+id+"-"+dev.sablelife.client.LifeUiStyle.density()+".png"));
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("sablelife.detachPreview")) return;
        var mc=Minecraft.getInstance();
        if (!started) {
            if (mc.getOverlay()!=null || mc.screen==null) return;
            started=true;
            mc.options.pauseOnLostFocus=false;
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("detach-"+System.currentTimeMillis(),
                    new LevelSettings("Detached part check",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1234,false,false),access->access.registryOrThrow(Registries.WORLD_PRESET)
                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
            return;
        }
        var server=mc.getSingleplayerServer();
        if (mc.level==null || mc.player==null || server==null || mc.getOverlay()!=null) return;
        if (!built) {
            built=true;
            server.execute(()->{
                var world=server.overworld();
                var player=server.getPlayerList().getPlayers().getFirst();
                player.getAbilities().flying=true;
                player.onUpdateAbilities();
                player.teleportTo(world,.5,79.5,5,180,4);
                for (int x=-8;x<=8;x++) for (int z=-6;z<=8;z++)
                    world.setBlockAndUpdate(new BlockPos(x,78,z),Blocks.SMOOTH_STONE.defaultBlockState());
                var p=new BlockPos(0,79,0);
                world.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
                world.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
                world.setBlockAndUpdate(p.west(),Blocks.IRON_BLOCK.defaultBlockState());
                var b=SubLevelAssemblyHelper.assembleBlocks(world,p,List.of(p,p.east(),p.west()),new BoundingBox3i(-1,79,0,1,79,0));
                var heart=(HeartBlockEntity)world.getBlockEntity(b.getPlot().getCenterBlock());

                var cut=heart.modules().add("part_break");
                cut.anchors(List.of(ModuleAnchor.create(heart,heart.getBlockPos().east(),Direction.UP)));
                heart.modules().changed();
                core=heart;
            });
            return;
        }
        if (++ticks>1500) throw new AssertionError("Timeout at "+language+"/"+page+" "+mc.screen);
        if (core==null || --waitTicks>0) return;
        var lang=languages[language];
        var player=server.getPlayerList().getPlayers().getFirst();
        waitTicks=16;
        switch(page){
            case 0 -> {
                if(!mc.getLanguageManager().getSelected().equals(lang)){
                    mc.options.languageCode=lang;
                    mc.getLanguageManager().setSelected(lang);
                    mc.reloadResourcePacks();
                    waitTicks=40;
                    return;
                }
                server.execute(()->core.openSettings(player,6));
            }
            case 1 -> {
                if(!(mc.screen instanceof HeartSettingsScreen screen)) return;
                var toggles=(Map<?,?>)read(HeartSettingsScreen.class,screen,"toggles");
                var button=(net.minecraft.client.gui.components.Button)toggles.get("limbCleanup");
                int mode=screen.getMenu().snapshot().getInt("limbCleanupMode");
                if (!button.active || !button.visible) return;
                double x=button.getX()+button.getWidth()/2.0, y=button.getY()+button.getHeight()/2.0;
                if (modeStep==0 && language==0 && mode==1) {
                    if (!screen.mouseClicked(x,y,0)) throw new AssertionError("Initial Cleanup click failed");
                    screen.mouseReleased(x,y,0);
                    waitTicks=8;
                    return;
                }
                if (mode!=MODE_SEQUENCE[modeStep]) return;
                var inputs=(List<?>)read(HeartSettingsScreen.class,screen,"inputs");
                var delay=(net.minecraft.client.gui.components.EditBox)inputs.getFirst();
                if (delay.active!=(mode==1)) throw new AssertionError("Unexpected cleanup delay state in mode "+mode);
                if (modeStep<MODE_SEQUENCE.length-1) {
                    int mouseButton=modeStep<3 ? 1 : 0;
                    if (!screen.mouseClicked(x,y,mouseButton)) throw new AssertionError("Unhandled click "+mouseButton+" in mode "+mode);
                    screen.mouseReleased(x,y,mouseButton);
                    modeStep++;
                    waitTicks=8;
                    return;
                }
                button.active=false;
                try {
                    if (button.mouseClicked(x,y,0) || button.mouseClicked(x,y,1))
                        throw new AssertionError("Disabled handling button accepted a click");
                } finally {
                    button.active=true;
                }
                modeStep=0;
                System.out.println("DETACH_HANDLING "+lang+" backward, forward, delay and disabled checks passed");
            }
            case 2 -> {
                if(!(mc.screen instanceof HeartSettingsScreen screen) || screen.getMenu().snapshot().getInt("limbCleanupMode")!=2) return;
                screenshot(mc,lang+"-core");
                server.execute(()->core.openDashboard(player));
            }
            case 3 -> {
                if(!(mc.screen instanceof HeartDashboardScreen screen)) return;
                if(language==0) {
                    var parameters=(List<?>)read(HeartDashboardScreen.class,screen,"parameters");
                    var choices=(List<?>)read(HeartDashboardScreen.class,screen,"choices");
                    int index=0;
                    while (index<parameters.size() && !((ModuleFields.Field)parameters.get(index)).key().equals("partBreakRelease")) index++;
                    if(index>=parameters.size()) throw new AssertionError("Missing Part Break release toggle");
                    var button=(net.minecraft.client.gui.components.Button)choices.get(index);
                    if(!button.active || !button.visible) throw new AssertionError("Release toggle was not available");
                    button.onPress();
                }
            }
            case 4 -> server.execute(()->edited=core.modules().all().getFirst().value("partBreakRelease")==1 && core.limbCleanup().mode()==2);
            case 5 -> {
                if(!edited || !(mc.screen instanceof HeartDashboardScreen)) return;
                screenshot(mc,lang+"-module");
                System.out.println("DETACH_PREVIEW "+lang+" passed");
                mc.player.closeContainer();
                if(++language==languages.length) {mc.stop();return;}
                page=-1;
            }
        }
        page++;
    }
}
