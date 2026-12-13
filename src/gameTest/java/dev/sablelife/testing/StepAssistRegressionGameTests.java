package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;
import java.util.Map;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class StepAssistRegressionGameTests {
    private static void lane(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(1,4,1,16,4,14))
            h.getLevel().setBlockAndUpdate(h.absolutePos(p), Blocks.STONE.defaultBlockState());
        for (var p : BlockPos.betweenClosed(7,5,1,16,5,14))
            h.getLevel().setBlockAndUpdate(h.absolutePos(p), Blocks.STONE.defaultBlockState());
    }

    private static final class Sled {
        final HeartBlockEntity core;
        final ServerSubLevel body;
        final Vector3d start;
        double peakY, peakVy;
        int turned;

        Sled(GameTestHelper h, int z, boolean tower) {
            var level = h.getLevel();
            var p = h.absolutePos(new BlockPos(4, 5, z));
            var parts = tower ? List.of(p, p.east(), p.above(), p.above(2)) : List.of(p, p.east());
            for (var part : parts)
                level.setBlockAndUpdate(part, part.equals(p) ? SableLife.HEART.get().defaultBlockState()
                        : Blocks.IRON_BLOCK.defaultBlockState());
            body = SubLevelAssemblyHelper.assembleBlocks(level, p, parts,
                    new BoundingBox3i(p.getX(), p.getY(), p.getZ(), p.getX()+1, p.getY()+(tower?2:0), p.getZ()));
            core = (HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
            var assist = core.modules().add(VirtualModule.STEP_ASSIST);
            if (!tower) h.assertTrue(assist.edit("stepLift", 1, ""), "No physical step mode");
            var trim = core.modules().add("hover_anchor");
            var mark = ModuleAnchor.create(core, core.getBlockPos(), Direction.NORTH);
            trim.anchors(List.of(mark));
            for (var key : List.of("hoverX", "hoverY", "hoverZ")) trim.edit(key, 0, "");
            for (var key : List.of("hoverPitch", "hoverRoll")) trim.edit(key, 1, "");
            trim.edit("hoverYaw", tower ? 1 : 0, "");
            var turn = core.modules().add("signal_turn");
            turn.anchors(List.of(mark));
            turn.edit("turnSpeed", 2, "");
            turn.edit("turnCollision", 0, "");
            turn.edit("turnLeftChannel", 1, "");
            int i = core.wireless().add();
            core.wireless().channel(i).set(0, 1);
            core.wireless().channel(i).set(6, 3);
            core.tryActivate(TestActors.creative(level));
            h.assertTrue(HeartModules.triggered(assist, core), "Step Assist is inactive");
            start = new Vector3d(body.logicalPose().position());
        }

        Vector3d delta() { return new Vector3d(body.logicalPose().position()).sub(start); }

        void drive(GameTestHelper h, double speed, boolean holdDown) {
            var pipeline = SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
            var d = delta();
            var v = pipeline.getLinearVelocity(body, new Vector3d());
            peakY = Math.max(peakY, d.y);
            peakVy = Math.max(peakVy, v.y);
            // A horizontal drive independent of the modules. Only the failed-attempt fixture
            // absorbs upward impulses, simulating a temporarily jammed joint.
            pipeline.addLinearAndAngularVelocity(body, new Vector3d((d.x < 4 ? speed : 0) - v.x,
                    holdDown ? -Math.max(0,v.y) : 0, -v.z), new Vector3d());
        }

        boolean climbed() {
            var d = delta();
            return d.x > 3 && Math.abs(d.y - 1) < .25 && peakY < 1.6;
        }
    }

    @GameTest(template="step_lane", batch="step_assist_clearance", timeoutTicks=80)
    public static void ExtraLiftChangesClearanceButNotStepEligibility(GameTestHelper h) {
        lane(h);
        var zero = new Sled(h, 3, false);
        var extra = new Sled(h, 7, false);
        var ceiling = new Sled(h, 11, false);
        for (var sled : List.of(zero, extra, ceiling)) {
            var assist = sled.core.modules().all().getFirst();
            h.assertTrue(assist.edit("stepLift", 0, "") && assist.edit("stepDuration", 2, "")
                    && assist.edit("stepExtra", sled == zero ? 0 : .2, ""), "Cannot set lift clearance");
        }
        // One block of headroom fits the step alone but not the extra lift.
        for (int x = 4; x <= 7; x++)
            h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(x, 7, 11)), Blocks.STONE.defaultBlockState());
        for (int i = 1; i <= 60; i++) h.runAfterDelay(i, () -> {
            for (var sled : List.of(zero, extra, ceiling)) sled.drive(h, 3, false);
        });
        h.runAfterDelay(61, () -> {
            h.assertTrue(Math.abs(zero.peakY - 1) < .06, "Unrequested clearance " + zero.peakY);
            h.assertTrue(extra.climbed() && Math.abs(extra.peakY - 1.2) < .06,
                    "Wrong lift over one block " + extra.delta() + " peak=" + extra.peakY);
            h.assertTrue(ceiling.peakY < .08, "Lift ignored low ceiling " + ceiling.peakY);
            System.out.println("STEP_CLEARANCE zero=" + zero.peakY + " extra=" + extra.peakY + " ceiling=" + ceiling.peakY);
            h.succeed();
        });
    }

    @GameTest(template="step_lane", batch="step_assist_turn", timeoutTicks=85)
    public static void TurningPreservesPhysicalLift(GameTestHelper h) {
        lane(h);
        var straight = new Sled(h, 4, false);
        var turning = new Sled(h, 11, false);
        for (int i = 1; i <= 60; i++) h.runAfterDelay(i, () -> {
            if (turning.delta().x > .45) turning.core.wireless().programOutputs("step_turn", Map.of(0, 15));
            var state = turning.core.modules().snapshot(turning.core, true)
                    .getList("Modules", 10).getCompound(2).getString("TurnState");
            if ("turning".equals(state)) turning.turned++;
            straight.drive(h,3,false);
            turning.drive(h,3,false);
        });
        h.runAfterDelay(61, () -> {
            h.assertTrue(straight.climbed(), "Straight control failed: " + straight.delta());
            h.assertTrue(turning.turned > 30, "Turn signal was not sustained");
            h.assertTrue(turning.climbed(), "Turning lost lift: " + turning.delta() + " peakVy=" + turning.peakVy);
            h.succeed();
        });
    }

    @GameTest(template="step_lane", batch="step_assist_retry", timeoutTicks=105)
    public static void JammedFootCanRetryAfterShortRetreat(GameTestHelper h) {
        lane(h);
        var sled = new Sled(h,4,false);
        for (int i=1;i<=85;i++) {
            int t=i;
            h.runAfterDelay(t, () -> {
                sled.drive(h,t>=20 && t<27 ? -3 : 3, t<20);
                if (t==20) h.assertTrue(sled.peakVy > 1 && sled.peakY < .15, "Expected an arrested lift");
                if (t==27) h.assertTrue(Math.abs(sled.delta().x)<.45, "Expected a one-block retreat");
            });
        }
        h.runAfterDelay(86, () -> {
            h.assertTrue(sled.climbed(), "Failed attempt suppressed second approach: " + sled.delta());
            h.succeed();
        });
    }

    @GameTest(template="step_lane", batch="step_assist_controllers", timeoutTicks=85)
    public static void FacingAndGyroscopePreservePhysicalLift(GameTestHelper h) {
        lane(h);
        var facing = new Sled(h,4,false);
        var automatic = facing.core.modules().add("auto_facing");
        automatic.anchors(List.of(ModuleAnchor.create(facing.core,facing.core.getBlockPos(),Direction.NORTH)));
        automatic.edit("target",1,"");
        automatic.edit("facingSpeed",2,"");
        automatic.edit("facingRange",12,"");
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(Vec3.atCenterOf(h.absolutePos(new BlockPos(11,8,4))));
        h.getLevel().addFreshEntity(cow);

        var recovery = new Sled(h,11,false);
        // Leave roll about the long axis free. A slow correction keeps the gyroscope
        // active throughout the step without relying on a collision to tilt the sled.
        var trim = recovery.core.modules().all().get(1);
        trim.anchors(List.of(ModuleAnchor.create(recovery.core,recovery.core.getBlockPos(),Direction.EAST)));
        trim.edit("hoverRoll",0,"");
        var gyro = recovery.core.modules().add("gyroscope");
        gyro.anchors(trim.anchors());
        gyro.gyroDown(new Vec3(0,-Math.sqrt(.75),.5));
        gyro.edit("gyroTilt",1,"");
        gyro.edit("gyroSpeed",.2,"");
        gyro.edit("gyroCollision",0,"");

        for (int i=1;i<=60;i++) h.runAfterDelay(i, () -> {
            var f = facing.core.modules().snapshot(facing.core,true).getList("Modules",10).getCompound(3);
            var g = recovery.core.modules().snapshot(recovery.core,true).getList("Modules",10).getCompound(3);
            if ("tracking".equals(f.getString("FacingState"))) facing.turned++;
            if ("recovering".equals(g.getString("GyroState"))) recovery.turned++;
            facing.drive(h,3,false);
            recovery.drive(h,3,false);
        });
        h.runAfterDelay(61, () -> {
            cow.discard();
            h.assertTrue(facing.turned > 30 && facing.climbed(),
                    "Auto-facing ticks="+facing.turned+" end="+facing.delta()+" peakVy="+facing.peakVy);
            h.assertTrue(recovery.turned > 30 && recovery.climbed(),
                    "Gyroscope ticks="+recovery.turned+" end="+recovery.delta()+" peakVy="+recovery.peakVy);
            h.succeed();
        });
    }

    @GameTest(template="step_lane", batch="step_assist_headroom", timeoutTicks=85)
    public static void LowShoulderUnderShelfStopsWholeLift(GameTestHelper h) {
        lane(h);
        var open = new Sled(h,4,true);
        var covered = new Sled(h,11,true);
        // The tower ends at Y=8. The forward shoulder ends at Y=6 and has just half a
        // block of space above it. A clear slice above the tower is insufficient.
        h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(6,6,11)),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        for (int i=1;i<=60;i++) h.runAfterDelay(i, () -> {
            open.drive(h,3,false);
            covered.drive(h,3,false);
        });
        h.runAfterDelay(61, () -> {
            h.assertTrue(open.climbed(), "Unobstructed control failed: " + open.delta());
            h.assertTrue(covered.delta().x > .75 && covered.peakY < .1,
                    "Shoulder started lifting into the shelf: " + covered.delta() + " peakY=" + covered.peakY);
            h.succeed();
        });
    }
}
