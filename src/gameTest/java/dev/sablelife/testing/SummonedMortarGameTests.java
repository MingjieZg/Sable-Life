package dev.sablelife.testing;

import dev.sablelife.attack.ModuleShot;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("sablelife_summon_tests")
@PrefixGameTestTemplate(false)
public final class SummonedMortarGameTests {
    private record Setup(HeartBlockEntity core, VirtualModule mortar, VirtualModule summon) {}

    @GameTest(template = "combat", batch = "summon_mortar_fixed")
    public static void FixedSummonLaunchesNativeMortarShellAtTemplateAngle(GameTestHelper h) {
        var setup = setup(h);
        activate(h, setup.core());
        var frame = setup.core().modules().summonedWeapons.frame(setup.summon().id());
        var shot = shell(h, setup);
        var velocity = shot.getDeltaMovement();
        var horizontal = velocity.multiply(1, 0, 1);
        h.assertTrue(frame != null && shot.position().distanceToSqr(frame.muzzle()) < 1e-9
                        && horizontal.normalize().distanceToSqr(frame.direction().multiply(1, 0, 1).normalize()) < 1e-8
                        && Math.abs(Math.atan2(velocity.y, horizontal.length()) - Math.toRadians(55)) < 1e-8,
                "Fixed summoned mortar did not use the weapon's muzzle and the template's launch angle");
        h.assertTrue(!setup.mortar().enabled() && setup.mortar().anchors().isEmpty()
                        && setup.mortar().value("aimMode") == 1, "Summoning changed the original mortar template");
        shot.discard();
        setup.core().modules().summonedWeapons.clear();
        h.succeed();
    }

    @GameTest(template = "combat", batch = "summon_mortar_tracked")
    public static void TargetedSummonSolvesOneShellForTheMoveSetsTarget(GameTestHelper h) {
        var setup = setup(h);
        var core = setup.core();
        var summon = setup.summon();
        summon.edit("summonAim", 1, "");
        summon.edit("summonTurnSpeed", 180, "");
        var center = ModuleArena.corePosition(core);
        var chosen = cow(h, center.add(3, 0, 10));
        var nearer = cow(h, center.add(5, 0, 0));
        var moves = core.modules().add("move_set").moveSet();
        moves.edit("add", 0, "", core.modules());
        moves.edit("action_add", 0, "0|" + summon.id(), core.modules());
        moves.edit("dispatchNear", 8, "0", core.modules());
        moves.edit("inheritMoveTarget", 1, "0", core.modules());
        activate(h, core);
        var frame = core.modules().summonedWeapons.frame(summon.id());
        var shell = shell(h, setup);
        var desired = chosen.position().subtract(frame.muzzle()).multiply(1, 0, 1).normalize();
        var direction = shell.getDeltaMovement().multiply(1, 0, 1).normalize();
        h.assertTrue(chosen.getUUID().equals(core.modules().moveTarget(summon.id()))
                        && shell.position().distanceToSqr(frame.muzzle()) < 1e-9 && direction.distanceToSqr(desired) < 1e-8,
                "Tracked mortar selected an independent target or missed the summoned muzzle");
        shell.discard();
        chosen.discard();
        nearer.discard();
        core.modules().summonedWeapons.clear();
        h.succeed();
    }

    @GameTest(template = "combat", batch = "summon_mortar_limit")
    public static void SummonedMortarsShareLiveShellLimitAndClearWithCore(GameTestHelper h) {
        var setup = setup(h);
        var core = setup.core();
        var summon = setup.summon();
        summon.edit("summonCount", 32, "");
        core.modules().copy(summon.id());
        core.modules().copy(summon.id());
        activate(h, core);
        var center = ModuleArena.corePosition(core);
        var shots = h.getLevel().getEntitiesOfClass(ModuleShot.class, new AABB(center, center).inflate(24),
                shot -> core.creatureId().equals(shot.attackOwner()));
        h.assertTrue(shots.size() == 64 && shots.stream().noneMatch(ModuleShot::shouldBeSaved),
                "Expected 64 transient mortar shells shared by all summoned groups: " + shots.size());
        core.modules().summonedWeapons.clear();
        h.assertTrue(shots.stream().allMatch(ModuleShot::isRemoved), "Core cleanup left summoned mortar shells flying");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "summon_mortar_late_impact", timeoutTicks = 45)
    public static void FiredShellLeavesItsFullDurationFieldAfterSummonExpiry(GameTestHelper h) {
        var setup = setup(h);
        var core = setup.core();
        var field = core.modules().add("surface_field");
        field.edit("fieldRadius", .5, "");
        field.edit("fieldDuration", 20, "");
        setup.mortar().impactField(field.id());
        setup.mortar().edit("explode", 0, "");
        setup.mortar().edit("speed", .5, "");
        setup.summon().edit("summonDuration", 2, "");
        activate(h, core);
        var shot = shell(h, setup);

        h.runAfterDelay(4, () -> {
            core.modules().summonedWeapons.tick(core);
            h.assertTrue(!core.modules().summonedWeapons.using(setup.mortar().id()) && !shot.isRemoved()
                            && !setup.mortar().enabled(), "Expected an in-flight shell after its launcher expired");
            var forward = shot.getDeltaMovement().multiply(1, 0, 1).normalize();
            var center = BlockPos.containing(shot.position().add(forward.scale(2)));
            var across = Direction.getNearest(forward.x, 0, forward.z).getClockWise();
            for (int width = -1; width <= 1; width++) {
                for (int height = -2; height <= 3; height++) {
                    h.getLevel().setBlockAndUpdate(center.relative(across, width).above(height), Blocks.STONE.defaultBlockState());
                }
            }
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(shot.isRemoved(), "Fired shell did not collide with the wall");
            core.modules().surfaceFields.tick(core);
            h.assertTrue(core.modules().surfaceFields.count() == 1, "Late impact did not leave its persistent field");
        });
        h.runAfterDelay(36, () -> {
            core.modules().surfaceFields.tick(core);
            h.assertTrue(core.modules().surfaceFields.count() == 0, "Late impact field did not expire on its own timer");
            core.forceDeath();
            h.succeed();
        });
    }

    private static Setup setup(GameTestHelper h) {
        var core = SlashGuardGameTests.core(h);
        var mortar = core.modules().add("mortar");
        mortar.edit("enabled", 0, "");
        mortar.edit("aimMode", 1, "");
        mortar.edit("targetMultiple", 1, "");
        mortar.edit("launchAngle", 55, "");
        mortar.edit("speed", 4, "");
        mortar.edit("interval", 100, "");
        var summon = core.modules().add("summoned_weapon");
        summon.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST)));
        summon.summonAttack(mortar.id());
        summon.edit("target", 1, "");
        summon.edit("startDistance", 3, "");
        summon.edit("summonMuzzleZ", 1, "");
        return new Setup(core, mortar, summon);
    }

    private static net.minecraft.world.entity.animal.Cow cow(GameTestHelper h, Vec3 feet) {
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(feet);
        h.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static void activate(GameTestHelper h, HeartBlockEntity core) {
        core.tryActivate(TestActors.creative(h.getLevel()));
        core.modules().tick(core);
    }

    private static ModuleShot shell(GameTestHelper h, Setup setup) {
        var center = ModuleArena.corePosition(setup.core());
        var shots = h.getLevel().getEntitiesOfClass(ModuleShot.class, new AABB(center, center).inflate(24),
                shot -> setup.core().creatureId().equals(shot.attackOwner()));
        h.assertTrue(shots.size() == 1, "Expected exactly one summoned mortar shell: " + shots.size());
        return shots.getFirst();
    }
}
