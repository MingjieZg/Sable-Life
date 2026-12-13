package dev.sablelife.testing;

import dev.sablelife.module.*;

import dev.sablelife.SableLife;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.List;

@GameTestHolder("sablelife_altitude_tests")
@PrefixGameTestTemplate(false)
public final class AltitudeQueryGameTests {
    @GameTest(template="combat",batch="altitude_columns")
    public static void lookAheadWaterCeilingAndToggles(GameTestHelper h) {
        var level=h.getLevel();
        var p=h.absolutePos(new BlockPos(2,29,4));
        var m=new VirtualModule(VirtualModule.ALTITUDE);
        h.assertTrue(m.value("altBob")==0 && m.value("altAhead")==0,"Both opt-ins should be off");
        m.edit("altMode",2,"");
        var velocity=new Vec3(3,0,0);
        level.setBlock(p.below(4),Blocks.STONE_SLAB.defaultBlockState(),2);
        level.setBlock(p.east(4),Blocks.STONE.defaultBlockState(),2);
        double low=p.getY()-3.5;
        h.assertTrue(AltitudeEnvironment.ground(level,p.getCenter(),velocity,m)==low,"Lower slab height");
        m.edit("altAhead",1,"");
        h.assertTrue(AltitudeEnvironment.ground(level,p.getCenter(),velocity,m)==p.getY()+1,"Rising terrain missed");
        h.assertTrue(AltitudeEnvironment.ground(level,p.getCenter(),Vec3.ZERO,m)==low,"Stationary look-ahead");
        h.assertTrue(AltitudeEnvironment.ground(level,p.getCenter(),velocity.scale(-1),m)==low,"Wrong travel direction");
        h.assertTrue(!ModuleAltitude.visible(m,"altPeriod") && ModuleAltitude.visible(m,"altAheadRange"),"Switch visibility");
        m.edit("altBob",1,""); m.edit("altAhead",0,"");
        h.assertTrue(ModuleAltitude.visible(m,"altPeriod") && !ModuleAltitude.visible(m,"altAheadRange"),"Switch independence");
        for(int i=0;i<=2;i++)level.setBlock(p.above(i),Blocks.WATER.defaultBlockState(),2);
        var water=AltitudeEnvironment.water(level,p.getCenter());
        h.assertTrue(water!=null && water.bottom()==p.getY() && Math.abs(water.top()-p.getY()-2-8./9)<.01,"Local water column");
        level.setBlock(p.above(3),Blocks.STONE.defaultBlockState(),2);
        h.assertTrue(AltitudeEnvironment.water(level,p.getCenter())==null,"A cave ceiling became a water surface");
        h.succeed();
    }

    @GameTest(template="combat",batch="altitude_rays")
    public static void waterLineOcclusionAndDistance(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var m=ContactSensorGameTests.sensor(core);
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        m.edit("startDistance",.5,"");
        m.edit("contactMethod",1,""); m.edit("rayOutput",2,"");
        m.edit("contactDetectLiquid",1,"");
        var origin=ContactSensorGeometry.frame(core,m).center();
        var pos=BlockPos.containing(origin);
        for(int i=0;i<=2;i++)level.setBlock(pos.above(i),Blocks.WATER.defaultBlockState(),2);
        double up=ContactRay.query(level,core,m).distance();
        h.assertTrue(Math.abs(up-(pos.getY()+2+8./9-origin.y))<.01,"Exit from water "+up);
        level.setBlock(pos.above(3),Blocks.STONE.defaultBlockState(),2);
        m.edit("contactDetectTerrain",0,"");
        h.assertTrue(!ContactRay.query(level,core,m).detected(),"Liquid under solid ceiling");
        level.setBlock(pos.above(3),Blocks.AIR.defaultBlockState(),2);
        level.setBlock(pos.above(),Blocks.STONE.defaultBlockState(),2);
        h.assertTrue(!ContactRay.query(level,core,m).detected(),"Water through solid terrain");
        for(int i=0;i<=2;i++)level.setBlock(pos.above(i),Blocks.AIR.defaultBlockState(),2);
        m.edit("contactDetectTerrain",1,"");
        m.edit("contactDetectStructures",1,"");
        m.edit("startDistance",0,""); m.edit("rayRange",30,"");
        var start=ContactSensorGeometry.frame(core,m).center();
        var first=BlockPos.containing(start.add(0,.01,0));
        h.assertTrue(!ContactRay.query(level,core,m).detected(),"Unexpected self hit");
        for (int d:new int[]{0,15,30}) {
            var block=first.above(d);
            level.setBlock(block,Blocks.STONE.defaultBlockState(),2);
            var hit=ContactRay.query(level,core,m);
            h.assertTrue(hit.detected() && Math.abs(hit.distance()-d)<.01,"Ray endpoint "+d+" got "+hit);
            h.assertTrue(ModuleEvents.distanceStrength(hit.distance(),0,30)==15-7*(d/15),"Strength at "+d);
            level.setBlock(block,Blocks.AIR.defaultBlockState(),2);
        }
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.DOWN)));
        level.setBlock(first.below(6),Blocks.WATER.defaultBlockState(),2);
        h.assertTrue(ContactRay.query(level,core,m).detected(),"Ray entering water");
        h.succeed();
    }

    @GameTest(template="combat",batch="altitude_follow",timeoutTicks=330)
    public static void followSelfThenLinkedSensorAndRecover(GameTestHelper h) {
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var mark=ModuleAnchor.create(core,core.getBlockPos(),Direction.UP);
        var m=core.modules().add(VirtualModule.ALTITUDE);
        m.anchors(List.of(mark));
        m.edit("altMode",1,"");
        m.edit("altOffset",-2,"");
        m.edit("target",1,"");
        var secondary=core.modules().add(VirtualModule.ALTITUDE);
        secondary.anchors(List.of(mark));
        secondary.edit("altClearance",1,"");
        var sensor=core.modules().add("sensor");
        sensor.anchors(List.of(mark));
        sensor.edit("target",1,"");
        sensor.edit("radius",24,"");
        sensor.edit("sensorChannel",1,"");
        var pos=mark.world(core,false);
        var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(pos.add(6,6,0));
        h.getLevel().addFreshEntity(cow);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(85,()->{
            double first=mark.world(core,false).y;
            h.assertTrue(Math.abs(first-cow.getBoundingBox().getCenter().y+2)<.45,"Self height "+first);
            cow.setPos(pos.add(6,-1,0));
            m.edit("facingSource",1,"");
            m.facingSensor(sensor.id());
            core.modules().changed();
        });
        h.runAfterDelay(185,()->{
            double second=mark.world(core,false).y;
            h.assertTrue(Math.abs(second-cow.getBoundingBox().getCenter().y+2)<.45,"Linked height "+second);
            cow.discard();
            h.runAfterDelay(50,()->{
                h.assertTrue(Math.abs(second-mark.world(core,false).y)<.5,"Target loss did not hold");
                h.succeed();
            });
        });
    }

    @GameTest(template="combat",batch="altitude_other_body")
    public static void rayIgnoresOwnAndFindsOtherPlot(GameTestHelper h) {
        var c=ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var m=ContactSensorGameTests.sensor(c);
        m.edit("contactDetectStructures",1,"");
        m.edit("contactMethod",1,"");
        m.edit("startDistance",0,"");
        var p=BlockPos.containing(ContactSensorGeometry.frame(c,m).center().add(0,0,3.5));
        h.getLevel().setBlockAndUpdate(p,Blocks.IRON_BLOCK.defaultBlockState());
        var bounds=new dev.ryanhcode.sable.companion.math.BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX(),p.getY(),p.getZ());
        dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(h.getLevel(),p,List.of(p),bounds);
        h.runAfterDelay(3,()->{
            var hit=ContactRay.query(h.getLevel(),c,m);
            h.assertTrue(hit.detected() && Math.abs(hit.distance()-3)<.05,"Other plot ray "+hit);
            m.edit("contactDetectStructures",0,"");
            h.assertTrue(!ContactRay.query(h.getLevel(),c,m).detected(),"Other plot counted as terrain");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="altitude_upgrade")
    public static void upgradeSavedBoxSensorsAndReopen(GameTestHelper h) throws Exception {
        // Only the VirtualModules compound of a pre-change 0.1.500 benchmark core.
        var modules = new HeartModules();
        try (var input = AltitudeQueryGameTests.class.getResourceAsStream("/fixtures/contacts-500.nbt")) {
            if (input == null) throw new AssertionError("Missing contact fixture");
            modules.load(net.minecraft.nbt.NbtIo.readCompressed(input,net.minecraft.nbt.NbtAccounter.create(1<<20)));
        }
        h.assertTrue(modules.all().size()==8,"Lost old modules");
        var upgraded = modules.save();
        var file = java.nio.file.Path.of("upgraded-contacts.nbt");
        net.minecraft.nbt.NbtIo.writeCompressed(upgraded,file);
        var reopened = new HeartModules();
        reopened.load(net.minecraft.nbt.NbtIo.readCompressed(file,net.minecraft.nbt.NbtAccounter.create(1<<20)));
        h.assertTrue(reopened.save().equals(upgraded),"Repeated migration changed module data");
        for (var m:reopened.all()) {
            h.assertTrue(m.value("contactMethod")==0 && m.value("contactOutputMode")==0 && m.value("contactSizeX")==2
                    && m.value("contactDetectStructures")==1 && m.value("contactDetectMobs")==1
                    && m.value("sensorChannel")==1 && m.anchors().getFirst().face()==Direction.SOUTH,"Old sensor altered");
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="altitude_legacy")
    public static void oldContactDefaultsAndHoldPersistence(GameTestHelper h) {
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var m=ContactSensorGameTests.sensor(core);
        m.edit("contactOutputMode",1,"");
        var data=m.save();
        for(String key:List.of("contactMethod","rayRange","rayOutput","contactDetectLiquid"))
            data.getCompound("Settings").remove(key);
        var box=VirtualModule.load(data);
        h.assertTrue(box.value("contactMethod")==0 && box.value("contactOutputMode")==1 && box.value("contactSizeY")==2,"Old box settings");
        var a=AltitudeStabilityGameTests.legacyHold(core);
        a.anchors(m.anchors());
        a.edit("altOffset",3,"");
        ContactSensorGameTests.activate(h,core);
        core.modules().tick(core);
        var captured=core.modules().saveAltitude();
        h.assertTrue(captured.hasUUID("Module") && captured.getUUID("Module").equals(a.id()),"No saved hold reference");
        var copy=core.modules().save();
        core.modules().load(copy);
        core.modules().loadAltitude(captured);
        h.runAfterDelay(65,()->{
            var loaded=core.modules().find(a.id());
            double y=loaded.anchors().getFirst().world(core,false).y;
            h.assertTrue(core.modules().saveAltitude().equals(captured),"Hold recaptured after reload");
            h.assertTrue(Math.abs(y-captured.getDouble("Y")-3)<.4,"Hold did not converge "+y+" "+captured.getDouble("Y"));
            h.succeed();
        });
    }
}
