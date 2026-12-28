package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.module.*;
import dev.sablelife.ownership.*;
import dev.sablelife.compat.photomancy.*;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;
import dev.ryanhcode.sable.sublevel.*;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import dev.rew1nd.sableschematicapi.blueprint.*;
import net.minecraft.nbt.*;

/** Isolated integrated world: real server preview packet, actual line rendering and expiry. */
@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class TrailBench {
    static final dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType<UUID> BENCH_TICKET=
        dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType.create(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sablelife_tests","trail_hold"),UUIDUtil.CODEC);
    static final String file=System.getProperty("trail.specimen");
    static boolean started,built;
    static volatile boolean ready,failed;
    static int ticks,phase=-1;
    static long previous;
    static final List<Double> frames=new ArrayList<>();
    static final List<Integer> draws=new ArrayList<>(),parts=new ArrayList<>();
    static final Map<UUID,org.joml.Vector3d> origins=new LinkedHashMap<>();
    static final Map<UUID,org.joml.Quaterniond> rotations=new HashMap<>();
    static List<UUID> ids;
    static ModuleAnchor mark;
    static Vec3 center;
    static java.lang.reflect.Field count,visible;
    static boolean shuttle(){return file.endsWith("shuttle.nbt");}
    static boolean isv(){return file.endsWith("isv.nbt");}
    static void place(Minecraft mc){
        try{
            var server=mc.getSingleplayerServer();var level=server.overworld();
            var player=server.getPlayerList().getPlayers().getFirst();
            player.setGameMode(GameType.SPECTATOR);
            if(isv())for(int z=-86;z<=14;z++)for(int x=-1;x<=1;x++)level.setChunkForced(x,z,true);
            player.teleportTo(level,0,120,40,0,0);
            level.setDayTime(6000);level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            var tag=NbtIo.readCompressed(java.nio.file.Path.of(file),NbtAccounter.unlimitedHeap());
            var list=tag.getList("sub_levels",10);
            System.out.println("TRAIL source="+list.size()+" blocks="+list.stream().mapToInt(v->((CompoundTag)v).getList("blocks",10).size()).sum());
            var decoded=SableBlueprint.loadWithDiagnostics(tag);
            decoded.diagnostics().logSummary(com.mojang.logging.LogUtils.getLogger(),"Trail test");
            var placed=SableBlueprintPlacer.place(level,decoded.blueprint(),new Vec3(0,120,isv()?-585:0));
            var container=SubLevelContainer.getContainer(level);
            int greatest=0;
            for(var id:placed.subLevelUuidMap().values()){
                if(!(container.getSubLevel(id) instanceof ServerSubLevel body))continue;
                if(isv()||shuttle())container.addForceLoadTicket(body,BENCH_TICKET,id);
                origins.put(id,new org.joml.Vector3d(body.logicalPose().position()));
                rotations.put(id,new org.joml.Quaterniond(body.logicalPose().orientation()));
                int blocks=0;BlockPos first=null;var bounds=net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(body.getPlot().getCenterBlock(),body.getPlot().getCenterBlock());
                for(var c:body.getPlot().getLoadedChunks()){
                    var chunk=c.getChunk();
                    for(int i=0;i<chunk.getSections().length;i++){
                        var sec=chunk.getSection(i);
                        if(sec.hasOnlyAir())continue;
                        for(int n=0;n<4096;n++){
                            int x=n&15,z=(n>>4)&15,y=n>>8;
                            if(sec.getBlockState(x,y,z).isAir())continue;
                            blocks++;
                            var bp=new BlockPos(chunk.getPos().getMinBlockX()+x,level.getSectionYFromSectionIndex(i)*16+y,chunk.getPos().getMinBlockZ()+z);if(first==null)first=bp;bounds.encapsulate(bp);
                        }
                    }
                }
                if(blocks>greatest){
                    greatest=blocks;
                    mark=new ModuleAnchor(id,first.subtract(body.getPlot().getCenterBlock()),Direction.UP);
                    var b=bounds;
                    center=body.logicalPose().transformPosition(b.getCenter().getCenter());
                    System.out.println("TRAIL largest="+blocks+" center="+center+" span="+(b.maxX()-b.minX())+","+(b.maxY()-b.minY())+","+(b.maxZ()-b.minZ()));
                }
            }
            var set=new LinkedHashSet<UUID>();set.add(mark.bodyId());set.addAll(origins.keySet());
            ids=set.stream().limit(128).toList();
            System.out.println("TRAIL bodies="+origins.size());
            if(isv())player.teleportTo(level,center.x+56,center.y+35,center.z,90,33);
            else if(shuttle())player.teleportTo(level,104,182,12,90,31);
            else player.teleportTo(level,center.x,center.y+3,center.z+18,180,14);
            ready=true;
        }catch(Throwable e){e.printStackTrace();failed=true;}
    }
    @SubscribeEvent public static void move(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){
        if(!ready)return;
        var level=e.getServer().overworld();var c=SubLevelContainer.getContainer(level);
        if(isv()&&e.getServer().getTickCount()%40==0){
            var main=c.getSubLevel(mark.bodyId());
            System.out.println("TRAIL server count="+c.getLoadedCount()+" main="+(main==null?"missing":main.logicalPose().position()+" tracking="+((ServerSubLevel)main).getTrackingPlayers().size())+" live="+ids.stream().filter(k->c.getSubLevel(k)!=null).count());
            var p=e.getServer().getPlayerList().getPlayers().getFirst();
            if(p.getY()<110)p.teleportTo(level,center.x+56,center.y+35,center.z,90,33);
        }
        int i=0;
        for(var id:origins.keySet()){
            if(!(c.getSubLevel(id) instanceof ServerSubLevel body)||body.isRemoved())continue;
            double t=e.getServer().getTickCount()*Math.PI/40;
            var pos=new org.joml.Vector3d(origins.get(id)).add(isv()||shuttle()?0:Math.sin(t)*7,isv()||shuttle()?Math.sin(t)*22:0,0);
            var rot=new org.joml.Quaterniond(rotations.get(id));
            if(!isv()&&!shuttle()&&!id.equals(mark.bodyId()))rot.rotateY(.25*Math.sin(t+(i++%4)));
            SubLevelPhysicsSystem.get(level).getPipeline().teleport(body,pos,rot);
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event)throws Exception{
        if(file==null)return;var mc=Minecraft.getInstance();
        if(!started){if(mc.getOverlay()!=null||mc.screen==null)return;started=true;mc.options.enableVsync().set(false);mc.options.framerateLimit().set(260);mc.getWindow().updateVsync(false);mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;
        org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);mc.createWorldOpenFlows().createFreshLevel("blueprint-preview-"+System.currentTimeMillis(),new LevelSettings("Isolated blueprint outline",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(1234,false,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
        if(failed){mc.stop();return;}
        if(mc.player==null || mc.level==null || mc.getOverlay()!=null || mc.getSingleplayerServer()==null)return;
        if(!built){built=true;mc.getSingleplayerServer().execute(()->place(mc));return;}
        if(!ready)return;
        ticks++;
        if(ticks==1){
            var cls=Class.forName("dev.sablelife.client.ModelTrailRenderer");
            count=cls.getDeclaredField("draws");visible=cls.getDeclaredField("parts");count.setAccessible(true);visible.setAccessible(true);
            System.out.println("TRAIL renderer="+org.lwjgl.opengl.GL11.glGetString(7937));
        }
        if(ticks%100==50){
            var c=SubLevelContainer.getContainer(mc.level);
            var main=c.getSubLevel(mark.bodyId());
            System.out.println("TRAIL camera="+mc.player.position()+" angle="+mc.player.getYRot()+" total="+c.getLoadedCount()+" loaded="+ids.stream().filter(id->c.getSubLevel(id)!=null).count()+" main="+(main==null?"missing":main.logicalPose().position()));
        }
        if(ticks<140)return;
        int t=(ticks-140)%100;
        if(t==70 && (phase==2||phase==3))try(var im=Screenshot.takeScreenshot(mc.getMainRenderTarget())){im.writeToFile(new java.io.File(mc.gameDirectory,"extra"+phase+".png"));}
        if(t==0){
            if(phase>=0){
                Collections.sort(frames);Collections.sort(draws);Collections.sort(parts);
                System.out.println("TRAIL phase="+phase+" frames="+frames.size()+" median="+frames.get(frames.size()/2)+" p95="+frames.get(frames.size()*95/100)+" mean="+frames.stream().mapToDouble(v->v).average().orElseThrow()+" draws="+draws.get(draws.size()/2)+" parts="+parts.get(parts.size()/2));
            }
            phase++;frames.clear();draws.clear();parts.clear();previous=0;
            if(phase==6){
                ready=false;var srv=mc.getSingleplayerServer();
                srv.execute(()->{
                    var container=SubLevelContainer.getContainer(srv.overworld());
                    if(isv()||shuttle())for(var id:ids)if(container.getSubLevel(id) instanceof ServerSubLevel body)
                        container.removeForceLoadTicket(body,BENCH_TICKET,id);
                    mc.execute(mc::stop);
                });
                return;
            }
            int mode=new int[]{0,1,2,2,1,0}[phase];
            if(mode>0){
                var fx=new PatternVisual(mc.level.dimension().location(),UUID.randomUUID(),mark,center,new Vec3(0,1,0),new Vec3(1,0,0),0,1,1,99,0x39eaff,15,0,false,256);
                var packet=new ModelTrail(fx,mode==1?List.of(mark.bodyId()):ids);
                var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),mc.level.registryAccess());
                try{ModelTrail.CODEC.encode(buf,packet);System.out.println("TRAIL bytes="+buf.readableBytes());dev.sablelife.client.PatternVisualClient.receiveTrail(ModelTrail.CODEC.decode(buf));}finally{buf.release();}
            }
        }
        if(t==14&&phase<3)try(var im=Screenshot.takeScreenshot(mc.getMainRenderTarget())){im.writeToFile(new java.io.File(mc.gameDirectory,"phase"+phase+".png"));}
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e)throws Exception{
        if(!ready||phase<0||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL||(ticks-140)%100<20||(ticks-140)%100>96)return;
        long now=System.nanoTime();
        if(previous!=0){frames.add((now-previous)/1e6);draws.add(phase==0||phase==5?0:count.getInt(null));parts.add(phase==0||phase==5?0:visible.getInt(null));}
        previous=now;
    }
}
