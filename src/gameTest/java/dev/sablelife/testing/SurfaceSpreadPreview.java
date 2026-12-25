package dev.sablelife.testing;

import dev.sablelife.client.FlameJetParticle;
import dev.sablelife.client.ParticleVisualClient;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.*;
import dev.sablelife.client.HeartDashboardScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class SurfaceSpreadPreview {
    private static boolean started, built;
    private static volatile boolean ready;
    private static int ticks;

    private static final List<Long> frames = new ArrayList<>();
    private static final List<Long> serverTimes = new ArrayList<>();
    private static final Vec3 nozzle = new Vec3(.5,88,.5);

    private static int ui;
    private static final class Panel extends Screen {
        private HeartDashboardScreen dashboard;
        private final String type;
        Panel(String type) { super(Component.empty()); this.type=type; }
        @Override public boolean isPauseScreen() { return false; }
        @Override protected void init() {
            var modules=new HeartModules();
            var m=modules.add(type);
            if (type.equals("particles")) {
                m.edit("particlePattern",2,"");
                m.edit("particleLineMode",1,"");
            }
            m.edit("surfaceSpread",1,"");
            if (type.equals("flame")) m.edit("spreadDamage",1,"");
            var tag=modules.save();
            tag.putBoolean("Ready",true);
            tag.putBoolean("Editable",true);
            tag.putUUID("Selected",m.id());
            tag.getList("Modules",10).getCompound(0).putString("Status","valid");
            var menu=new HeartDashboardMenu(1, minecraft.player.getInventory());
            var stack=new ItemStack(Items.PAPER);
            stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
            menu.getSlot(0).set(stack);
            dashboard=new HeartDashboardScreen(menu,minecraft.player.getInventory(),title);
            dashboard.init(minecraft,width,height);
            try {
                var field=HeartDashboardScreen.class.getDeclaredField("parameters");
                field.setAccessible(true);
                var keys=((List<?>)field.get(dashboard)).stream().map(f->((ModuleFields.Field)f).key()).toList();
                int index=keys.indexOf("spreadDistance");
                if(index<0 || !keys.contains("spreadFade"))throw new AssertionError(keys);
                if (type.equals("flame") != keys.contains("spreadFalloff")
                        || type.equals("flame") != keys.contains("spreadDamage")
                        || type.equals("flame") != keys.contains("spreadMultiplier")) throw new AssertionError(keys);
                var slots=HeartDashboardScreen.class.getDeclaredField("parameterSlots");
                slots.setAccessible(true);
                var page=HeartDashboardScreen.class.getDeclaredField("parameterPage");
                page.setAccessible(true);
                page.setInt(dashboard,index/slots.getInt(dashboard));
                var sync=HeartDashboardScreen.class.getDeclaredMethod("sync");
                sync.setAccessible(true);
                sync.invoke(dashboard);
            } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        @Override public void render(GuiGraphics graphics,int x,int y,float time) {
            dashboard.render(graphics,-100,-100,time);
        }
    }

    private static void checkPanel(Minecraft mc) {
        if (mc.getOverlay()!=null) return;
        if (ui==1 || ui==31) {
            String lang=ui==1?"en_us":"zh_cn";
            mc.options.languageCode=lang;
            mc.getLanguageManager().setSelected(lang);
            mc.reloadResourcePacks();
        }
        if (ui==6 || ui==36) mc.setScreen(new Panel("flame"));
        if (ui==18 || ui==48) mc.setScreen(new Panel("particles"));
        if (ui==12 || ui==24 || ui==42 || ui==54 || ui==15 || ui==45) {
            var panel=(Panel)mc.screen;
            try {
                var page=HeartDashboardScreen.class.getDeclaredField("parameterPage");
                page.setAccessible(true);
                page.setInt(panel.dashboard,page.getInt(panel.dashboard)+1);
                var sync=HeartDashboardScreen.class.getDeclaredMethod("sync");
                sync.setAccessible(true);
                sync.invoke(panel.dashboard);
            } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        if (ui==14 || ui==44 || ui==10 || ui==22 || ui==40 || ui==52 || ui==16 || ui==28 || ui==46 || ui==58) {
            try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(mc.gameDirectory.toPath().resolve("spread-"+ui+".png"));
            } catch(java.io.IOException e) { throw new AssertionError(e); }
        }
        if (++ui==60) mc.stop();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("sablelife.surfaceSpreadPreview")) return;
        var mc = Minecraft.getInstance();
        if (ui>0) { checkPanel(mc); return; }
        if (!started) {
            if (mc.getOverlay()!=null || mc.screen==null) return;
            started=true;
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("spread-"+System.currentTimeMillis(),
                    new LevelSettings("Isolated surface spread",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1234,false,false),
                    a->a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
            return;
        }
        var server=mc.getSingleplayerServer();
        if (mc.level==null || mc.player==null || server==null || mc.screen!=null) return;
        if (!built) {
            built=true;
            server.execute(()->{
                var player=server.getPlayerList().getPlayers().getFirst();
                player.getAbilities().flying=true;
                player.onUpdateAbilities();
                player.teleportTo(server.overworld(),0,97,40,180,20);
                for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)
                    server.overworld().setBlockAndUpdate(new BlockPos(x,79,z),Blocks.STONE.defaultBlockState());
                ready=true;
            });
            return;
        }
        if (!ready || ++ticks<60) return;
        if (ticks==60) {
            if (mc.level.getBlockState(new BlockPos(0,79,0)).isAir()) throw new AssertionError("Missing pad");
            benchmark(mc);
        }
        int phase=(ticks-60)/240, step=(ticks-60)%240;
        int range=new int[]{0,4,128,0}[phase];
        var config=new SurfaceSpread(range,150,100,.05,70,true);
        if (step==0) { frames.clear(); serverTimes.clear(); }
        if (step>=150) {
            frames.add((long)mc.getFps());
            serverTimes.add((long)(server.getAverageTickTimeNanos()));
        }
        if (step==239) {
            System.out.printf(Locale.ROOT,"SPREAD range=%d fps=%.1f server_ms=%.3f alive=%s%n",range,
                    frames.stream().mapToLong(v->v).average().orElseThrow(),
                    serverTimes.stream().mapToLong(v->v).average().orElseThrow()/1e6,mc.particleEngine.countParticles());
            if (phase==3) { ui=1; return; }
        }
        var down=new Vec3(0,-1,0);
        if (step%4==0) FlameJetParticle.receive(new ModuleNetworking.FlameJet(nozzle,down,1,16,.5,0,1,ticks,
                List.of(new ModuleParticles.Entry("minecraft:flame",0,1)),0,config));
        for (int i=0;i<4;i++) ParticleVisualClient.receive(new ParticleTravelPacket("minecraft:smoke",nozzle,
                nozzle.add(0,-16,0),16,17,1,-1,config));
    }

    private static void benchmark(Minecraft mc) {
        for (int repeat=0;repeat<4;repeat++) for (int range:new int[]{4,128}) {
            var config=new SurfaceSpread(range,150,100,.05,70,true);
            int steps=0;
            long start=System.nanoTime();
            for(int i=0;i<512;i++) {
                var flight=new SurfaceFlight(config,new Vec3(0,-1,0),16);
                Vec3 p=nozzle;
                while (true) {
                    steps++;
                    if (!flight.advance(mc.level,p,1)) break;
                    p=flight.position();
                }
                if(!flight.spreading() || Math.abs(flight.position().distanceTo(new Vec3(.5,80.05,.5))-range)>.01)
                    throw new AssertionError("Travel distance "+flight.position());
            }
            System.out.printf(Locale.ROOT,"SPREAD range=%d 512 flights steps=%d ms=%.2f%n",range,steps,(System.nanoTime()-start)/1e6);
        }
    }
}
