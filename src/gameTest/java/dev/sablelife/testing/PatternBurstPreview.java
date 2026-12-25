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
public final class PatternBurstPreview {
    private static boolean started, built;
    private static volatile boolean ready;
    private static int ticks;

    private static final List<Long> frames = new ArrayList<>();
    private static final List<Long> serverTimes = new ArrayList<>();
    private static final Vec3 nozzle = new Vec3(.5,88,.5);

    private static int ui;
    private static final int[] births=new int[8];
    private static int minimum,maximum;

    private static void observe(Minecraft mc){
        try {
            var f=mc.particleEngine.getClass().getDeclaredField("particles");
            f.setAccessible(true);
            int total=0;
            for(var group:((Map<?,?>)f.get(mc.particleEngine)).values()){
                for(Object obj:(Iterable<?>)group){
                    var p=(net.minecraft.client.particle.Particle)obj;
                    total++;
                    if(p.getBoundingBox().minY<87.8)continue;
                    var v=p.getBoundingBox().getCenter().subtract(nozzle);
                    int col=(int)Math.round((v.x+6)/4), row=(int)Math.round((v.z+2)/4);
                    if(col>=0&&col<4&&row>=0&&row<2&&Math.abs(v.x+6-col*4)<.1&&Math.abs(v.z+2-row*4)<.1)
                        births[row*4+col]++;
                }
            }
            minimum=Math.min(minimum,total);
            maximum=Math.max(maximum,total);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static final class Panel extends Screen {
        private HeartDashboardScreen dashboard;
        private final String type;
        Panel(String type) { super(Component.empty()); this.type=type; }
        @Override public boolean isPauseScreen() { return false; }
        @Override protected void init() {
            var modules=new HeartModules();
            var m=modules.add(type);
            if (type.equals("particles")) {
                m.edit("particlePattern",5,"");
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
                int index=keys.indexOf("particlePattern");
                if(index<0 || !keys.contains("particleEndRadius"))throw new AssertionError(keys);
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
        int step=(ui-1)%30;
        if(step==5) mc.setScreen(new Panel("particles"));
        if(step==11) {
            var panel=(Panel)mc.screen;
            try {
                var cycle=HeartDashboardScreen.class.getDeclaredMethod("cycle",int.class,int.class);
                cycle.setAccessible(true);
                var field=HeartDashboardScreen.class.getDeclaredField("parameters");
                field.setAccessible(true);
                var slots=HeartDashboardScreen.class.getDeclaredField("parameterSlots");
                slots.setAccessible(true);
                int i=((List<?>)field.get(panel.dashboard)).stream().map(f->((ModuleFields.Field)f).key()).toList().indexOf("particlePattern");
                cycle.invoke(panel.dashboard,i%slots.getInt(panel.dashboard),1);
                if(!mc.screen.getClass().getSimpleName().equals("VisualEffectPickerScreen")) throw new AssertionError(mc.screen);
            } catch(ReflectiveOperationException e){throw new AssertionError(e);}
        }
        if(step==9||step==18) {
            try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(mc.gameDirectory.toPath().resolve("spread-"+ui+".png"));
            } catch(java.io.IOException e) { throw new AssertionError(e); }
        }
        if (++ui==60) mc.stop();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("sablelife.patternBurstPreview")) return;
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
        }
        int phase=(ticks-60)/200, step=(ticks-60)%200;
        int density=new int[]{0,32,32,128,128,32,64,128,128,0}[phase];
        if(step==0){frames.clear();serverTimes.clear();Arrays.fill(births,0);minimum=Integer.MAX_VALUE;maximum=0;}
        if(step>=100){
            observe(mc);
            frames.add((long)mc.getFps());
            serverTimes.add((long)server.getAverageTickTimeNanos());
        }
        if(step==199) {
            System.out.printf(Locale.ROOT,"BURST phase=%d density=%d fps=%.1f server_ms=%.3f alive=%s%n",phase,density,
                frames.stream().mapToLong(v->v).average().orElseThrow(),
                serverTimes.stream().mapToLong(v->v).average().orElseThrow()/1e6,mc.particleEngine.countParticles());
            System.out.println("NOZZLES "+Arrays.toString(births)+" active="+minimum+".."+maximum);
            if(phase==9){ui=1;return;}
        }
        if(density==0 || step%2!=0)return;
        server.execute(()->{
            var m=new VirtualModule("particles");
            m.editParticle("add","minecraft:smoke");
            m.edit("particlePattern",phase<=4?2:5,"");
            m.edit("particleLineMode",1,"");
            m.edit("particleLength",16,"");
            m.edit("particleSpeed",2,"");
            m.edit("particleEndRadius",2,"");
            m.edit("surfaceSpread",phase==8?0:1,"");
            m.edit("spreadDistance",128,"");
            m.edit("spreadSpeed",150,"");
            m.edit("spreadSlowdown",70,"");
            m.edit("density",density,"");
            if(m.value("density")!=density || (phase!=8 && SurfaceSpread.of(m).distance()!=128))throw new AssertionError();
            for(int i=0;i<8;i++){
                var pos=nozzle.add((i%4)*4-6,0,(i/4)*4-2);
                var rotation=new org.joml.Quaterniond();
                var frame=new ParticlePattern.Frame(pos,rotation,Vec3.ZERO,new Vec3(0,-1,0));
                if(phase==1 || phase==3) {
                    var world=server.overworld();
                    var entry=m.particleEntries().getFirst();
                    for(int j=0;j<density;j++)ParticlePattern.emit(world,m,entry,pos,rotation,frame.forward(),j,density,world.random,world.players().getFirst());
                } else ParticleBurst.send(server.overworld(),m,frame,pos,rotation,density,null);
            }
        });
    }
}
