package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.List;
import static dev.sablelife.testing.ContactSensorGameTests.*;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class VelocitySensorGameTests {
    private static VirtualModule mark(HeartBlockEntity c, BlockPos pos, int axis, int channel) {
        var m = c.modules().add("velocity_sensor");
        m.anchors(List.of(ModuleAnchor.create(c,pos,Direction.NORTH)));
        m.edit("sensorChannel",channel,"");
        m.edit("velAxis",axis,"");
        m.edit("trigger",0,"");
        return m;
    }

    private static void displacementOnly(VirtualModule m) {
        m.edit("velEnabled",0,"");
        m.edit("velDisplacement",1,"");
        m.edit("dispChannel",m.value("sensorChannel"),"");
    }

    @GameTest(template="combat",batch="velocity_wall")
    public static void displacementWallAndSwitches(GameTestHelper h) {
        var c=core(h,SableLife.HEART.get(),3);
        var sensor=mark(c,c.getBlockPos(),0,1);
        var moving=mark(c,c.getBlockPos(),0,2);
        for(var m:List.of(sensor,moving)){
            displacementOnly(m);
            m.edit("dispAxis",1,"");
            m.edit("dispTime",10,"");
        }
        moving.edit("dispCompare",1,"");
        var old=sensor.save();
        old.getCompound("Settings").getAllKeys().removeIf(k->k.startsWith("disp") || k.equals("velDisplacement") || k.equals("velEnabled"));
        var legacy=VirtualModule.load(old);
        h.assertTrue(legacy.value("velEnabled")==1 && legacy.value("velDisplacement")==0 && legacy.value("dispTime")==20
                && legacy.anchors().equals(sensor.anchors()),"legacy settings");
        var saved=VirtualModule.load(VirtualModule.load(sensor.save()).save());
        h.assertTrue(saved.value("dispTime")==10 && saved.value("velDisplacement")==1,"reload");
        activate(h,c);
        var body=PhysicsModuleSupport.frame(c,sensor).body();
        var physics=SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
        var start=new Vector3d(body.logicalPose().position());
        var wall=BlockPos.containing(start.x,start.y,start.z).east(4);
        for(int y=-5;y<3;y++)h.getLevel().setBlockAndUpdate(wall.above(y),Blocks.STONE.defaultBlockState());
        for(int i=1;i<=48;i++){
            int step=i;
            h.runAfterDelay(i,()->{
                // Feed a repeatable approach, then alternating offsets against the wall.
                double x=step<=15?step*.18:3-(step%2)*.12;
                physics.teleport(body,new Vector3d(start).add(x,0,0),new Quaterniond());
                physics.resetVelocity(body);
            });
        }
        h.runAfterDelay(8,()->h.assertTrue(c.wireless().output(0)==0 && c.wireless().output(1)==0,"early output"));
        h.runAfterDelay(14,()->h.assertTrue(c.wireless().output(0)==0 && c.wireless().output(1)==15,"moving"));
        h.runAfterDelay(28,()->{
            h.assertTrue(c.wireless().output(0)==15 && c.wireless().output(1)==0,"wall jitter");
            sensor.edit("enabled",0,"");
        });
        h.runAfterDelay(31,()->{
            h.assertTrue(c.wireless().output(0)==0,"disabled");
            sensor.edit("enabled",1,"");
        });
        h.runAfterDelay(37,()->h.assertTrue(c.wireless().output(0)==0,"stale samples"));
        h.runAfterDelay(45,()->{
            h.assertTrue(c.wireless().output(0)==15,"restart");
            c.wireless().master(false);
            c.wireless().master(true);
        });
        h.runAfterDelay(48,()->{
            h.assertTrue(c.wireless().output(0)==0,"wireless restart");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="velocity_push")
    public static void sustainedPushAndTrigger(GameTestHelper h) {
        var c=core(h,SableLife.HEART.get(),3);
        var m=mark(c,c.getBlockPos(),0,2);
        displacementOnly(m);
        m.edit("dispAxis",1,"");
        m.edit("trigger",2,"");
        m.edit("channel",1,"");
        var body=PhysicsModuleSupport.frame(c,m).body();
        var physics=SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
        var start=new Vector3d(body.logicalPose().position());
        var a=BlockPos.containing(start.x,start.y,start.z);
        for(int z=-2;z<=2;z++){
            for(int x=-1;x<=5;x++)h.getLevel().setBlockAndUpdate(a.offset(x,-1,z),Blocks.STONE.defaultBlockState());
            for(int y=0;y<=3;y++)h.getLevel().setBlockAndUpdate(a.offset(5,y,z),Blocks.STONE.defaultBlockState());
        }
        activate(h,c);
        c.wireless().programOutputs("test",java.util.Map.of(0,15));
        for(int tick=2;tick<=83;tick++){
            h.runAfterDelay(tick,()->{
                physics.resetVelocity(body);
                physics.addLinearAndAngularVelocity(body,new Vector3d(5,0,0),new Vector3d());
            });
        }
        h.runAfterDelay(23,()->{
            double dx=body.logicalPose().position().x()-start.x;
            h.assertTrue(dx>1 && c.wireless().output(1)==0,"Approach "+dx);
        });
        h.runAfterDelay(50,()->{
            double dx=body.logicalPose().position().x()-start.x;
            h.assertTrue(Math.abs(dx-4)<.35 && c.wireless().output(1)==15,"Blocked "+dx+" output "+c.wireless().output(1));
            c.wireless().programOutputs("test",java.util.Map.of());
        });
        h.runAfterDelay(55,()->{
            h.assertTrue(c.wireless().output(1)==0,"Trigger off");
            c.wireless().programOutputs("test",java.util.Map.of(0,15));
        });
        h.runAfterDelay(69,()->h.assertTrue(c.wireless().output(1)==0,"Restarted too soon"));
        h.runAfterDelay(80,()->{
            h.assertTrue(c.wireless().output(1)==15,"Did not rearm");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="velocity_dual")
    public static void simultaneousAndIndependent(GameTestHelper h) {
        var c=core(h,SableLife.HEART.get(),3);
        var m=mark(c,c.getBlockPos(),1,1);
        m.edit("velLimit",0,"");
        m.edit("sensorPower",6,"");
        m.edit("velDisplacement",1,"");
        m.edit("dispTime",4,"");
        m.edit("dispAxis",1,"");
        m.edit("dispPower",11,"");
        m.edit("dispChannel",2,"");
        h.assertTrue(!m.edit("dispChannel",1.5,"") && !m.edit("dispPower",16,""),"Invalid settings accepted");
        var copy=VirtualModule.load(m.save());
        h.assertTrue(ModuleConnections.endpoints(List.of(copy)).size()==2,"Missing channel link");
        copy.wirelessChannelDeleted(0);
        h.assertTrue(copy.value("sensorChannel")==0 && copy.value("dispChannel")==1,"Channel remapping");
        var tag=m.save();
        var old=tag.getCompound("Settings");
        old.remove("velEnabled"); old.remove("dispChannel"); old.remove("dispPower");
        var migrated=VirtualModule.load(VirtualModule.load(tag).save());
        h.assertTrue(migrated.value("velEnabled")==0 && migrated.value("velDisplacement")==1
                && migrated.value("dispChannel")==1 && migrated.value("dispPower")==6
                && migrated.value("sensorChannel")==0,"582 migration");
        activate(h,c);
        java.util.function.BiConsumer<Integer,Integer> check=(v,d)->{
            int a=c.wireless().output(0),b=c.wireless().output(1);
            h.assertTrue(a==v && b==d,"Expected "+v+"/"+d+" got "+a+"/"+b);
        };
        h.runAfterDelay(3,()->check.accept(6,0));
        h.runAfterDelay(9,()->{check.accept(6,11);m.edit("velEnabled",0,"");});
        h.runAfterDelay(12,()->{check.accept(0,11);m.edit("velDisplacement",0,"");});
        h.runAfterDelay(15,()->{check.accept(0,0);m.edit("velEnabled",1,"");});
        h.runAfterDelay(19,()->{check.accept(6,0);m.edit("velDisplacement",1,"");});
        h.runAfterDelay(21,()->check.accept(6,0));
        h.runAfterDelay(26,()->{check.accept(6,11);m.edit("dispChannel",1,"");});
        h.runAfterDelay(29,()->{check.accept(11,0);m.edit("dispChannel",0,"");});
        h.runAfterDelay(32,()->{check.accept(6,0);m.edit("sensorChannel",0,"");m.edit("dispChannel",2,"");});
        h.runAfterDelay(39,()->{check.accept(0,11);h.succeed();});
    }

    @GameTest(template="combat",batch="velocity_axes")
    public static void rotatedLocalAndWorldSignals(GameTestHelper h) {
        var c = core(h,SableLife.HEART.get(),3);
        var local = mark(c,c.getBlockPos(),6,1);
        local.edit("velDirection",2,"");
        local.edit("velOutput",1,"");
        local.edit("velFull",10,"");
        var world = mark(c,c.getBlockPos(),1,2);
        world.edit("velDirection",1,"");
        world.edit("sensorPower",9,"");
        activate(h,c);
        var body = PhysicsModuleSupport.frame(c,local).body();
        var physics = SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
        h.runAfterDelay(4,()-> {
            physics.teleport(body,new Vector3d(body.logicalPose().position()),new Quaterniond().rotateY(Math.PI/2));
            physics.resetVelocity(body);
            physics.addLinearAndAngularVelocity(body,new Vector3d(4,0,0),new Vector3d());
        });
        h.runAfterDelay(9,()-> {
            int a=c.wireless().output(0), b=c.wireless().output(1);
            h.assertTrue(a==6 && b==9,"Expected 6 and 9, got "+a+" and "+b);
            physics.resetVelocity(body);
            physics.addLinearAndAngularVelocity(body,new Vector3d(-4,0,0),new Vector3d());
        });
        h.runAfterDelay(14,()-> {
            h.assertTrue(c.wireless().output(0)==0 && c.wireless().output(1)==0,"Reverse leaked through sign filter");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="velocity_cores")
    public static void channelsAndCoreModes(GameTestHelper h) {
        var a=core(h,SableLife.REDSTONE_CORE.get(),2);
        var b=core(h,SableLife.SURVIVAL_LIFE_CORE.get(),7);
        for (var c:List.of(a,b)) {
            var m=mark(c,c.getBlockPos(),0,1);
            m.edit("velCompare",1,"");
            m.edit("velLimit",3600,"");
            m.edit("velAxis",8,"");
            m.edit("sensorPower",1.2,"");
            var copy=VirtualModule.load(m.save());
            h.assertTrue(copy.value("velAxis")==0 && copy.value("sensorPower")==15 &&
                    copy.value("velLimit")==3600 && copy.anchors().equals(m.anchors()),"Bad validation or reload");
            h.assertTrue(copy.wirelessChannelDeleted(0) && copy.value("sensorChannel")==0,"Orphan output");
            activate(h,c);
        }
        h.runAfterDelay(7,()-> {
            for (var c:List.of(a,b)) {
                h.assertTrue(c.wireless().output(0)==15,"Missing output "+c.getBlockState());
                c.modules().all().getFirst().edit("enabled",0,"");
            }
        });
        h.runAfterDelay(11,()-> {
            h.assertTrue(a.wireless().output(0)==0 && b.wireless().output(0)==0,"Stale output");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="velocity_fast_restart")
    public static void restartSeparatesVelocitySamples(GameTestHelper h) {
        var c=core(h,SableLife.REDSTONE_CORE.get(),3);
        var m=mark(c,c.getBlockPos(),1,1);
        m.edit("velLimit",8,"");
        activate(h,c);
        var body=PhysicsModuleSupport.frame(c,m).body();
        var physics=SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
        h.runAfterDelay(4,()->{
            h.assertTrue(c.wireless().output(0)==0,"Unexpected lateral speed");
            c.wireless().master(false);
            physics.teleport(body,new Vector3d(body.logicalPose().position()).add(1,0,0),new Quaterniond());
            physics.resetVelocity(body);
            c.wireless().master(true);
        });
        h.runAfterDelay(5,()->h.assertTrue(c.wireless().output(0)==0,"Movement while off caused a speed spike"));
        h.runAfterDelay(7,()->physics.addLinearAndAngularVelocity(body,new Vector3d(12,0,0),new Vector3d()));
        h.runAfterDelay(10,()->{
            h.assertTrue(c.wireless().output(0)==15,"Fresh velocity missing");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="velocity_child")
    public static void independentSwivelSpeed(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(4,40,4));
        var joint = origin.east();
        var tip = joint.above();
        var bearing = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("simulated","swivel_bearing"));
        h.assertTrue(bearing != Blocks.AIR,"Native swivel fixture dependency missing");
        level.setBlockAndUpdate(origin,SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(joint,bearing.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.UP));
        level.setBlockAndUpdate(tip,Blocks.IRON_BLOCK.defaultBlockState());
        var root = SubLevelAssemblyHelper.assembleBlocks(level,origin,List.of(origin,joint,tip),
                new BoundingBox3i(origin.getX(),origin.getY(),origin.getZ(),tip.getX(),tip.getY(),tip.getZ()));
        var c = (HeartBlockEntity)level.getBlockEntity(root.getPlot().getCenterBlock());
        var controller = level.getBlockEntity(c.getBlockPos().east());
        // Leave the swivel free so an impulse on the child does not drive the whole chassis.
        var option = controller.getClass().getDeclaredField("lockedDefaultOption");
        option.setAccessible(true);
        var setting = option.get(controller);
        var mode = Class.forName(controller.getClass().getName()+"$LockingSetting");
        int unlocked = ((Enum<?>)mode.getField("UNLOCKED_ALWAYS").get(null)).ordinal();
        setting.getClass().getMethod("setValue",int.class).invoke(setting,unlocked);
        controller.getClass().getMethod("assemble").invoke(controller);
        h.assertTrue(dev.ryanhcode.sable.api.SubLevelHelper.getConnectedChain(root).size()>1,"Swivel did not create a logical child structure");
        var child = (ServerSubLevel)SubLevelHelper.getConnectedChain(root).stream().filter(part->part!=root).findFirst().orElseThrow();
        for(int i=0;i<4;i++) {
            int ch=c.wireless().add();
            c.wireless().channel(ch).set(6,3);
            c.wireless().channel(ch).set(0,1);
        }
        var m=mark(c,child.getPlot().getCenterBlock(),7,1);
        var parent=mark(c,c.getBlockPos(),7,2);
        var childDistance=mark(c,child.getPlot().getCenterBlock(),0,3);
        var rootDistance=mark(c,c.getBlockPos(),0,4);
        for(var d:List.of(childDistance,rootDistance)){
            displacementOnly(d);
            d.edit("dispTime",4,"");
            d.edit("dispAxis",1,"");
            d.edit("dispCompare",1,"");
            d.edit("dispLimit",.15,"");
        }
        m.edit("velLimit",60,"");
        parent.edit("velLimit",60,"");
        activate(h,c);
        var physics=SubLevelPhysicsSystem.get(level).getPipeline();
        h.runAfterDelay(5,()->physics.addLinearAndAngularVelocity(child,new Vector3d(),new Vector3d(0,4,0)));
        h.runAfterDelay(9,()-> {
            h.assertTrue(c.wireless().output(0)==15 && c.wireless().output(1)==0,
                    "Child/root "+c.wireless().output(0)+"/"+c.wireless().output(1)+" angular "+child.latestAngularVelocity+" "+root.latestAngularVelocity);
            h.assertTrue(c.wireless().output(2)==15 && c.wireless().output(3)==0,
                    "Swivel face displacement child/root "+c.wireless().output(2)+"/"+c.wireless().output(3));
            childDistance.anchors(List.of());
            m.anchors(List.of());
        });
        h.runAfterDelay(13,()->{
            h.assertTrue(c.wireless().output(0)==0 && c.wireless().output(2)==0,"Missing mark left a signal");
            h.succeed();
        });
    }
}
