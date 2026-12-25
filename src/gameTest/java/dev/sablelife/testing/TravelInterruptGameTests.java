package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.VirtualModule;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class TravelInterruptGameTests {
    static VirtualModule movement(HeartBlockEntity core, Direction direction, boolean travel) {
        var module = core.modules().add("linear_movement");
        module.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), direction)));
        module.edit("linearMode", travel ? 1 : 0, "");
        module.edit("trigger", 0, "");
        module.edit("chargeTime", 0, "");
        module.edit("moveDistance", travel ? 4 : 3, "");
        module.edit("travelSpeed", 5, "");
        module.edit("interval", 1000, "");
        return module;
    }

    private static void exercise(GameTestHelper h, boolean forced, boolean teleportFirst, int charge, boolean cancel) {
        var core = assemble(h);
        var level = h.getLevel();
        var channel = core.wireless().add();
        core.wireless().channel(channel).set(0, 1);
        core.wireless().channel(channel).set(6, 3);
        var first = movement(core, teleportFirst ? Direction.EAST : Direction.NORTH, !teleportFirst);
        var second = movement(core, teleportFirst ? Direction.NORTH : Direction.EAST, teleportFirst);
        var travel = teleportFirst ? second : first;
        var teleport = teleportFirst ? first : second;
        travel.edit("moveForce", forced ? 1 : 0, "");
        teleport.edit("trigger", 2, "");
        teleport.edit("channel", channel + 1, "");
        teleport.edit("chargeTime", charge, "");
        var other = movement(core, Direction.WEST, true);
        other.edit("trigger", 2, "");
        other.edit("channel", channel + 1, "");
        core.modules().changed();
        core.tryActivate(TestActors.creative(level));
        var origin = ModuleArena.corePosition(core);
        h.runAfterDelay(5, () -> core.wireless().programOutputs("interrupt", Map.of(channel,15)));
        h.runAfterDelay(6 + (cancel ? 0 : charge), () -> core.wireless().programOutputs("interrupt", Map.of()));
        h.runAfterDelay(10 + charge, () -> {
            var delta = ModuleArena.corePosition(core).subtract(origin);
            h.assertTrue(Math.abs(delta.x - (cancel ? 0 : 3)) < .15 && delta.z < -1,
                    "Wrong position after teleport and resume: " + delta);
        });
        h.runAfterDelay(22 + charge, () -> {
            var phases = core.modules().snapshot(core, true).getList("Modules", 10);
            var delta = ModuleArena.corePosition(core).subtract(origin);
            h.assertTrue(phases.getCompound(2).getString("MovementPhase").equals("idle"), "Two Travel routes ran together");
            h.assertTrue(phases.getCompound(teleportFirst ? 0 : 1).getString("MovementPhase").equals(cancel ? "cancelled" : "arrived"),
                    "Unexpected teleport outcome");
            h.assertTrue(phases.getCompound(teleportFirst ? 1 : 0).getString("MovementPhase").equals("arrived")
                    && Math.abs(delta.z + 4) < .15 && Math.abs(delta.x - (cancel ? 0 : 3)) < .15,
                    "Travel restarted, lost distance or snapped back: " + delta);
            h.succeed();
        });
    }

    @GameTest(template="step_lane", batch="interrupt_normal", timeoutTicks=50)
    public static void shortPulseInterruptsTravel(GameTestHelper h) { exercise(h, false, false, 0, false); }

    @GameTest(template="step_lane", batch="interrupt_forced", timeoutTicks=50)
    public static void chargedTeleportRebasesForcedRoute(GameTestHelper h) { exercise(h, true, true, 4, false); }

    @GameTest(template="step_lane", batch="interrupt_cancel", timeoutTicks=50)
    public static void cancelledChargeResumesOriginalRoute(GameTestHelper h) { exercise(h, false, true, 4, true); }

    private static HeartBlockEntity assemble(GameTestHelper h) {
        return assemble(h, p -> {});
    }

    static HeartBlockEntity assemble(GameTestHelper h, java.util.function.Consumer<BlockPos> beforeAssembly) {
        var level = h.getLevel();
        var p = h.absolutePos(new BlockPos(4, 6, 9));
        for (var floor : BlockPos.betweenClosed(p.offset(-1,-1,-6), p.offset(6,-1,1)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(p, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(p.east(), Blocks.IRON_BLOCK.defaultBlockState());
        beforeAssembly.accept(p);
        var body = SubLevelAssemblyHelper.assembleBlocks(level, p, List.of(p, p.east()),
                new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY(),p.getZ()));
        return (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static void switchTravel(GameTestHelper h, boolean earlier, boolean missingTarget, boolean simultaneous) {
        var core = assemble(h);
        int channel = core.wireless().add();
        core.wireless().channel(channel).set(0, 1);
        core.wireless().channel(channel).set(6, 3);
        var first = movement(core, earlier ? Direction.EAST : Direction.NORTH, true);
        var second = movement(core, earlier ? Direction.NORTH : Direction.EAST, true);
        var forward = earlier ? second : first;
        var side = earlier ? first : second;
        forward.edit("interval", 1, "");
        side.edit("trigger", 2, "");
        side.edit("channel", channel + 1, "");
        if (missingTarget) {
            side.edit("moveAim", 1, "");
            side.edit("target", 4, "");
        }
        if (simultaneous) {
            var other = movement(core, Direction.SOUTH, true);
            other.edit("trigger", 2, "");
            other.edit("channel", channel + 1, "");
        }
        core.modules().changed();
        core.tryActivate(TestActors.creative(h.getLevel()));
        var origin = ModuleArena.corePosition(core);
        h.runAfterDelay(5, () -> core.wireless().programOutputs("switch", Map.of(channel,15)));
        h.runAfterDelay(8, () -> {
            var start = ModuleArena.corePosition(core);
            h.assertTrue(start.z < origin.z - .4, "Initial Travel never ran");
            h.runAfterDelay(5, () -> {
                var delta = ModuleArena.corePosition(core).subtract(start);
                h.assertTrue(missingTarget ? delta.z < -.8 && Math.abs(delta.x)<.1
                        : delta.x > .8 && Math.abs(delta.z)<.1, "Unexpected Travel winner: " + delta);
                core.wireless().programOutputs("switch", Map.of());
                h.runAfterDelay(6, () -> {
                    var end = ModuleArena.corePosition(core).subtract(start);
                    h.assertTrue(end.z < delta.z - .6, "Held forward route did not run again: " + end);
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template="step_lane", batch="travel_later", timeoutTicks=50)
    public static void newerTravelWinsListTieAndHeldSignalDoesNotStealBack(GameTestHelper h) {
        switchTravel(h, false, false, true);
    }

    @GameTest(template="step_lane", batch="travel_earlier", timeoutTicks=50)
    public static void newerTravelEarlierInListWins(GameTestHelper h) {
        switchTravel(h, true, false, false);
    }

    @GameTest(template="step_lane", batch="travel_invalid", timeoutTicks=50)
    public static void missingTargetDoesNotCancelTravel(GameTestHelper h) {
        switchTravel(h, false, true, false);
    }

    @GameTest(template="step_lane", batch="travel_retrigger", timeoutTicks=55)
    public static void freshEdgeReplacesChargeAndCanTriggerAgain(GameTestHelper h) {
        var core = assemble(h);
        int channel = core.wireless().add();
        core.wireless().channel(channel).set(0, 1);
        core.wireless().channel(channel).set(6, 3);
        var forward = movement(core, Direction.NORTH, true);
        forward.edit("chargeTime", 20, "");
        forward.edit("interval", 1, "");
        var side = movement(core, Direction.EAST, true);
        side.edit("interval", 1, "");
        side.edit("trigger", 2, "");
        side.edit("channel", channel + 1, "");
        core.modules().changed();
        core.tryActivate(TestActors.creative(h.getLevel()));
        var origin = ModuleArena.corePosition(core);
        // GameTest keys scheduled actions by Runnable. Give each edge a distinct callback.
        h.runAfterDelay(5, () -> core.wireless().programOutputs("switch", Map.of(channel,15)));
        h.runAfterDelay(10, () -> {
            var delta = ModuleArena.corePosition(core).subtract(origin);
            h.assertTrue(delta.x > .6 && Math.abs(delta.z)<.1, "Failed to replace charge: " + delta);
            core.wireless().programOutputs("switch", Map.of());
        });
        h.runAfterDelay(14, () -> core.wireless().programOutputs("switch", Map.of(channel,15)));
        h.runAfterDelay(20, () -> {
            var delta = ModuleArena.corePosition(core).subtract(origin);
            h.assertTrue(delta.x > 1.7 && Math.abs(delta.z)<.1, "Failed to retrigger: " + delta);
            h.succeed();
        });
    }
}
