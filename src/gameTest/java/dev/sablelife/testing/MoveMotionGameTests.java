package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.MoveRules;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class MoveMotionGameTests {
    private record Fixture(HeartBlockEntity core, ServerSubLevel body, BlockPos foot) {}

    @GameTest(template = "combat", batch = "moveset_own_motion")
    public static void ContinuousPoseMotionCountsButTeleportDoesNot(GameTestHelper h) {
        var f = fixture(h);
        var motion = new Motion();
        long tick = h.getLevel().getGameTime();
        var moving = rule(1, 4);
        var slow = rule(2, .25);
        h.assertTrue(!motion.ready(f.core(), slow, tick), "An unseeded pose produced a false stationary sample");
        var pose = f.body().logicalPose();
        f.body().latestLinearVelocity.zero();
        f.body().latestAngularVelocity.zero();
        pose.position().add(.25, .1, 0);
        pose.orientation().rotateY(Math.toRadians(3));
        h.assertTrue(motion.ready(f.core(), moving, tick + 1) && motion.ready(f.core(), rule(3, 1), tick + 1)
                        && motion.ready(f.core(), rule(5, 50), tick + 1) && !motion.ready(f.core(), rule(4, 1), tick + 1),
                "The shared sample lost continuous forced displacement, measured rotation, or the vertical direction");
        pose.position().add(7, 0, 0);
        h.assertTrue(!motion.ready(f.core(), moving, tick + 2) && !motion.ready(f.core(), slow, tick + 2),
                "A discontinuous teleport was classified as ordinary motion");
        h.assertTrue(motion.ready(f.core(), slow, tick + 3), "Motion did not resume observation after teleport");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "moveset_own_motion")
    public static void GroundedAndLandedRequireStableSupportUnderTheMark(GameTestHelper h) {
        var f = fixture(h);
        var mark = ModuleAnchor.create(f.core(), f.core().getBlockPos().east(), Direction.DOWN);
        h.assertTrue(mark != null, "Could not mark the test foot");
        var grounded = rule(6, 0);
        setMark(grounded, mark);
        var landing = rule(7, 0);
        setMark(landing, mark);
        landing = MoveRules.load(landing.save());
        h.assertTrue(mark.equals(landing.groundMark()), "Saving the move changed the ground probe anchor");

        var level = h.getLevel();
        var floor = f.foot().below();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var motion = new Motion();
        long tick = level.getGameTime();
        motion.observe(f.core(), landing, tick);
        h.assertTrue(motion.ready(f.core(), grounded, tick + 1) && !motion.ready(f.core(), landing, tick + 1),
                "Starting on a floor produced a false landing");
        level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(f.foot(), Blocks.STONE.defaultBlockState());
        motion.observe(f.core(), landing, tick + 2);
        h.assertTrue(!motion.ready(f.core(), grounded, tick + 3), "A high side collision was treated as a supporting top");
        level.setBlockAndUpdate(f.foot(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        h.assertTrue(!motion.ready(f.core(), landing, tick + 4), "A single contact sample bypassed landing confirmation");
        h.assertTrue(motion.ready(f.core(), grounded, tick + 5) && motion.ready(f.core(), landing, tick + 5),
                "The marked foot failed to report its confirmed ground contact");
        h.assertTrue(!motion.ready(f.core(), landing, tick + 6), "Standing on the floor repeated the landing edge");
        h.succeed();
    }

    private static MoveRules rule(int mode, double threshold) {
        var rules = new MoveRules();
        if (!rules.edit("dispatchMotion", mode, "") || !rules.edit("dispatchMotionThreshold", threshold, ""))
            throw new IllegalArgumentException("Invalid motion test rule");
        return rules;
    }

    private static void setMark(MoveRules rules, ModuleAnchor mark) {
        try {
            var setter = MoveRules.class.getDeclaredMethod("groundMark", ModuleAnchor.class);
            setter.setAccessible(true);
            setter.invoke(rules, mark);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not assign test ground marker", error);
        }
    }

    private static final class Motion {
        private final Class<?> type;
        private final Object instance;

        Motion() {
            try {
                type = Class.forName("dev.sablelife.module.MoveMotion");
                var constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                instance = constructor.newInstance();
            } catch (ReflectiveOperationException error) {
                throw new AssertionError("Could not construct motion fixture", error);
            }
        }

        boolean ready(HeartBlockEntity core, MoveRules rules, long tick) {
            return (Boolean)invoke("ready", core, rules, tick);
        }

        void observe(HeartBlockEntity core, MoveRules rules, long tick) {
            invoke("observe", core, rules, tick);
        }

        private Object invoke(String method, HeartBlockEntity core, MoveRules rules, long tick) {
            try {
                var operation = type.getDeclaredMethod(method, HeartBlockEntity.class, MoveRules.class, long.class);
                operation.setAccessible(true);
                return operation.invoke(instance, core, rules, tick);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError("Could not sample motion fixture", error);
            }
        }
    }

    private static Fixture fixture(GameTestHelper h) {
        var level = h.getLevel();
        var base = h.absolutePos(new BlockPos(4, 20, 4));
        var foot = base.east();
        level.setBlockAndUpdate(base, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(foot, Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(base.getX(), base.getY(), base.getZ(), foot.getX(), foot.getY(), foot.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, base, List.of(base, foot), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        return new Fixture(core, body, foot);
    }

    private MoveMotionGameTests() {}
}
