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
public final class BossPerformanceClient {
    private static boolean started,built;

    private static final List<HeartBlockEntity> hearts=new ArrayList<>();
    private static final List<Double> frameTimes=new ArrayList<>();
    private static final List<Double> serverTimes=new ArrayList<>();
    private static volatile int ticks;
    private static long last, startTick;
    private static volatile double spawnMs;
    private static final String mode=System.getProperty("sablelife.bossTest","");
    private static final boolean enabled=Set.of("perf","advanced","soak").contains(mode);
    private static final int end=mode.equals("soak")?6200:800;
    private static boolean done;
    private static int samples;
    private static volatile long full,delta,removed,bytes;
    private static void observe(Minecraft mc) {
        var access=mc.level.registryAccess();
        mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler","measure_boss",
            new io.netty.channel.ChannelInboundHandlerAdapter() {
                @Override public void channelRead(io.netty.channel.ChannelHandlerContext context,Object msg)throws Exception {
                    if(msg instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet
                            && packet.payload() instanceof dev.sablelife.boss.BossPackets.Sync sync) {
                        if(sync.maximum()==0)removed++;
                        else if(sync.json().isEmpty())delta++;
                        else full++;
                        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),access);
                        try {
                            dev.sablelife.boss.BossPackets.Sync.CODEC.encode(buf,sync);
                            bytes+=buf.readableBytes();
                        } finally {buf.release();}
                    }
                    super.channelRead(context,msg);
                }
            });
    }
    private static void customize(HeartBlockEntity heart,net.minecraft.server.level.ServerPlayer player,int i) {
        var base=dev.sablelife.boss.BossDesign.vanilla(2);
        var skin=base.normal().with(dev.sablelife.boss.BossDesign.Option.style,i+1)
            .with(dev.sablelife.boss.BossDesign.Option.smooth,1).with(dev.sablelife.boss.BossDesign.Option.display,2)
            .with(dev.sablelife.boss.BossDesign.Option.trail,1).with(dev.sablelife.boss.BossDesign.Option.segments,10);
        var d=base.skin(100,skin).skin(35,skin.with(dev.sablelife.boss.BossDesign.Option.flash,1));
        heart.openSettings(player,1);
        var menu=(dev.sablelife.heart.HeartSettingsMenu)player.containerMenu;
        if(!menu.applyBossDesign(player,menu.snapshot().getUUID("BossRevision"),d.encode()))
            throw new AssertionError("Custom bar rejected");
        player.closeContainer();
    }

    @SubscribeEvent public static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if (!enabled || ticks<201 || ticks>end) return;
        long now=System.nanoTime();
        if (last>0) frameTimes.add((now-last)/1e6);
        last=now;
    }
    @SubscribeEvent public static void pre(net.neoforged.neoforge.event.tick.ServerTickEvent.Pre event) {
        if (!enabled || hearts.isEmpty()) return;
        startTick=System.nanoTime();
        if(mode.equals("soak") && ticks<end && ticks>=200 && (ticks%100==0 || ticks%100==10)){
            var player=event.getServer().getPlayerList().getPlayers().getFirst();
            for(var heart:hearts)heart.editCore(player,"bossbar",ticks%100==0?0:1,"");
        }
        if(ticks%10==0) for(var h:hearts) {
            var health=h.health();
            if (health.current()<health.maximum()*.25) health.heal(health.maximum());
            else health.hurt(health.maximum()*.03F);
        }
    }
    @SubscribeEvent public static void post(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (!enabled || startTick==0) return;
        if(ticks>=200 && ticks<end) serverTimes.add((System.nanoTime()-startTick)/1e6);
        if(++ticks==end+1) {
            if (hearts.stream().anyMatch(h->h.health().state()!=dev.sablelife.heart.HeartState.ALIVE))
                throw new AssertionError("Core failed to remain active");
        }
    }
    private static String stats(List<Double> values) {
        Collections.sort(values);
        return "n="+values.size()+" mean="+values.stream().mapToDouble(Double::doubleValue).average().orElseThrow()
          +" p95="+values.get(values.size()*95/100)+" max="+values.getLast();
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!enabled || done) return;
        var mc=Minecraft.getInstance();
        if (!started) {
            if (mc.getOverlay()!=null || mc.screen==null) return;
            started=true;
            mc.options.pauseOnLostFocus=false;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(120);
            mc.options.renderDistance().set(6);
            mc.options.simulationDistance().set(5);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("boss-perf-"+System.currentTimeMillis(),
                    new LevelSettings("Boss perf",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1234,false,false),access->access.registryOrThrow(Registries.WORLD_PRESET)
                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
            return;
        }
        var server=mc.getSingleplayerServer();
        if (mc.level==null || mc.player==null || server==null || mc.getOverlay()!=null) return;
        if (!built) {
            built=true;
            observe(mc);
            server.execute(()->{
                var world=server.overworld();
                var player=server.getPlayerList().getPlayers().getFirst();
                player.getAbilities().flying=true;
                player.onUpdateAbilities();
                player.teleportTo(world,.5,79.5,5,180,4);
                for (int x=-8;x<=8;x++) for (int z=-6;z<=8;z++)
                    world.setBlockAndUpdate(new BlockPos(x,78,z),Blocks.SMOOTH_STONE.defaultBlockState());
                long before=System.nanoTime();
                for(int i=0;i<4;i++) {
                    var p=new BlockPos(-6+4*i,79,0);
                    world.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
                    world.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
                    world.setBlockAndUpdate(p.west(),Blocks.IRON_BLOCK.defaultBlockState());
                    var b=SubLevelAssemblyHelper.assembleBlocks(world,p,List.of(p,p.east(),p.west()),
                            new BoundingBox3i(p.getX()-1,79,0,p.getX()+1,79,0));
                    var heart=(HeartBlockEntity)world.getBlockEntity(b.getPlot().getCenterBlock());
                    if(!heart.editCore(player,"bossbar",1,"")) throw new AssertionError("Boss bar unavailable");
                    if(!mode.equals("perf"))customize(heart,player,i);
                    heart.tryActivate(player);
                    hearts.add(heart);
                }
                spawnMs=(System.nanoTime()-before)/1e6;
            });
            return;
        }
        if(ticks>200 && !mode.equals("perf") && ticks>samples*100+240) {
            var f=dev.sablelife.client.BossOverlayClient.class.getDeclaredField("VIEWS");
            f.setAccessible(true);
            var views=(Map<?,?>)f.get(null);
            if(views.size()!=4)throw new AssertionError("View count "+views.size());
            for(Object view:views.values()) {
                var field=view.getClass().getDeclaredField("failed");
                field.setAccessible(true);
                if(field.getBoolean(view))throw new AssertionError("Overlay failed");
            }
            samples++;
            if(mode.equals("soak") && samples%10==0)
                System.out.println("BOSS_SOAK sample="+samples+" bars="+views.size()+" heap="+
                    (Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576);
        }
        if(ticks>end+1) {
            System.out.println("BOSS_PERF mode="+mode+" viewChecks="+samples+" count="+hearts.size()+" assemblyMs="+spawnMs+" MSPT "+stats(serverTimes));
            System.out.println("BOSS_FRAMES ms "+stats(frameTimes)+" fps="+1000/frameTimes.stream().mapToDouble(Double::doubleValue).average().orElseThrow()
                +" heapMiB="+(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576);
            System.out.println("BOSS_TRAFFIC designs="+full+" amounts="+delta+" removed="+removed+" bytes="+bytes);
            if(mode.equals("perf") && bytes!=0)throw new AssertionError("Unnecessary vanilla sync");
            if(!mode.equals("perf") && (full<4 || delta<1 || full>4+removed))
                throw new AssertionError("Unexpected traffic");
            done=true;
            mc.stop();
        }
    }
}
