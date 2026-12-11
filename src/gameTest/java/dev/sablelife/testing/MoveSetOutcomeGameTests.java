package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleCombat;
import dev.sablelife.module.VirtualModule;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class MoveSetOutcomeGameTests {
    @GameTest(template = "combat", batch = "moveset_outcome_flame", timeoutTicks = 35)
    public static void ActualFlameDamageSelectsHit(GameTestHelper h) {
        branch(h, true, true);
    }

    @GameTest(template = "combat", batch = "moveset_outcome_flame", timeoutTicks = 35)
    public static void ActualFlameScanWithoutDamageSelectsMiss(GameTestHelper h) {
        branch(h, true, false);
    }

    @GameTest(template = "combat", batch = "moveset_outcome_flame", timeoutTicks = 35)
    public static void TimelineWithoutAnAttackSelectsOnlyCompleted(GameTestHelper h) {
        branch(h, false, false);
    }

    @GameTest(template = "combat", batch = "moveset_outcome_projectile", timeoutTicks = 35)
    public static void RoundStillInFlightIsNotAMiss(GameTestHelper h) {
        var heart = fixture(h);
        var modules = heart.modules();
        var gun = markedWeapon(heart, "gun");
        gun.edit("shotAim", 0, "");
        gun.edit("range", 6, "");
        gun.edit("speed", .5, "");
        gun.edit("interval", 100, "");
        gun.edit("explode", 0, "");
        var target = target(h, ModuleCombat.nozzle(heart, gun).add(0, -.7, 4));
        var missOutput = modules.add("wireless_redstone");
        var table = modules.add("move_set");
        move(h, modules, table, 0, gun, 0, .2);
        move(h, modules, table, 1, missOutput, 2, 1);
        modules.changed();
        heart.tryActivate(TestActors.creative(h.getLevel()));
        modules.tick(heart);

        var outcome = modules.moveOutcome(gun.id());
        h.assertTrue(outcome != null && outcome.pending() && !outcome.miss(), "The published round did not register as pending");
        h.runAfterDelay(7, () -> h.assertTrue(!HeartModules.triggered(gun, heart)
                        && outcome.pending() && !HeartModules.triggered(missOutput, heart),
                "The move reported a miss before its round finished traveling"));
        h.runAfterDelay(21, () -> {
            h.assertTrue(!outcome.pending() && outcome.miss() && HeartModules.triggered(missOutput, heart),
                    "The round reaching its actual range did not select the Miss branch");
            h.assertTrue(target.getHealth() == 20, "The test round unexpectedly hit the branch's target");
            target.discard();
            h.succeed();
        });
    }

    private static HeartBlockEntity fixture(GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(4, 6, 4));
        var marker = origin.east();
        level.setBlockAndUpdate(origin, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(marker, Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, marker),
                new BoundingBox3i(origin.getX(), origin.getY(), origin.getZ(), marker.getX(), marker.getY(), marker.getZ()));
        return (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static VirtualModule markedWeapon(HeartBlockEntity heart, String type) {
        var weapon = heart.modules().add(type);
        weapon.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos().east(), Direction.EAST)));
        return weapon;
    }

    private static Cow target(GameTestHelper h, Vec3 point) {
        var target = EntityType.COW.create(h.getLevel());
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        target.setHealth(20);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(point);
        h.getLevel().addFreshEntity(target);
        return target;
    }

    private static void branch(GameTestHelper h, boolean cast, boolean hit) {
        var heart = fixture(h);
        var modules = heart.modules();
        var flame = markedWeapon(heart, "flame");
        flame.edit("width", 2, "");
        flame.edit("range", 4, "");
        flame.edit("flameSpeed", 4, "");
        flame.edit("damage", 3, "");
        flame.edit("burn", 0, "");

        var nozzle = ModuleCombat.nozzle(heart, flame);
        var target = target(h, nozzle.add(hit ? 2 : 0, -.7, hit ? 0 : 4));

        var starter = cast ? flame : modules.add("wireless_redstone");
        var hitOutput = modules.add("wireless_redstone");
        var missOutput = modules.add("wireless_redstone");
        var completedOutput = modules.add("wireless_redstone");
        var table = modules.add("move_set");
        move(h, modules, table, 0, starter, 0, .4);
        move(h, modules, table, 1, hitOutput, 1, 1);
        move(h, modules, table, 2, missOutput, 2, 1);
        if (!cast) move(h, modules, table, 3, completedOutput, 4, 1);
        modules.changed();
        heart.tryActivate(TestActors.creative(h.getLevel()));
        modules.tick(heart);
        h.assertTrue(HeartModules.triggered(starter, heart), "Initial Move Set timeline did not start");
        h.assertTrue(!HeartModules.triggered(hitOutput, heart) && !HeartModules.triggered(missOutput, heart),
                "Previous-result branch started before the first move finished");

        h.runAfterDelay(16, () -> {
            h.assertTrue((target.getHealth() < 20) == hit, "Fixture produced the wrong real health outcome: " + target.getHealth());
            h.assertTrue(HeartModules.triggered(hitOutput, heart) == hit, "Wrong Hit branch state");
            h.assertTrue(HeartModules.triggered(missOutput, heart) == (cast && !hit), "Wrong Miss branch state");
            h.assertTrue(HeartModules.triggered(completedOutput, heart) == !cast, "Wrong Completed branch state");
            target.discard();
            h.succeed();
        });
    }

    private static void move(GameTestHelper h, HeartModules modules, VirtualModule table,
                             int row, VirtualModule action, int previousResult, double duration) {
        var moves = table.moveSet();
        var index = Integer.toString(row);
        h.assertTrue(moves.edit("add", 0, "", modules), "Move creation failed");
        h.assertTrue(moves.edit("action_add", 0, row + "|" + action.id(), modules), "Move action creation failed");
        h.assertTrue(moves.edit("action_duration", duration, row + "|0", modules), "Action duration edit failed");
        h.assertTrue(moves.edit("selection_mode", 1, index, modules), "Priority edit failed");
        h.assertTrue(moves.edit("dispatchBusy", 1, index, modules), "Busy duration edit failed");
        h.assertTrue(moves.edit("dispatchRest", 2, index, modules), "Rest duration edit failed");
        h.assertTrue(moves.edit("dispatchCooldown", 1200, index, modules), "Cooldown edit failed");
        h.assertTrue(moves.edit("dispatchResult", previousResult, index, modules), "Previous result edit failed");
    }
}
