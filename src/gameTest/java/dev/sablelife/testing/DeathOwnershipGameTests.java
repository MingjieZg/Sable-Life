package dev.sablelife.testing;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.BodyProtection;
import dev.sablelife.ownership.LifeLifecycle;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_cleanup_tests")
@PrefixGameTestTemplate(false)
public final class DeathOwnershipGameTests {
    private static HeartBlockEntity dying(GameTestHelper h) {
        var core = PartBreakGameTests.fixture(h, false);
        core.configure(100, 12);
        PartBreakGameTests.activate(h, core);
        core.forceDeath();
        h.assertTrue(core.health().state() == HeartState.DYING, "Death countdown did not start");
        return core;
    }

    private static BlockPos ordinary(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(new BlockPos(4, 55, 4));
        level.setBlockAndUpdate(p, Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(p.east(), Blocks.GOLD_BLOCK.defaultBlockState());
        return SubLevelAssemblyHelper.assembleBlocks(level, p, List.of(p, p.east()),
                new BoundingBox3i(p.getX(), p.getY(), p.getZ(), p.getX()+1, p.getY(), p.getZ()))
                .getPlot().getCenterBlock();
    }

    // Exercise Sable's actual block transfer in both directions, then glue the seam.
    private static void join(GameTestHelper h, List<BlockPos> from, BlockPos to) {
        var level = h.getLevel();
        var transform = new SubLevelAssemblyHelper.AssemblyTransform(from.getFirst(), to, 0, Rotation.NONE, level);
        h.assertTrue(transform.apply(from.getFirst()).equals(to), "Invalid assembly transform");
        SubLevelAssemblyHelper.moveBlocks(level, transform, from);
        h.assertTrue(Sable.HELPER.getContaining(level, to) == Sable.HELPER.getContaining(level, to.west()),
                "The two sections are not in the same plot");
        var glue = new SuperGlueEntity(level, SuperGlueEntity.span(to.west(), to));
        h.assertTrue(level.addFreshEntity(glue) && SuperGlueEntity.isGlued(level, to.west(), Direction.EAST, new HashSet<>()),
                "No glue across the seam");
    }

    private static void reload(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var core = (HeartBlockEntity) level.getBlockEntity(pos);
        var saved = core.saveWithoutMetadata(level.registryAccess());
        core.loadWithComponents(saved, level.registryAccess());
        HeartBlockEntity.serverTick(level, pos, core.getBlockState(), core);
    }

    @GameTest(template="combat", batch="death_join_ordinary")
    public static void ordinaryMergedIntoDyingThenReloaded(GameTestHelper h) {
        var core = dying(h);
        var p = core.getBlockPos();
        var extra = ordinary(h);
        join(h, List.of(extra, extra.east()), p.east(4));
        reload(h, p);
        checkOrdinary(h, core, p, p.east(4));
    }

    @GameTest(template="combat", batch="death_move_ordinary")
    public static void dyingMovedIntoOrdinary(GameTestHelper h) {
        var core = dying(h);
        var p = core.getBlockPos();
        var extra = ordinary(h);
        join(h, List.of(p, p.east(), p.east(2), p.east(3)), extra.east(2));
        reload(h, extra.east(2));
        checkOrdinary(h, core, extra.east(2), extra);
    }

    private static void checkOrdinary(GameTestHelper h, HeartBlockEntity core, BlockPos dead, BlockPos extra) {
        var level = h.getLevel();
        var data = BodyOwnership.get(level);
        var id = core.creatureId();
        h.assertTrue(data.owner(extra) == null && data.owner(extra.east()) == null, "Dying core claimed ordinary blocks");
        h.assertTrue(id.equals(data.owner(dead)) && id.equals(data.owner(dead.east(3))), "Death lost its original blocks");
        h.runAfterDelay(25, () -> {
            h.assertTrue(!data.hasOwned(id) && level.getBlockState(dead).isAir() && level.getBlockState(dead.east(3)).isAir(),
                    "Original blocks or records remain");
            h.assertTrue(level.getBlockState(extra).is(Blocks.GOLD_BLOCK) && level.getBlockState(extra.east()).is(Blocks.GOLD_BLOCK),
                    "Ordinary section was erased");
            h.succeed();
        });
    }

    @GameTest(template="combat", batch="death_join_live")
    public static void secondLifeRetainsOwnershipAndResumes(GameTestHelper h) {
        checkTwoLives(h, true);
    }

    @GameTest(template="combat", batch="death_join_live_reverse")
    public static void livingMovedIntoDyingKeepsItsBlocks(GameTestHelper h) {
        checkTwoLives(h, false);
    }

    private static void checkTwoLives(GameTestHelper h, boolean moveDead) {
        var core = dying(h);
        var id = core.creatureId();
        var p = core.getBlockPos();
        var other = PartBreakGameTests.fixture(h, false);
        PartBreakGameTests.activate(h, other);
        var q = other.getBlockPos();
        var owner = other.creatureId();
        var data = BodyOwnership.get(h.getLevel());
        var source = moveDead ? p : q;
        var destination = (moveDead ? q : p).east(4);
        join(h, List.of(source, source.east(), source.east(2), source.east(3)), destination);
        var dead = moveDead ? destination : p;
        var live = moveDead ? q : destination;
        reload(h, dead);
        reload(h, live);
        var survivor = (HeartBlockEntity) h.getLevel().getBlockEntity(live);
        h.assertTrue(id.equals(data.owner(dead)) && owner.equals(data.owner(live.east(3))), "Mixed owners changed");
        h.assertTrue(!survivor.operational(), "Two cores in one plot should conflict");
        h.runAfterDelay(25, () -> {
            h.assertTrue(!data.hasOwned(id) && h.getLevel().getBlockState(dead).isAir(), "Dead section still present");
            h.assertTrue(survivor.operational() && owner.equals(data.owner(live)) && owner.equals(data.owner(live.east(3)))
                    && h.getLevel().getBlockState(live.east(3)).is(Blocks.IRON_BLOCK), "Second core did not recover");
            h.succeed();
        });
    }

    @GameTest(template="combat", batch="death_add_block")
    public static void placementBeforeAndAfterDeath(GameTestHelper h) {
        var core = PartBreakGameTests.fixture(h, false);
        core.configure(100, 12);
        PartBreakGameTests.activate(h, core);
        var level = h.getLevel();
        var data = BodyOwnership.get(level);
        var p = core.getBlockPos().east(4);
        level.setBlockAndUpdate(p, Blocks.GOLD_BLOCK.defaultBlockState());
        BodyProtection.recordPlacement(level, p);
        h.assertTrue(core.creatureId().equals(data.owner(p)), "Live core missed a placement");
        core.forceDeath();
        level.setBlockAndUpdate(p.east(), Blocks.GOLD_BLOCK.defaultBlockState());
        BodyProtection.recordPlacement(level, p.east());
        h.assertTrue(data.owner(p.east()) == null && core.creatureId().equals(data.owner(p)), "Placement extended death cleanup");
        reload(h, core.getBlockPos());
        h.runAfterDelay(25, () -> {
            h.assertTrue(level.getBlockState(p).isAir() && level.getBlockState(p.east()).is(Blocks.GOLD_BLOCK),
                    "Placement boundary changed during cleanup");
            h.succeed();
        });
    }

    @GameTest(template="combat", batch="death_job_stale")
    public static void pendingJobOverridesStaleLivingSnapshot(GameTestHelper h) {
        var core = PartBreakGameTests.fixture(h, false);
        PartBreakGameTests.activate(h, core);
        var level = h.getLevel();
        var live = core.saveWithoutMetadata(level.registryAccess());
        core.forceDeath();
        var dying = core.saveWithoutMetadata(level.registryAccess());
        core.loadWithComponents(live, level.registryAccess());
        var extra = core.getBlockPos().east(4);
        level.setBlockAndUpdate(extra, Blocks.GOLD_BLOCK.defaultBlockState());
        var data = BodyOwnership.get(level);
        data.capture(core);
        h.assertTrue(core.health().state() == HeartState.ALIVE && data.owner(extra) == null,
                "Stale live state expanded a pending death job");
        core.loadWithComponents(dying, level.registryAccess());
        LifeLifecycle.get(level.getServer()).cancel(core.creatureId());
        data.capture(core);
        h.assertTrue(data.owner(extra) == null, "Dying core expanded ownership before rescheduling");
        LifeLifecycle.get(level.getServer()).schedule(core);
        h.succeed();
    }
}
