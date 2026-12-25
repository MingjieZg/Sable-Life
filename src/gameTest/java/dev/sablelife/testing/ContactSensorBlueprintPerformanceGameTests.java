package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

@GameTestHolder("sablelife_contact_blueprint_perf_tests") @PrefixGameTestTemplate(false)
@EventBusSubscriber(modid="sablelife_tests")
public final class ContactSensorBlueprintPerformanceGameTests {
    private record Item(HeartBlockEntity core,ServerSubLevel body,Vector3d position){}
    private static final List<Item> items=new ArrayList<>();private static final List<Double> samples=new ArrayList<>();
    private static final boolean TRAVEL = Boolean.getBoolean("sablelife.altitudeTravelPerf");
    private static final boolean STEP = Boolean.getBoolean("sablelife.stepPerformance");
    private static final boolean STEP_LEDGE = STEP && Boolean.getBoolean("sablelife.stepLedge");
    private static final int OBSTACLE_DISTANCE = Integer.getInteger("sablelife.obstaclePerformance", 0);
    private static final List<BlockPos> testChunks = new ArrayList<>();
    private static boolean altitude;
    private static int limited, measured;
    private static boolean active;private static int age;private static long begin;private static double setup,placeMax,placeSum,generationTick;private static GameTestHelper helper;
    @GameTest(template="combat",batch="contact_blueprint_perf",timeoutTicks=500)
    public static void ThirtyTwoBlueprintPlacementsAndLiveContactQueries(GameTestHelper h){
        runScenario(h,false);
    }
    static void runScenario(GameTestHelper h, boolean useAltitude) {
        altitude=useAltitude;
        items.clear();
        samples.clear();
        testChunks.clear();
        age=limited=measured=0;
        placeMax=placeSum=0;
        var level=h.getLevel();long start=System.nanoTime();var pos=h.absolutePos(new BlockPos(4,45,4));level.setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());
        var seed=SubLevelAssemblyHelper.assembleBlocks(level,pos,List.of(pos),new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX(),pos.getY(),pos.getZ()));var source=(HeartBlockEntity)level.getBlockEntity(seed.getPlot().getCenterBlock());
        if(VirtualModule.supportsType("contact_sensor")){
            int channel=source.wireless().add();source.wireless().channel(channel).set(6,3);source.wireless().channel(channel).set(0,1);
            for(int n=0;n<8;n++){var m=source.modules().add("contact_sensor");m.anchors(List.of(ModuleAnchor.create(source,source.getBlockPos(),Direction.SOUTH)));m.edit("sensorChannel",1,"");m.edit("startDistance",3,"");for(String key:List.of("contactSizeX","contactSizeY","contactSizeZ"))m.edit(key,2,"");m.edit("contactDetectStructures",1,"");m.edit("contactDetectMobs",1,"");m.edit("contactDetectProjectiles",1,"");}
        }
        if (OBSTACLE_DISTANCE > 0) {
            // The same loaded, empty lane for both probe lengths and both builds.
            // A one-time lookup alone lets the far end unload during warm-up.
            for (int x = 0; x <= 112; x += 8) for (int z = 16; z <= 40; z += 8) {
                var column = h.absolutePos(new BlockPos(x,45,z));
                if (level.setChunkForced(column.getX() >> 4, column.getZ() >> 4, true)) testChunks.add(column);
                level.getChunkAt(column);
            }
            var action = source.modules().add("wireless_redstone");
            var table = source.modules().add("move_set");
            var set = table.moveSet();
            h.assertTrue(set.edit("add",0,"",source.modules())
                    && set.edit("action_add",0,"0|" + action.id(),source.modules())
                    && set.edit("dispatchObstacle",1,"0",source.modules())
                    && set.edit("dispatchObstacleDistance",OBSTACLE_DISTANCE,"0",source.modules()),"Obstacle fixture");
            var mark = new CompoundTag();
            var forward = new CompoundTag(); forward.putDouble("X", 1);
            var up = new CompoundTag(); up.putDouble("Y", 1);
            mark.put("Forward", forward);
            mark.put("Up", up);
            var moves = set.save();
            moves.getCompound(0).getCompound("Config").put("ObstacleMark",mark);
            set.load(moves);
        }
        if (Boolean.getBoolean("sablelife.targetGatePerf")) {
            var modules = source.modules();
            var table = modules.add("move_set");
            var set = table.moveSet();
            for (String row : List.of("0","1")) {
                var action = modules.add("wireless_redstone");
                boolean priority = row.equals("0");
                h.assertTrue(set.edit("add",0,"",modules)
                        && set.edit("action_add",0,row+"|"+action.id(),modules)
                        && set.edit("target",0,row,modules)
                        && set.edit("dispatchStageLimit",64,row,modules)
                        && set.edit("dispatchRepeat",1,row,modules)
                        && set.edit("dispatchCooldown",0,row,modules), "Target check fixture");
                if (priority) h.assertTrue(set.edit("dispatchTargetGate",1,row,modules)
                        && set.edit("selection_mode",1,row,modules)
                        && set.edit("dispatchInterrupt",1,row,modules),"Target interrupt fixture");
                else if (Boolean.getBoolean("sablelife.absentPerf"))
                    h.assertTrue(set.edit("dispatchTargetGate",3,row,modules),"No-target patrol fixture");
            }
        }
        if (Boolean.getBoolean("sablelife.angularPerf")) {
            var pin = source.modules().add("hover_anchor");
            pin.anchors(List.of(ModuleAnchor.create(source,source.getBlockPos(),Direction.NORTH)));
            pin.edit("hoverMode",1,"");
            pin.edit("hoverRotation",1,"");
            pin.edit("hoverStrength",80,"");
            pin.edit("hoverDamping",8,"");
            pin.edit("hoverAngle",15,""); // Old builds retain their rigid rotation locks.
        }
        if (STEP && VirtualModule.supportsType("step_assist")) {
            var step = source.modules().add("step_assist");
            if (Boolean.getBoolean("sablelife.physicalStep")) h.assertTrue(step.edit("stepLift",1,""),"Physical step mode missing");
        }
        if (altitude) {
            for (var m:source.modules().all()) {
                m.edit("contactMethod",1,"");
                m.edit("rayOutput",2,"");
            }
            var control=source.modules().add(VirtualModule.ALTITUDE);
            control.anchors(List.of(ModuleAnchor.create(source,source.getBlockPos(),Direction.UP)));
            control.edit("altMode",2,"");
            control.edit("altBob",1,"");
            control.edit("altAhead",1,"");
        }
        if (TRAVEL && altitude) {
            var drive=source.modules().add("linear_movement");
            drive.anchors(List.of(ModuleAnchor.create(source,source.getBlockPos(),Direction.NORTH)));
            drive.edit("trigger",0,"");
            drive.edit("linearMode",1,"");
            drive.edit("moveGravity",0,"");
            drive.edit("chargeTime",0,"");
            drive.edit("travelSpeed",1,"");
            drive.edit("moveDistance",32,"");
            var gyro=source.modules().add("gyroscope");
            gyro.anchors(drive.anchors());
            gyro.edit("gyroTilt",5,"");
            h.assertTrue(ModuleGyroscope.calibrate(source,gyro),"Cannot calibrate travel fixture");
        }
        if (Boolean.getBoolean("sablelife.releasePerf")) source.limbCleanup().edit("limbCleanupMode",2);
        if (Boolean.getBoolean("sablelife.pilotPerf")) {
            for (int i=0;i<4;i++) {
                var pilot = source.modules().add(VirtualModule.MOB_MODEL);
                pilot.anchors(List.of(ModuleAnchor.create(source,source.getBlockPos(),Direction.UP)));
                pilot.edit("pilotBox",1,"");
                pilot.edit("modelX",i-1.5,"");
            }
        }
        var template=dev.sablelife.compat.photomancy.SpawnTemplateBridge.inspect(dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter.exportSelected(level,ModuleArena.corePosition(source),List.of(seed.getUniqueId())).save()).template();
        for(int i=0;i<32;i++){
            var center=h.absoluteVec(new Vec3(5+i%8*6,45,20+i/8*6));var block=BlockPos.containing(center);level.setChunkForced(block.getX()>>4,block.getZ()>>4,true);level.getChunkAt(block);long place=System.nanoTime();
            if (STEP_LEDGE) {
                // Repeat the same approach to a one-block ledge every cycle, including floor contact.
                for (int x=-2; x<=2; x++) level.setBlockAndUpdate(block.offset(x,-1,0),
                        net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(block.east(2),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                center=Vec3.atCenterOf(block);
            }
            var build=dev.sablelife.compat.photomancy.PhotomancyRespawnBridge.createSpawn(template,new CompoundTag(),center,new Quaterniond());h.assertTrue(build.step(level).equals("DONE"),"Benchmark native blueprint failed");double ms=(System.nanoTime()-place)/1e6;placeMax=Math.max(placeMax,ms);placeSum+=ms;
            var core=build.heart(level);core.tryActivate(TestActors.creative(level));h.assertTrue(core.operational(),"Benchmark blueprint activation failed");var body=(ServerSubLevel)dev.ryanhcode.sable.Sable.HELPER.getContaining(level,core.getBlockPos());items.add(new Item(core,body,new Vector3d(body.logicalPose().position())));
            if (Boolean.getBoolean("sablelife.pilotPerf")) {
                core.modules().damageBoxes.tick(core);
                h.assertTrue(core.modules().damageBoxes.entities().size()==4,"Missing pilot receivers");
            }
        }
        setup=(System.nanoTime()-start)/1e6;helper=h;active=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)public static void pre(ServerTickEvent.Pre e){begin=System.nanoTime();}
    @SubscribeEvent(priority=EventPriority.LOWEST)public static void post(ServerTickEvent.Post e){
        if(!active)return;double ms=(System.nanoTime()-begin)/1e6;if(age==0)generationTick=ms;var pipeline=SubLevelPhysicsSystem.get(helper.getLevel()).getPipeline();
        for(var item:items){pipeline.resetVelocity(item.body);var destination = STEP ? new Vector3d(item.position).add(Math.sin(age * .1), 0, 0) : item.position;
            pipeline.teleport(item.body,destination,TRAVEL && altitude
                    ? new Quaterniond().rotateZ(Math.toRadians(30)) : new Quaterniond());}
        if(++age>100&&age<=400)samples.add(ms);
        // Sample after the timed section, every tenth tick. An idle sensor is not a completed query.
        if (age > 100 && age % 10 == 0) {
            for (var item : items) for (var m : item.core.modules().all()) {
                if (!m.type().equals("contact_sensor")) continue;
                var result = item.core.modules().contactSensor.snapshot(m.id());
                if (result.contains("Limited")) {
                    measured++;
                    if (result.getBoolean("Limited")) limited++;
                }
            }
        }
        if (OBSTACLE_DISTANCE > 0 && age > 100 && age % 10 == 0) {
            try {
                var scheduler = HeartModules.class.getDeclaredField("moveSets");
                var queries = ModuleMoveSet.class.getDeclaredField("obstacleResults");
                scheduler.setAccessible(true);
                queries.setAccessible(true);
                for (var item : items) {
                    var results = (Map<?,?>) queries.get(scheduler.get(item.core.modules()));
                    helper.assertTrue(results.size() == 1 && results.containsValue(0), "Incomplete obstacle scan " + results);
                }
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }
        if (age==400 && TRAVEL && altitude) {
            for (var item:items) {
                var rows=item.core.modules().snapshot(item.core,true).getList("Modules",10);
                helper.assertTrue(rows.getCompound(9).getString("MovementPhase").equals("travelling"),
                        "Travel fixture stopped early");
            }
            var rows=items.getFirst().core.modules().snapshot(items.getFirst().core,true).getList("Modules",10);
            System.out.println("TRAVEL_CONTROLLERS altitude="+rows.getCompound(8).getString("AltitudeState")
                    +" gyro="+rows.getCompound(10).getString("GyroState"));
        }
        if(age!=400)return;var sorted=samples.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        System.out.printf(Locale.ROOT,(altitude?"ALTITUDE_BLUEPRINT_PERF ":"CONTACT_BLUEPRINT_PERF ")+"{\"cores\":32,\"sensors\":%d,\"samples\":%d,\"setupMs\":%.6f,\"generationTickWindowMs\":%.6f,\"placementMeanMs\":%.6f,\"placementMaxMs\":%.6f,\"meanMspt\":%.6f,\"p95Mspt\":%.6f,\"maxMspt\":%.6f}%n",VirtualModule.supportsType("contact_sensor")?256:0,sorted.length,setup,generationTick,placeSum/32,placeMax,Arrays.stream(sorted).average().orElseThrow(),sorted[284],sorted[299]);
        System.out.println("CONTACT_SAMPLES measured=" + measured + " limited=" + limited);
        active=false;
        for(var item:items)item.core.resetForCreative(TestActors.creative(helper.getLevel()));
        if (VirtualModule.supportsType("contact_sensor")) helper.assertTrue(measured==256*30,
                "Expected all sensor samples, got " + measured);
        for (var column : testChunks)
            helper.getLevel().setChunkForced(column.getX() >> 4, column.getZ() >> 4, false);
        helper.succeed();
    }
}
