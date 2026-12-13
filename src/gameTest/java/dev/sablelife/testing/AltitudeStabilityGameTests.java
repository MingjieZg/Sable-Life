package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("sablelife_altitude_tests")
@PrefixGameTestTemplate(false)
public final class AltitudeStabilityGameTests {
    static VirtualModule legacyHold(HeartBlockEntity core) {
        var preset = new VirtualModule(VirtualModule.ALTITUDE).save();
        preset.getCompound("Settings").putDouble("altMode", 0);
        return core.modules().addPreset(preset);
    }

    private static VirtualModule controller(HeartBlockEntity core, int medium, int offset) {
        var m = legacyHold(core);
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        m.edit("altMedium",medium,"");
        m.edit("altOffset",offset,"");
        return m;
    }

    private static double height(HeartBlockEntity core, VirtualModule module) {
        return module.anchors().getFirst().world(core,false).y;
    }

    @GameTest(template="combat",batch="altitude_choices")
    public static void newModulesFollowGroundAndHoldIsLoadOnly(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h, SableLife.HEART.get(), 4);
        var fresh = core.modules().add(VirtualModule.ALTITUDE);
        var field = ModuleFields.find(fresh.type(), "altMode");
        h.assertTrue(fresh.value("altMode") == 2 && fresh.value("altClearance") == 10
                && ModuleAltitude.visible(fresh, "altClearance") && !ModuleAltitude.visible(fresh, "altOffset"),
                "New altitude control needs ground clearance by default");
        h.assertTrue(field.choices().equals(List.of("alt_target","alt_ground","alt_water"))
                && field.nextChoice(0, 1) == 1 && field.nextChoice(0, -1) == 3
                && field.choiceKey(0).equals("alt_hold"), "Legacy choice leaked or became unreadable");
        var editor = TestActors.creative(h.getLevel());
        editor.setPos(ModuleArena.corePosition(core));
        var legacy = legacyHold(core);
        var sparse = legacy.save();
        sparse.getCompound("Settings").remove("altMode");
        h.assertTrue(VirtualModule.load(sparse).value("altMode") == 0
                && core.modules().copy(legacy.id()).value("altMode") == 0, "Lost legacy hold on import or copy");
        for (var item : List.of(fresh, legacy)) {
            int selected = (int) item.value("altMode");
            for (int step : new int[]{1,1,1,1,-1,-1,-1}) {
                var menu = new HeartDashboardMenu(1, editor.getInventory(), core);
                int next = field.nextChoice(selected, step);
                h.assertTrue(next >= 1 && next <= 3 && field.choiceKey(next).equals(field.choices().get(next - 1))
                        && menu.action(editor, core.modules().revision(), item.id(), "edit", "altMode", next, "")
                        && item.value("altMode") == next && VirtualModule.load(item.save()).value("altMode") == next,
                        "Failed to cycle and save mode " + next);
                selected = next;
            }
            for (double value : new double[]{0, -1, 1.5, 4, Double.NaN}) {
                var menu = new HeartDashboardMenu(1, editor.getInventory(), core);
                h.assertTrue(!menu.action(editor, core.modules().revision(), item.id(), "edit", "altMode", value, "")
                        && item.value("altMode") == selected, "Retired or invalid mode was accepted");
            }
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="altitude_failure")
    public static void failedFrameDoesNotDisableOtherControllers(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var first = controller(core,0,0);
        var second = controller(core,0,0);
        var mark = first.anchors().getFirst();
        ContactSensorGameTests.activate(h,core);
        try {
            // Fault injection in the physics frame only. Do not serialize this transient mark.
            first.anchors(List.of(new ModuleAnchor(mark.bodyId(),mark.offset(),null)));
            core.modules().tick(core);
            h.assertTrue(second.id().equals(core.modules().saveAltitude().getUUID("Module")),
                    "A bad physics frame blocked the next controller");
        } finally {
            first.anchors(List.of(mark));
            core.modules().changed();
        }
        h.runAfterDelay(3,()->{
            h.assertTrue(first.id().equals(core.modules().saveAltitude().getUUID("Module")),
                    "Controller did not recover after correcting its mark");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="altitude_partial_water")
    public static void shallowFlowLeavesAirAboveItsSurface(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var water = controller(core,2,0);
        var air = controller(core,1,0);
        var point = air.anchors().getFirst().world(core,false);
        var p = BlockPos.containing(point);
        var shallow = Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 6);
        var level = h.getLevel();
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(12, () -> level.setBlock(p, shallow, 2));
        h.runAfterDelay(14, () -> {
            var fluid = level.getFluidState(p);
            h.assertTrue(!fluid.isEmpty() && height(core, air) > p.getY()+fluid.getHeight(level,p)
                    && height(core,air) < p.getY()+1, "Expected the mark above shallow flow in the same cell");
            h.assertTrue(air.id().equals(core.modules().saveAltitude().getUUID("Module")), "Air controller missed partial fluid");
            level.setBlock(p,Blocks.WATER.defaultBlockState(),2);
        });
        h.runAfterDelay(16, () -> {
            h.assertTrue(water.id().equals(core.modules().saveAltitude().getUUID("Module")), "Submerged mark still selected air");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="altitude_medium")
    public static void onlyEligibleControllersCompete(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var water = controller(core,2,0);
        var air = controller(core,1,0);
        var point = water.anchors().getFirst().world(core,false);
        var p = BlockPos.containing(point);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(14,()->{
            h.assertTrue(air.id().equals(core.modules().saveAltitude().getUUID("Module"))
                    && Math.abs(height(core,air)-point.y)<.5,"Water controller prevented air control");
            for (int i=-2;i<=2;i++) h.getLevel().setBlock(p.above(i),Blocks.WATER.defaultBlockState(),2);
        });
        h.runAfterDelay(16,()->{
            h.assertTrue(water.id().equals(core.modules().saveAltitude().getUUID("Module")),"Did not switch to water");
            for (int i=-2;i<=2;i++) h.getLevel().setBlock(p.above(i),Blocks.AIR.defaultBlockState(),2);
        });
        h.runAfterDelay(18,()->{
            h.assertTrue(air.id().equals(core.modules().saveAltitude().getUUID("Module")),"Did not return to air");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="altitude_priority")
    public static void airFirstAndMovePriorityOnlyWhenEligible(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),5);
        var air = controller(core,1,0);
        var water = controller(core,2,0);
        var action = controller(core,2,0);
        var table = core.modules().add("move_set");
        table.edit("ignoreConditions",1,"");
        table.moveSet().edit("add",0,"",core.modules());
        table.moveSet().edit("action_add",0,"0|"+action.id(),core.modules());
        table.moveSet().edit("action_duration",3,"0|0",core.modules());
        core.modules().changed();
        ContactSensorGameTests.activate(h,core);
        var cell = BlockPos.containing(action.anchors().getFirst().world(core,false));
        h.runAfterDelay(5,()->{
            h.assertTrue(HeartModules.triggered(action,core) && action.value("trigger")==4,
                    "Move Set did not start its controller");
            h.assertTrue(air.id().equals(core.modules().saveAltitude().getUUID("Module")),
                    "Water-only priority action overrode air control");
            // Change the environment, not the running Move Set's configuration revision.
            for (int i=-2;i<=2;i++) h.getLevel().setBlock(cell.above(i),Blocks.WATER.defaultBlockState(),2);
        });
        h.runAfterDelay(8,()->{
            var rows = core.modules().snapshot(core,true).getList("Modules",10);
            h.assertTrue("waiting".equals(rows.getCompound(1).getString("AltitudeState"))
                    && "active".equals(rows.getCompound(2).getString("AltitudeState")),
                    "Eligible Move Set did not take exclusive control");
            for (int i=-2;i<=2;i++) h.getLevel().setBlock(cell.above(i),Blocks.AIR.defaultBlockState(),2);
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(air.id().equals(core.modules().saveAltitude().getUUID("Module")),
                    "Move Set retained control after leaving water");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="altitude_order")
    public static void noEligibleControllerThenStableOrder(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var first = controller(core,2,0);
        var second = controller(core,2,0);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->{
            var rows = core.modules().snapshot(core,true).getList("Modules",10);
            h.assertTrue(core.modules().saveAltitude().isEmpty(), "Stored reference outside medium");
            for (int i=0;i<2;i++) h.assertTrue("medium".equals(rows.getCompound(i).getString("AltitudeState")),
                    "Controller applied outside its medium");
            first.edit("altMedium",0,"");
            second.edit("altMedium",0,"");
            core.modules().changed();
        });
        h.runAfterDelay(7,()->{
            h.assertTrue(first.id().equals(core.modules().saveAltitude().getUUID("Module")),
                    "Two eligible normal controllers did not respect list order");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="altitude_air_surface",timeoutTicks=460)
    public static void AirTrackingHoldsAboveWaterAndRecoversAfterADive(GameTestHelper h) {
        var level=h.getLevel();
        // Other suites also build water fixtures around Y=40. Keep this pool above them.
        var start=h.absolutePos(new BlockPos(4,80,3));
        level.setBlockAndUpdate(start,SableLife.HEART.get().defaultBlockState());
        var assembled=dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level,start,List.of(start),
                new dev.ryanhcode.sable.companion.math.BoundingBox3i(start.getX(),start.getY(),start.getZ(),
                        start.getX(),start.getY(),start.getZ()));
        var core=(HeartBlockEntity)level.getBlockEntity(assembled.getPlot().getCenterBlock());
        var flight=core.modules().add(VirtualModule.ALTITUDE);
        flight.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        flight.edit("altMode",1,"");
        flight.edit("altMedium",1,"");
        flight.edit("target",1,"");
        flight.edit("lineOfSight",0,"");
        var swimmer=controller(core,2,0);
        swimmer.edit("enabled",0,"");
        var initial=flight.anchors().getFirst().world(core,false);
        var surfaceCell=BlockPos.containing(initial.add(0,-6,0));
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
            level.setBlock(surfaceCell.offset(x,-9,z),Blocks.STONE.defaultBlockState(),2);
            for(int y=-8;y<=0;y++)level.setBlock(surfaceCell.offset(x,y,z),Blocks.WATER.defaultBlockState(),2);
        }
        double surface=AltitudeEnvironment.openWaterSurface(level,surfaceCell.getX(),surfaceCell.getZ());
        h.assertTrue(Double.isFinite(surface) && Math.abs(surface-surfaceCell.getY()-8./9)<.01,
                "Test pool overlaps another fixture");
        var target=net.minecraft.world.entity.EntityType.COW.create(level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(initial.add(2,2,0));
        level.addFreshEntity(target);
        ContactSensorGameTests.activate(h,core);
        var body=(dev.ryanhcode.sable.sublevel.ServerSubLevel)flight.anchors().getFirst().body(core);
        var physics=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(level).getPipeline();
        h.runAfterDelay(40,()->h.assertTrue(height(core,flight)>surface+4,"Air target was not followed before the dive"));
        for(int tick=41;tick<=400;tick++) {
            final int t=tick;
            h.runAfterDelay(t,()->{
                if(t<340) {
                    target.setPos(initial.x+2,surface-4,initial.z);
                    target.setDeltaMovement(Vec3.ZERO);
                    target.setAirSupply(300);
                }
                if(t>=49&&t<150)h.assertTrue(height(core,flight)>surface,"Air-only tracker entered water at "+t);
                if(t==80||t==149||t==170||t==310) {
                    var point=flight.anchors().getFirst().world(core,false);
                    var state=core.modules().snapshot(core,true).getList("Modules",10).getCompound(0).getString("AltitudeState");
                    var fluid=AltitudeEnvironment.openWaterSurface(level,(int)Math.floor(point.x),(int)Math.floor(point.z));
                    var bounds=body.getPlot().getBoundingBox();
                    var low=body.logicalPose().transformPosition(new Vec3(bounds.minX(),bounds.minY(),bounds.minZ()));
                    System.out.println("AIR_WATER t="+t+" point="+point+" surface="+surface+" sampled="+fluid+" low="+low
                            +" bottom="+body.boundingBox().minY()+" bounds="+bounds.minY()+".."+bounds.maxY()+" state="+state+" target="+target.position());
                }
                if(t==149) h.assertTrue(height(core,flight)<surface+3.5,"Tracker did not descend to the waterline");
                if(t==150) {
                    // Throw the body underwater, then check that a dedicated water controller gets first choice.
                    physics.teleport(body,new org.joml.Vector3d(body.logicalPose().position()).add(0,surface-3-height(core,flight),0),new org.joml.Quaterniond(body.logicalPose().orientation()));
                    physics.resetVelocity(body);
                    swimmer.edit("enabled",1,"");
                    core.modules().changed();
                }
                if(t==164) {
                    h.assertTrue("active".equals(core.modules().snapshot(core,true).getList("Modules",10).getCompound(1).getString("AltitudeState")),
                            "Air recovery overrode a water-only controller");
                    swimmer.edit("enabled",0,"");
                    core.modules().changed();
                }
                if(t==170) h.assertTrue("surfacing".equals(core.modules().snapshot(core,true).getList("Modules",10).getCompound(0).getString("AltitudeState")),
                        "Air controller did not begin recovery");
                if(t==310) {
                    h.assertTrue(height(core,flight)>surface+.4 && height(core,flight)<surface+3.5,"Body did not return above water");
                    System.out.println("ALTITUDE_AIR_SURFACED markAboveWater="+(height(core,flight)-surface));
                }
                if(t==340)target.setPos(initial.add(2,4,0));
                if(t==397) {
                    h.assertTrue(height(core,flight)>surface+6,"Tracker did not resume following an airborne target");
                    target.discard();
                    h.succeed();
                }
            });
        }
    }

    @GameTest(template="combat",batch="altitude_tunnel")
    public static void clearTunnelAndSolidRise(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(new BlockPos(4,40,4));
        var m = new VirtualModule(VirtualModule.ALTITUDE);
        m.edit("altMode",2,"");
        m.edit("altClearance",5.5,"");
        m.edit("altAhead",1,"");
        m.edit("altAheadRange",16,"");
        for (int i=0;i<=16;i++) {
            level.setBlock(p.east(i).below(6),Blocks.STONE.defaultBlockState(),2);
            level.setBlock(p.east(i).above(3),Blocks.STONE.defaultBlockState(),2);
        }
        var velocity = new Vec3(1,0,0);
        double current = AltitudeEnvironment.ground(level,p.getCenter(),Vec3.ZERO,m);
        h.assertTrue(current==p.getY()-5 && AltitudeEnvironment.ground(level,p.getCenter(),velocity,m)==current,
                "Look ahead selected the roof over an open tunnel");
        for (int i=-5;i<2;i++) level.setBlock(p.east(4).above(i),Blocks.STONE.defaultBlockState(),2);
        h.assertTrue(AltitudeEnvironment.ground(level,p.getCenter(),velocity,m)==p.getY()+2,
                "Look ahead missed a solid rise under a separate ceiling");
        h.succeed();
    }

    @GameTest(template="combat",batch="altitude_ceiling",timeoutTicks=130)
    public static void releaseCeiling(GameTestHelper h) { releaseBarrier(h,1); }

    @GameTest(template="combat",batch="altitude_floor",timeoutTicks=130)
    public static void releaseFloor(GameTestHelper h) { releaseBarrier(h,-1); }

    private static void releaseBarrier(GameTestHelper h, int direction) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var free = ContactSensorGameTests.core(h,SableLife.HEART.get(),10);
        var a = controller(core,0,direction*10);
        var b = controller(free,0,direction*10);
        for (var m:List.of(a,b)) m.edit(direction==1?"altRise":"altFall",1,"");
        var p = BlockPos.containing(a.anchors().getFirst().world(core,false)).above(2*direction);
        var barrier = BlockPos.betweenClosed(p.offset(-2,0,-2),p.offset(2,0,2));
        for (var cell:barrier) h.getLevel().setBlock(cell,Blocks.STONE.defaultBlockState(),2);
        ContactSensorGameTests.activate(h,free);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(86,()->{
            double start = height(core,a), reference = height(free,b);
            h.assertTrue((reference-start)*direction>1,"Barrier did not arrest motion");
            for (var cell:barrier) h.getLevel().setBlock(cell,Blocks.AIR.defaultBlockState(),2);
            h.runAfterDelay(20,()->{
                double travel = (height(core,a)-start)*direction;
                double normal = (height(free,b)-reference)*direction;
                System.out.println("ALTITUDE_RELEASE direction="+direction+" blocked="+travel+" free="+normal);
                h.assertTrue(normal>.4 && travel>.25 && travel<normal+.5,"Unexpected surge or stall after release");
                h.succeed();
            });
        });
    }

    @GameTest(template="combat",batch="altitude_reload",timeoutTicks=150)
    public static void unrelatedPolicyChangeRetainsHold(GameTestHelper h) {
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var m = controller(core,0,3);
        var option = (ModConfigSpec.BooleanValue)SableLifeServerConfig.SPEC.getValues()
                .get(List.of("modules","heartCore","particles"));
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(65,()->{
            var original = core.modules().saveAltitude();
            double y = original.getDouble("Y");
            h.assertTrue(original.hasUUID("Module") && Math.abs(height(core,m)-y-3)<.5,"Initial hold");
            boolean enabled = option.get();
            try {
                option.set(!enabled);
                core.modules().tick(core);
            } finally {
                option.set(enabled);
            }
            h.assertTrue(original.equals(core.modules().saveAltitude()),"Lost reference during config reload");
            core.modules().suspendRuntime();
            var data = core.saveWithoutMetadata(h.getLevel().registryAccess());
            h.assertTrue(original.equals(data.getCompound("AltitudeHold")),"Lost hold while saving a suspended core");
            h.runAfterDelay(60,()->{
                h.assertTrue(Math.abs(height(core,m)-y-3)<.5,"Offset applied twice");
                core.modules().clearRuntime();
                h.assertTrue(core.modules().saveAltitude().isEmpty(),"Explicit reset retained an obsolete reference");
                h.succeed();
            });
        });
    }

    @GameTest(template="combat",batch="altitude_linear_horizontal",timeoutTicks=140)
    public static void HorizontalTravelLeavesAltitudeFree(GameTestHelper h) { travel(h,false,false); }

    @GameTest(template="combat",batch="altitude_linear_force",timeoutTicks=140)
    public static void ForcedTravelLeavesAltitudeFree(GameTestHelper h) { travel(h,true,false); }

    @GameTest(template="combat",batch="altitude_linear_vertical",timeoutTicks=140)
    public static void VerticalRouteOwnsHeightUntilArrival(GameTestHelper h) { travel(h,false,true); }

    private static void travel(GameTestHelper h, boolean force, boolean vertical) {
        var core=SlashGuardGameTests.core(h);
        var flight=core.modules().add(VirtualModule.ALTITUDE);
        flight.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        flight.edit("altMode",1,"");flight.edit("altMedium",1,"");flight.edit("target",1,"");
        flight.edit("lineOfSight",0,"");flight.edit("altOffset",4,"");
        var drive=core.modules().add("linear_movement");
        drive.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.EAST)));
        drive.edit("trigger",0,"");drive.edit("linearMode",1,"");drive.edit("moveGravity",0,"");drive.edit("moveForce",force?1:0,"");
        drive.edit("chargeTime",0,"");drive.edit("travelSpeed",2,"");drive.edit("interval",1000,"");
        drive.edit("moveAim",1,"");drive.edit("target",1,"");drive.edit("moveTargetRange",16,"");
        drive.edit("moveStopDistance",3,"");drive.edit("moveTargetVertical",vertical?1:0,"");
        var origin=flight.anchors().getFirst().world(core,false);
        var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(origin.add(10,0,0));
        h.getLevel().addFreshEntity(cow);
        core.tryActivate(TestActors.creative(h.getLevel()));
        h.runAfterDelay(56,()->{
            var delta=flight.anchors().getFirst().world(core,false).subtract(origin);
            var rows=core.modules().snapshot(core,true).getList("Modules",10);
            var status=rows.getCompound(0).getString("AltitudeState");
            var phase=rows.getCompound(1).getString("MovementPhase");
            h.assertTrue(phase.equals("travelling") && delta.x>4 && (vertical
                    ? status.equals("paused") && delta.y<1 : status.equals("active") && delta.y>2),
                    "Unexpected height ownership: "+status+" "+phase+" "+delta);
        });
        if (force) {
            h.runAfterDelay(57,()->flight.edit("enabled",0,""));
            h.runAfterDelay(62,()->{
                var delta=flight.anchors().getFirst().world(core,false).subtract(origin);
                h.assertTrue(delta.y>2 && delta.x>5,"Forced movement restored launch height when Altitude stopped: "+delta);
                flight.edit("enabled",1,"");
            });
        }
        h.runAfterDelay(115,()->{
            var delta=flight.anchors().getFirst().world(core,false).subtract(origin);
            var rows=core.modules().snapshot(core,true).getList("Modules",10);
            cow.discard();
            h.assertTrue(rows.getCompound(0).getString("AltitudeState").equals("active")
                    && rows.getCompound(1).getString("MovementPhase").equals("arrived")
                    && Math.abs(delta.x-7)<.65 && delta.y>2,"Lost stop distance or altitude after travel: "+delta);
            core.resetForCreative(TestActors.creative(h.getLevel()));
            h.succeed();
        });
    }
}
