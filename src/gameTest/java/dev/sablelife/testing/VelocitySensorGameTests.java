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
        for(int i=0;i<2;i++) {
            int ch=c.wireless().add();
            c.wireless().channel(ch).set(6,3);
            c.wireless().channel(ch).set(0,1);
        }
        var m=mark(c,child.getPlot().getCenterBlock(),7,1);
        var parent=mark(c,c.getBlockPos(),7,2);
        m.edit("velLimit",60,"");
        parent.edit("velLimit",60,"");
        activate(h,c);
        var physics=SubLevelPhysicsSystem.get(level).getPipeline();
        h.runAfterDelay(5,()->physics.addLinearAndAngularVelocity(child,new Vector3d(),new Vector3d(0,4,0)));
        h.runAfterDelay(9,()-> {
            h.assertTrue(c.wireless().output(0)==15 && c.wireless().output(1)==0,
                    "Child/root "+c.wireless().output(0)+"/"+c.wireless().output(1)+" angular "+child.latestAngularVelocity+" "+root.latestAngularVelocity);
            m.anchors(List.of());
        });
        h.runAfterDelay(13,()->{
            h.assertTrue(c.wireless().output(0)==0,"Missing mark left a signal");
            h.succeed();
        });
    }
}
