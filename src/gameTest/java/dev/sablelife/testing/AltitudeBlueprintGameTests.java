package dev.sablelife.testing;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.compat.photomancy.SpawnTemplateBridge;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.*;

@GameTestHolder("sablelife_altitude_tests")
@PrefixGameTestTemplate(false)
public final class AltitudeBlueprintGameTests {
    // Mirrored half-sections, nose to tail. The heart is directly accessible on the back.
    private static Map<BlockPos,Block> shape(boolean bird) {
        var blocks = new LinkedHashMap<BlockPos,Block>();
        if (bird) {
            layer(blocks, -1,-3,"w","ww","ww","ww","ww","w");
            layer(blocks, 0,-5,"o","oo","cc","cc","ccc","hcc","ccc","cc","b","bb","bbb");
            layer(blocks, 1,-4,"o","ce","cc","..ccb","..cccb","..ccttb","..ctttb","...ttbb","....bb");
            layer(blocks, 2,-3,"c","c","....bb",".....tb","......tb","......tbb","......bbb",".......b");
        } else {
            layer(blocks,-1,-5,"w","ww","www","www","www","www","www","ww","ww","w","w");
            layer(blocks,0,-6,"s","ss","sss","sse","sss","ssst","hssst","sssstt","sssttt","ss...tt","ss","s","s","t","t");
            layer(blocks,1,-4,"s","ss","ss","ss","..","ss","ss","s","s","s","s","..","t","t");
            layer(blocks,2,1,"t","t","t","t","..","..","..","..","t","t");
            layer(blocks,3,2,"t","t","..","..","..","..","..","..","t");
            layer(blocks,-1,7,"t","t");
            layer(blocks,-2,8,"t","t");
        }
        return blocks;
    }

    private static void layer(Map<BlockPos,Block> result, int y, int z, String... rows) {
        for (String row : rows) {
            for (int x=0;x<row.length();x++) {
                Block b = switch (row.charAt(x)) {
                    case 'c' -> Blocks.CYAN_CONCRETE;
                    case 't' -> Blocks.BLUE_TERRACOTTA;
                    case 's' -> Blocks.LIGHT_BLUE_TERRACOTTA;
                    case 'w' -> Blocks.WHITE_CONCRETE;
                    case 'b' -> Blocks.BLUE_CONCRETE;
                    case 'o' -> Blocks.ORANGE_CONCRETE;
                    case 'e' -> Blocks.BLACK_CONCRETE;
                    case 'h' -> SableLife.HEART.get();
                    default -> null;
                };
                if (b != null) for (int sign : new int[]{1,-1}) result.put(new BlockPos(sign*x,y,z),b);
            }
            z++;
        }
    }

    private static HeartBlockEntity roundTrip(GameTestHelper h, boolean bird, BlockPos center) throws Exception {
        var level = h.getLevel();
        var pos = center.south(64).above(28);
        level.getChunkAt(pos);
        var shape = shape(bird);
        var input = new ArrayList<BlockPos>();
        shape.forEach((offset,block) -> {
            input.add(pos.offset(offset));
            level.setBlock(pos.offset(offset),block.defaultBlockState(),2);
        });
        var seed = SubLevelAssemblyHelper.assembleBlocks(level,pos,input,
                new BoundingBox3i(pos.getX()-8,pos.getY()-2,pos.getZ()-6,pos.getX()+8,pos.getY()+3,pos.getZ()+10));
        var core = (HeartBlockEntity)level.getBlockEntity(seed.getPlot().getCenterBlock());
        int index = core.wireless().add();
        core.wireless().channel(index).set(6,3);
        core.wireless().channel(index).set(0,1);
        var m = core.modules().add(VirtualModule.ALTITUDE);
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        if (!bird) m.edit("altMode",3,""); // The bird exercises the default ground reference.
        m.edit("altAhead",bird ? 1 : 0,"");
        m.edit("altMedium",bird ? 1 : 2,"");
        m.edit("altBob",1,"");
        m.edit("altDepth",6,"");
        m.edit("altClearance",10,"");
        // Fins and off-center thrust create torque. Keep pitching from moving the nose off target.
        var trim = core.modules().add("hover_anchor");
        trim.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        for (String key : List.of("hoverX","hoverY","hoverZ")) trim.edit(key,0,"");
        trim.edit("hoverYaw",bird ? 1 : 0,"");
        trim.edit("hoverPitch",1,"");
        trim.edit("hoverRoll",1,"");
        // The player can test approach speed after choosing a clear lane. No motion on import.
        var drive = core.modules().add("propulsion");
        drive.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        drive.edit("propMode",1,"");
        drive.edit("propStrength",3000,"");
        drive.edit("propLimit",1,"");
        drive.edit("propMaxSpeed",2,"");
        drive.edit("interval",0,"");
        drive.edit("enabled",0,"");
        var sensor = core.modules().add("contact_sensor");
        sensor.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().north(bird ? 5 : 6),Direction.NORTH)));
        sensor.edit("sensorChannel",1,"");
        sensor.edit("contactMethod",1,"");
        sensor.edit("contactDetectStructures",1,"");
        sensor.edit("rayOutput",2,"");
        var raw = SableBlueprintExporter.exportSelected(level,ModuleArena.corePosition(core),List.of(seed.getUniqueId())).save();
        var file = Path.of(bird ? "Kingfisher.nbt" : "Reef-Shark.nbt");
        NbtIo.writeCompressed(raw,file);
        var saved = NbtIo.readCompressed(file,NbtAccounter.create(8*1024*1024));
        var template = SpawnTemplateBridge.inspect(saved).template();
        var spawn = PhotomancyRespawnBridge.createSpawn(template,new CompoundTag(),center.getCenter(),new Quaterniond());
        h.assertTrue("DONE".equals(spawn.step(level)),"Spawn failed");
        var loaded = spawn.heart(level);
        var modules = loaded.modules().all();
        h.assertTrue(modules.size()==4 && !modules.get(2).enabled() && modules.getFirst().value("altBob")==1 && modules.getFirst().value("altMode")== (bird?2:3)
                && modules.getFirst().value("altAhead")== (bird?1:0) && modules.getLast().value("rayOutput")==2,"Blueprint fields");
        loaded.tryActivate(TestActors.creative(level));
        h.assertTrue(loaded.operational(),"Blueprint did not activate");
        for (var item : modules) if (item.enabled()) h.assertTrue(HeartModules.status(item,loaded).equals("valid"),"Invalid mark "+HeartModules.status(item,loaded));
        System.out.println("ALTITUDE_BLUEPRINT "+file.toAbsolutePath()+" blocks="+shape.size()+" at "+point(loaded));
        return loaded;
    }

    private static Vec3 point(HeartBlockEntity h) { return h.modules().all().getFirst().anchors().getFirst().world(h,false); }

    @GameTest(template="combat",batch="altitude_blueprints",timeoutTicks=520)
    public static void exportReloadAndFly(GameTestHelper h) throws Exception {
        var level=h.getLevel();
        var base=h.absolutePos(new BlockPos(4,22,4));
        var air=base.above(6);
        var sea=base.east(36).above(5);
        for (var p : List.of(air,sea)) {
            for (int x=-13;x<=13;x+=8) for (int z=-25;z<=20;z+=8) {
                var cell=p.offset(x,0,z);
                level.setChunkForced(cell.getX()>>4,cell.getZ()>>4,true);
                level.getChunkAt(cell);
            }
            for(int x=-12;x<=12;x++) for(int z=-22;z<=17;z++) {
                var floor=new BlockPos(p.getX()+x,base.getY(),p.getZ()+z);
                level.setBlock(floor,Blocks.STONE.defaultBlockState(),2);
                boolean edge=Math.abs(x)==12||z==-22||z==17;
                if(p==sea || z==-19) for(int y=1;y<=15;y++)
                    level.setBlock(floor.above(y),(edge || z==-19 ? Blocks.GLASS : Blocks.WATER).defaultBlockState(),2);
            }
        }
        var bird=roundTrip(h,true,air);
        var shark=roundTrip(h,false,sea);
        // Only the test fixture injects steering. Keep the exported sample idle on import.
        var trim=shark.modules().all().get(1);
        h.assertTrue(trim.value("hoverYaw")==0 && trim.value("hoverPitch")==1 && trim.value("hoverRoll")==1,
                "Blueprint lost independent locks");
        var turn=shark.modules().add("signal_turn");
        turn.anchors(trim.anchors());
        turn.edit("turnSpeed",180,"");
        for(int n=0;n<2;n++){
            int channel=shark.wireless().add();
            shark.wireless().channel(channel).set(6,3);
            shark.wireless().channel(channel).set(0,1);
            turn.edit(n==0?"turnLeftChannel":"turnRightChannel",channel+1,"");
        }
        turn.edit("turnUpChannel",2,"");
        turn.edit("turnClockwiseChannel",3,"");
        shark.modules().changed();
        double[] min={999,999},max={-999,-999};
        for(int tick=1;tick<=440;tick++) {
            int t=tick;
            h.runAfterDelay(t,()->{
                int i=0;
                for(var core:List.of(bird,shark)){
                    double y=point(core).y-base.getY();
                    if(t%40==0||t==1)System.out.printf(Locale.ROOT,"ALTITUDE_CHECK t=%d bird=%b y=%.3f power=%d z=%.1f%n",t,i==0,y,core.wireless().output(0),point(core).z);
                    if(t==150){
                        var body=(ServerSubLevel)Sable.HELPER.getContaining(level,core.getBlockPos());
                        SubLevelPhysicsSystem.get(level).getPipeline().addLinearAndAngularVelocity(body,new Vector3d(0,i==0?-4:4,0),new Vector3d());
                    }
                    if(t>225 && t<=360){min[i]=Math.min(min[i],y);max[i]=Math.max(max[i],y);}
                    i++;
                }
                if(t==240 || t==260 || t==300 || t==320) {
                    int channel=t==260 ? 2 : t==320 ? -1 : 1;
                    shark.wireless().programOutputs("shark_steering",channel<0?Map.of():Map.of(channel,15));
                }
                if(t>=240 && t<=350) {
                    var pose=new Quaterniond(trim.anchors().getFirst().body(shark).logicalPose().orientation());
                    var nose=pose.transform(new Vector3d(0,0,-1));
                    var up=pose.transform(new Vector3d(0,1,0));
                    h.assertTrue(up.y>.998,"Shark tilted during turn at "+t+": "+up);
                    if (t==250 || t==290 || t==340) {
                        System.out.println("SHARK_TURN t="+t+" nose="+nose+" up="+up+" y="+(point(shark).y-base.getY()));
                        h.assertTrue(t==250 ? nose.x<-.92 : t==290 ? nose.x>.92 : nose.z<-.98,
                                "Wrong underwater bearing at "+t+": "+nose);
                    }
                }
                if(t==360){
                    System.out.println("ALTITUDE_RANGE "+Arrays.toString(min)+" "+Arrays.toString(max));
                    h.assertTrue(min[0]>9.7 && max[0]<12.3 && max[0]-min[0]>.5,"Bird did not settle and bob");
                    h.assertTrue(min[1]>8.5 && max[1]<11.3 && max[1]-min[1]>.5,"Shark did not settle and bob");
                    h.assertTrue(bird.wireless().output(0)>0 && shark.wireless().output(0)>0,"Nose ray did not reach glass");
                    for(int z=7;z<=16;z++)for(int x=-5;x<=5;x++)
                        level.setBlock(base.offset(x,3,-z),Blocks.STONE.defaultBlockState(),2);
                    for (var core : List.of(bird,shark)) {
                        core.modules().all().get(2).edit("enabled",1,"");
                        core.modules().changed();
                    }
                }
                if(t==380) {
                    // Check both before the tall wall enters the bird's look-ahead samples.
                    h.assertTrue(bird.wireless().output(0)>4 && shark.wireless().output(0)>5,"Approach did not increase signal");
                }
                if(t==440) {
                    h.assertTrue(point(bird).z<air.getZ()-3 && point(shark).z<sea.getZ()-3,"Drive did not move both blueprints");
                    h.assertTrue(point(bird).y-base.getY()>12.5,"Bird did not climb before the ridge");
                    h.assertTrue(shark.wireless().output(0)>9,"Shark lost the wall");
                    if (point(bird).y-base.getY()>16.5) h.assertTrue(bird.wireless().output(0)==0,"Signal stayed high above wall");
                    h.succeed();
                }
            });
        }
    }
}
