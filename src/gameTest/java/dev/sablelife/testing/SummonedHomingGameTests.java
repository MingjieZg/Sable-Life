package dev.sablelife.testing;

import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.attack.ModuleShot;
import dev.sablelife.attack.ProjectileBudget;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.ModuleSummonedWeapon;
import dev.sablelife.module.VirtualModule;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.ArrayList;

@GameTestHolder("sablelife_summon_tests")
@PrefixGameTestTemplate(false)
public final class SummonedHomingGameTests {
    private record Setup(HeartBlockEntity core, VirtualModule template, VirtualModule weapon, Vec3 origin) {}

    private static Setup setup(GameTestHelper helper, int projectiles) {
        var core = SlashGuardGameTests.core(helper);
        var pin = core.modules().add("hover_anchor");
        pin.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
        pin.edit("hoverRotation", 1, "");

        var template = core.modules().add("homing");
        template.edit("enabled", 0, "");
        template.edit("homingCount", projectiles, "");
        template.edit("homingOffset", .5, "");
        template.edit("homingHeight", 0, "");
        template.edit("homingPlane", 1, "");
        template.edit("target", 1, "");
        template.edit("targetRange", 32, "");
        template.edit("lineOfSight", 0, "");
        template.edit("explode", 0, "");
        template.edit("interval", 1000, "");

        var weapon = core.modules().add("summoned_weapon");
        weapon.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST)));
        weapon.edit("startDistance", 3, "");
        weapon.edit("summonMuzzleZ", 1, "");
        weapon.edit("summonPosition", 1, "");

        var author = TestActors.creative(helper.getLevel());
        author.setPos(ModuleSummonedWeapon.position(core, weapon));
        var menu = new HeartDashboardMenu(1, author.getInventory(), core);
        helper.assertTrue(menu.action(author, core.modules().revision(), weapon.id(), "edit", "summonAttack",
                core.modules().all().indexOf(template) + 1, ""), "Summon action rejected the Homing template");
        return new Setup(core, template, weapon, ModuleSummonedWeapon.position(core, weapon));
    }

    private static Cow cow(GameTestHelper helper, Vec3 position) {
        var cow = EntityType.COW.create(helper.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(position.subtract(0, cow.getBbHeight() * .5, 0));
        helper.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static List<ModuleShot> projectiles(GameTestHelper helper, Setup setup) {
        return helper.getLevel().getEntitiesOfClass(ModuleShot.class, new AABB(setup.origin, setup.origin).inflate(32),
                shot -> shot.homingProjectile() && setup.core.creatureId().equals(shot.attackOwner()));
    }

    @GameTest(template = "combat", batch = "summon_homing_target", timeoutTicks = 35)
    public static void HomingUsesTheInheritedTargetAndExpiresWithTheWeapon(GameTestHelper helper) {
        var setup = setup(helper, 2);
        setup.weapon.edit("summonAim", 1, "");
        setup.weapon.edit("summonTurnSpeed", 180, "");
        setup.weapon.edit("summonDuration", 18, "");
        setup.template.edit("targetMultiple", 1, "");
        setup.template.edit("homingDeploy", 3, "");
        setup.template.edit("chargeTime", 4, "");
        setup.template.edit("speed", .25, "");
        var target = cow(helper, setup.origin.add(0, 0, 10));
        var alternative = cow(helper, setup.origin.add(3, 0, 0));

        var modules = setup.core.modules();
        var moves = modules.add("move_set").moveSet();
        moves.edit("add", 0, "", modules);
        moves.edit("action_add", 0, "0|" + setup.weapon.id(), modules);
        moves.edit("dispatchNear", 8, "0", modules);
        moves.edit("action_duration", .05, "0|0", modules);
        setup.core.tryActivate(TestActors.creative(helper.getLevel()));
        modules.tick(setup.core);

        var frame = modules.summonedWeapons.frame(setup.weapon.id());
        var volley = projectiles(helper, setup);
        helper.assertTrue(frame != null && frame.direction().z > .999 && volley.size() == 2,
                "Tracking summon did not deploy its Homing salvo toward the Move Set target");
        helper.assertTrue(volley.stream().allMatch(shot -> setup.template.id().equals(shot.homingModule())
                        && shot.position().distanceToSqr(frame.muzzle()) < 1e-9 && !shot.shouldBeSaved()),
                "Summoned Homing lost its template identity, muzzle or transient lifetime");

        helper.runAfterDelay(10, () -> {
            UUID expected = target.getUUID();
            helper.assertTrue(modules.moveTarget(setup.weapon.id()) == null
                            && volley.stream().allMatch(shot -> expected.equals(shot.homingTarget())),
                    "Homing changed the inherited target after the Move Set action ended");
            helper.assertTrue(!setup.template.enabled() && setup.template.anchors().isEmpty(),
                    "Summoning changed the template's settings");
        });
        helper.runAfterDelay(22, () -> {
            helper.assertTrue(volley.stream().allMatch(ModuleShot::isRemoved) && projectiles(helper, setup).isEmpty(),
                    "Expired weapon left its projectiles alive");
            setup.core.forceDeath();
            target.discard();
            alternative.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "combat", batch = "summon_homing_budget", timeoutTicks = 30)
    public static void FormationSharesTheProjectileBudgetAndCleansUpOnCoreDeath(GameTestHelper helper) {
        assertProjectileBudget(helper, 128, 0, 96);
    }

    @GameTest(template = "combat", batch = "summon_homing_shares_gun_budget")
    public static void GunFireLeavesRoomForOneCompleteSummonedVolley(GameTestHelper helper) {
        assertProjectileBudget(helper, 64, 2, 32);
    }

    @GameTest(template = "combat", batch = "summon_homing_dimension_retry", timeoutTicks = 40)
    public static void FreeingDimensionCapacityResumesTheWaitingVolley(GameTestHelper helper) {
        var setup = setup(helper, 32);
        var level = helper.getLevel();
        var spot = helper.absolutePos(new BlockPos(9, 40, 8));
        level.setBlockAndUpdate(spot, SableLife.HEART.get().defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, spot, List.of(spot),
                new BoundingBox3i(spot.getX(), spot.getY(), spot.getZ(), spot.getX(), spot.getY(), spot.getZ()));
        var other = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        other.configure(100, 60);
        var setting = (ModConfigSpec.IntValue) SableLifeServerConfig.SPEC.getValues().get("maximumProjectilesPerWorld");
        int previous = setting.get();
        var target = cow(helper, setup.origin.add(6, 0, 0));
        var filler = new ArrayList<ModuleShot>();
        var cleanup = (Runnable) () -> {
            setting.set(previous);
            filler.forEach(ModuleShot::discard);
            setup.core.forceDeath();
            other.forceDeath();
            target.discard();
        };

        setting.set(256);
        try {
            other.tryActivate(TestActors.creative(level));
            setup.core.tryActivate(TestActors.creative(level));
            helper.assertTrue(other.operational() && setup.core.operational(), "Two active cores were required");
            setup.template.edit("homingDeploy", 30, "");
            for (int i = ProjectileBudget.count(level); i < 256; i++) {
                var owner = i % 2 == 0 ? setup.core : other;
                var shot = new ModuleShot(level, setup.origin.add(0, 9, 0), Vec3.ZERO, new VirtualModule("gun"), owner);
                helper.assertTrue(level.addFreshEntity(shot), "Could not fill the shared dimension budget");
                filler.add(shot);
            }
            helper.assertTrue(filler.size() > 32 && ProjectileBudget.count(level) == 256,
                    "Dimension budget was not full with projectiles from both cores");
            setup.core.modules().tick(setup.core);
            helper.assertTrue(projectiles(helper, setup).isEmpty(), "A salvo deployed at the dimension limit");
            for (int i = 0; i < 32; i++) filler.get(i).discard();

            helper.runAfterDelay(14, () -> {
                try {
                    helper.assertTrue(projectiles(helper, setup).size() == 32,
                            "The waiting weapon did not resume with one full salvo");
                    helper.assertTrue(ProjectileBudget.count(level) <= 256, "The resumed salvo exceeded the dimension limit");
                } finally {
                    cleanup.run();
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    @GameTest(template = "combat", batch = "summon_homing_chunk_budget", timeoutTicks = 180)
    public static void ProjectileChunkReloadRetiresSummonedShotsAndCountsRestoredShots(GameTestHelper helper) {
        var setup = setup(helper, 1);
        var level = helper.getLevel();
        var distant = BlockPos.containing(setup.origin.add(2048, 0, 2048));
        var chunk = new ChunkPos(distant);
        var point = distant.getCenter();
        setup.weapon.edit("enabled", 0, "");
        setup.template.edit("chargeTime", 1000, "");
        var emitter = new VirtualModule.Emitter(point, new Vec3(1, 0, 0), new org.joml.Quaterniond(), UUID.randomUUID());
        setup.template.emitter(emitter);
        setup.core.tryActivate(TestActors.creative(level));
        var homing = ModuleShot.homing(level, point, point, setup.template, setup.core, 0);
        var mortar = new VirtualModule("mortar");
        mortar.emitter(emitter);
        var shell = new ModuleShot(level, point, new Vec3(0, 2, 0), mortar, setup.core);
        var ordinary = new ModuleShot(level, point, Vec3.ZERO, new VirtualModule("gun"), setup.core);
        var fixture = List.of(homing, shell, ordinary);
        int ownerLimit = SableLifeServerConfig.maximumProjectilesPerCreature();
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(distant), "Projectile chunk is not ticking"))
                .thenExecute(() -> {
                    for (var shot : fixture)
                        helper.assertTrue(level.addFreshEntity(shot) && shot.isAddedToLevel(), "Could not spawn a fixture projectile");
                    helper.assertTrue(ProjectileBudget.canSpawn(level, setup.core.creatureId(), ownerLimit - 3)
                                    && !ProjectileBudget.canSpawn(level, setup.core.creatureId(), ownerLimit - 2),
                            "The three projectiles were not counted within the owner's capacity");
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(ordinary.isRemoved(), "Projectile chunk did not save and unload"))
                .thenExecute(() -> {
                    level.setChunkForced(chunk.x, chunk.z, true);
                    level.getChunk(chunk.x, chunk.z);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(ordinary.getUUID()) instanceof ModuleShot,
                        "The ordinary projectile did not reload from disk"))
                .thenExecute(() -> {
                    var restored = level.getEntity(ordinary.getUUID());
                    try {
                        for (var shot : List.of(homing, shell))
                            helper.assertTrue(shot.isRemoved() && level.getEntity(shot.getUUID()) == null,
                                    "A retired summoned projectile returned from the reloaded chunk");
                        helper.assertTrue(restored != ordinary
                                        && ProjectileBudget.canSpawn(level, setup.core.creatureId(), ownerLimit - 1)
                                        && !ProjectileBudget.canSpawn(level, setup.core.creatureId(), ownerLimit),
                                "The restored ordinary projectile did not count exactly once");
                    } finally {
                        restored.discard();
                        fixture.forEach(ModuleShot::discard);
                        level.setChunkForced(chunk.x, chunk.z, false);
                        setup.core.forceDeath();
                    }
                }).thenSucceed();
    }

    private static void assertProjectileBudget(GameTestHelper helper, int budget, int guns, int expectedHoming) {
        var setup = setup(helper, 32);
        setup.weapon.edit("summonCount", 3, "");
        setup.weapon.edit("summonFormation", 1, "");
        setup.weapon.edit("summonSpacing", 0, "");
        setup.template.edit("homingDeploy", 30, "");
        var core = setup.core;
        for (int i = 0; i < guns; i++) {
            var gun = core.modules().add("gun");
            gun.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.WEST)));
            gun.edit("arrows", 9, "");
            gun.edit("shotAim", 0, "");
        }
        var target = cow(helper, setup.origin.add(6, 0, 0));
        var setting = (ModConfigSpec.IntValue) SableLifeServerConfig.SPEC.getValues().get("maximumProjectilesPerCreature");
        int previous = setting.get();
        setting.set(budget);
        try {
            core.tryActivate(TestActors.creative(helper.getLevel()));
            core.modules().tick(core);
            var shots = helper.getLevel().getEntitiesOfClass(ModuleShot.class, new AABB(setup.origin, setup.origin).inflate(32),
                    shot -> core.creatureId().equals(shot.attackOwner()));
            var volley = shots.stream().filter(ModuleShot::homingProjectile).toList();
            try {
                helper.assertTrue(core.modules().summonedWeapons.frames(setup.weapon.id()).size() == 3,
                        "Expected three summoned weapons");
                helper.assertTrue(shots.size() - volley.size() == guns * 9, "Expected the ordinary gun modules to fire first");
                helper.assertTrue(volley.size() == expectedHoming,
                        "Expected " + expectedHoming + " summoned projectiles, found " + volley.size());
                core.forceDeath();
                helper.assertTrue(volley.stream().allMatch(ModuleShot::isRemoved),
                        "Core death left hovering summoned projectiles alive");
            } finally {
                shots.forEach(ModuleShot::discard);
            }
        } finally {
            setting.set(previous);
            target.discard();
        }
        helper.succeed();
    }
}
