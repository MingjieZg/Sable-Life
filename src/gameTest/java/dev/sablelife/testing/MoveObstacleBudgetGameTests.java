package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.module.ContactSensorQuery;
import dev.sablelife.module.ModuleMoveSet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class MoveObstacleBudgetGameTests {
    @GameTest(template = "combat", batch = "moveset_diagonal_budget")
    public static void DiagonalWideProbeReachesTheFarEndWithoutStarvingContacts(GameTestHelper h) {
        var level = h.getLevel();
        var core = ContactSensorGameTests.core(h, SableLife.HEART.get(), 4);
        var sensor = ContactSensorGameTests.sensor(core);
        var turn = core.modules().add("wireless_redstone");
        var moves = core.modules().add("move_set").moveSet();
        h.assertTrue(moves.edit("add", 0, "", core.modules())
                && moves.edit("action_add", 0, "0|" + turn.id(), core.modules())
                && moves.edit("selection_mode", 1, "0", core.modules())
                && moves.edit("dispatchObstacle", 1, "0", core.modules())
                && moves.edit("dispatchObstacleDistance", 64, "0", core.modules())
                && moves.edit("dispatchObstacleWidth", 16, "0", core.modules())
                && moves.edit("dispatchObstacleHeight", 16, "0", core.modules()), "Obstacle setup failed");

        // A persisted mark on a rotated limb gives a diagonal scan without waiting for a physics step.
        var center = SableBodyProbe.toWorld(level, core.getBlockPos().getCenter());
        var floor = new BlockPos((int)Math.floor(center.x), ((int)Math.floor(center.y) + 31) & ~15, (int)Math.floor(center.z));
        var mark = new CompoundTag();
        mark.put("Base", vector(0, floor.getY() + 1 - center.y, 0));
        mark.put("Forward", vector(1, 0, 1));
        mark.put("Up", vector(0, 1, 0));
        var saved = moves.save();
        saved.getCompound(0).getCompound("Config").put("ObstacleMark", mark);
        moves.load(saved);
        core.modules().changed();
        ContactSensorGameTests.activate(h, core);

        var original = new HashMap<BlockPos, BlockState>();
        try {
            // One floor block per chunk keeps the lower section nonempty, as on a flat plain.
            for (int x = (floor.getX() - 8) >> 4; x <= (floor.getX() + 56) >> 4; x++) {
                for (int z = (floor.getZ() - 8) >> 4; z <= (floor.getZ() + 56) >> 4; z++) {
                    var p = new BlockPos(x << 4, floor.getY(), z << 4);
                    level.getChunkAt(p);
                    original.put(p, level.getBlockState(p));
                    level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
                }
            }
            var inside = floor.offset(45, 1, 45);
            var outside = floor.offset(46, 1, 46);
            original.put(inside, level.getBlockState(inside));
            original.put(outside, level.getBlockState(outside));
            level.setBlock(outside, Blocks.STONE.defaultBlockState(), 2);
            var runtime = new ModuleMoveSet();
            runtime.tick(core);
            h.assertTrue(!runtime.powered(turn.id()), "A block beyond the 64-block diagonal counted as terrain");
            level.setBlock(inside, Blocks.STONE.defaultBlockState(), 2);
            runtime.tick(core);
            h.assertTrue(runtime.powered(turn.id()), "The wide diagonal missed its last in-range block");
            level.setBlock(inside, Blocks.AIR.defaultBlockState(), 2);
            // Simulate more move tables contending for this tick's obstacle budget.
            for (int i = 0; i < 10; i++) new ModuleMoveSet().tick(core);
            h.assertTrue(ContactSensorQuery.query(level, core, sensor).complete(), "Move scans starved Contact Sensor");
        } finally {
            original.forEach((p, state) -> level.setBlock(p, state, 2));
        }
        h.succeed();
    }

    private static CompoundTag vector(double x, double y, double z) {
        var tag = new CompoundTag();
        tag.putDouble("X", x);
        tag.putDouble("Y", y);
        tag.putDouble("Z", z);
        return tag;
    }
}
