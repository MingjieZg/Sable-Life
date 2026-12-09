package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_summon_tests")
@PrefixGameTestTemplate(false)
public final class SummonedMineGameTests {
    @GameTest(template = "combat", batch = "summon_mine_lifetime", timeoutTicks = 55)
    public static void ArcMineLandsAndTriggersAfterItsSummonExpires(GameTestHelper h) {
        var core = SlashGuardGameTests.core(h);
        var initial = ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST).world(core, false);
        ground(h, initial);
        var channel = core.wireless().channel(core.wireless().add());
        channel.set(0, 1);
        channel.set(6, 3);
        var area = core.modules().add("surface_field");
        area.edit("fieldDuration", 20, "");
        var mine = mine(core);
        mine.edit("enabled", 0, "");
        mine.edit("startDistance", 4, "");
        mine.edit(ModuleFields.MINE_DEPLOY_MODE, 1, "");
        mine.edit(ModuleFields.MINE_DEPLOY_TIME, 8, "");
        mine.edit("mineArmDelay", 5, "");
        mine.edit("sensorChannel", 1, "");
        mine.impactField(area.id());
        var summon = summon(core, mine);
        summon.edit("summonDuration", 3, "");
        summon.edit("summonMuzzleZ", 1, "");
        activate(h, core);

        var frame = core.modules().summonedWeapons.frame(summon.id());
        var points = core.modules().sensorMine().positions(mine.id());
        h.assertTrue(frame != null && points.size() == 1
                        && points.getFirst().subtract(frame.muzzle().add(frame.direction().scale(4))).horizontalDistanceSqr() < 1e-8,
                "The unmarked template did not plan one landing from the summoned muzzle");
        var landing = points.getFirst();
        h.runAfterDelay(5, () -> h.assertTrue(core.modules().summonedWeapons.frame(summon.id()) == null
                        && core.modules().sensorMine().positions(mine.id()).equals(points),
                "Weapon expiry removed the pending mine"));
        h.runAfterDelay(10, () -> {
            boolean landed = h.getLevel().getEntitiesOfClass(Display.ItemDisplay.class, new AABB(landing, landing).inflate(.5))
                    .stream().anyMatch(display -> display.saveWithoutId(new CompoundTag()).getCompound("item")
                            .getString("id").equals("minecraft:heavy_weighted_pressure_plate"));
            h.assertTrue(landed, "Pending arc did not land after the weapon expired");
        });
        h.runAfterDelay(15, () -> {
            var cow = EntityType.COW.create(h.getLevel());
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.setPos(landing);
            h.getLevel().addFreshEntity(cow);
            h.startSequence().thenWaitUntil(() -> h.assertTrue(core.modules().sensorMine().count() == 0, "Planted mine did not detonate"))
                    .thenExecute(() -> h.assertTrue(core.wireless().moduleContributions(0).getOrDefault(mine.id(), 0) > 0,
                            "Summon mine's pulse lost its template source"))
                    .thenExecuteAfter(2, () -> {
                        h.assertTrue(core.modules().surfaceFields.count() == 1 && cow.getHealth() < cow.getMaxHealth(),
                                "Disabled template lost its linked area when its summoned weapon expired");
                        cow.discard();
                        core.forceDeath();
                    }).thenSucceed();
        });
    }

    @GameTest(template = "combat", batch = "summon_mine_shared_capacity")
    public static void PlantedAndPendingMinesShareTheCoreLimit(GameTestHelper h) {
        var core = SlashGuardGameTests.core(h);
        var mark = ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST);
        ground(h, mark.world(core, false));
        var direct = mine(core);
        direct.anchors(java.util.List.of(mark));
        fill(direct);
        var pending = mine(core);
        pending.edit("enabled", 0, "");
        pending.edit(ModuleFields.MINE_DEPLOY_MODE, 1, "");
        pending.edit(ModuleFields.MINE_DEPLOY_TIME, 20, "");
        fill(pending);
        var summon = summon(core, pending);
        summon.edit("summonCount", 2, "");
        activate(h, core);

        h.assertTrue(core.modules().summonedWeapons.frames(summon.id()).size() == 2
                        && core.modules().sensorMine().positions(direct.id()).size() == 32
                        && core.modules().sensorMine().positions(pending.id()).size() == 32
                        && core.modules().sensorMine().count() == 64,
                "Summoned pending mines exceeded the shared 64-mine capacity or lost template ownership");
        core.forceDeath();
        h.assertTrue(core.modules().sensorMine().count() == 0, "Core death retained planted or pending mines");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "summon_mine_output_channel", timeoutTicks = 70)
    public static void SummonedMinePulsesStayWithTheirChannelAfterDeletion(GameTestHelper h) {
        var core = SlashGuardGameTests.core(h);
        var mark = ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST);
        ground(h, mark.world(core, false));
        for (int i = 0; i < 3; i++) {
            var channel = core.wireless().channel(core.wireless().add());
            channel.set(0, 1);
            channel.set(6, 3);
        }
        var mine = mine(core);
        mine.edit("enabled", 0, "");
        mine.edit("sensorChannel", 2, "");
        mine.edit("mineArmDelay", 0, "");
        mine.edit("minePulse", 20, "");
        summon(core, mine);
        var pending = summon(core, mine);
        pending.edit("startDistance", 9, "");
        pending.edit("summonWindup", 12, "");
        activate(h, core);

        var mines = core.modules().sensorMine();
        h.assertTrue(mines.count() == 1, "The first mine did not deploy or the second mine skipped its windup");
        var firstTarget = target(h, mines.positions(mine.id()).getFirst());
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pulse(core, mine, 1) > 0, "The first mine did not pulse channel 2"))
                .thenExecute(() -> {
                    firstTarget.discard();
                    h.assertTrue(core.wireless().remove(0) && mine.value("sensorChannel") == 1,
                            "The bound channel did not shift into slot 1");
                })
                .thenExecuteAfter(2, () -> h.assertTrue(pulse(core, mine, 0) > 0 && pulse(core, mine, 1) == 0,
                        "An already active summoned mine pulse moved to a different channel"))
                .thenWaitUntil(() -> h.assertTrue(mines.count() == 1 && pulse(core, mine, 0) == 0,
                        "Waiting for the older pulse to end and the windup mine to deploy"))
                .thenExecute(() -> {
                    var secondTarget = target(h, mines.positions(mine.id()).getFirst());
                    h.startSequence()
                            .thenWaitUntil(() -> h.assertTrue(pulse(core, mine, 0) > 0 && pulse(core, mine, 1) == 0,
                                    "The weapon still winding up retained the old channel slot"))
                            .thenExecute(() -> {
                                secondTarget.discard();
                                h.assertTrue(core.wireless().remove(0), "Could not delete the channel currently pulsing");
                            })
                            .thenExecuteAfter(2, () -> {
                                h.assertTrue(pulse(core, mine, 0) == 0 && core.wireless().output(0) == 0,
                                        "Deleting a bound channel redirected a summoned mine pulse to the successor");
                                core.forceDeath();
                            }).thenSucceed();
                });
    }

    private static int pulse(HeartBlockEntity core, VirtualModule source, int channel) {
        return core.wireless().moduleContributions(channel).getOrDefault(source.id(), 0);
    }

    @GameTest(template = "combat", batch = "summon_mine_selected_target")
    public static void TargetFeetUsesSelectedTargetAndRespectsTemplateRange(GameTestHelper h) {
        var core = SlashGuardGameTests.core(h);
        var origin = ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST).world(core, false);
        ground(h, origin);
        var near = target(h, origin.add(4, -1, -1));
        var far = target(h, origin.add(11, -1, 1));
        try {
            var shortMine = targetMine(core, 4);
            var longMine = targetMine(core, 16);
            var shortSummon = summon(core, shortMine);
            var longSummon = summon(core, longMine);
            for (var emitter : java.util.List.of(shortSummon, longSummon)) {
                emitter.edit("summonAim", 1, "");
                emitter.edit("summonTurnSpeed", 180, "");
            }
            var moves = core.modules().add("move_set").moveSet();
            moves.edit("add", 0, "", core.modules());
            moves.edit("action_add", 0, "0|" + shortSummon.id(), core.modules());
            moves.edit("action_add", 0, "0|" + longSummon.id(), core.modules());
            moves.edit("dispatchNear", 8, "0", core.modules());
            moves.edit("target", 1, "0", core.modules());
            activate(h, core);

            var mines = core.modules().sensorMine();
            var longPoints = mines.positions(longMine.id());
            h.assertTrue(core.modules().summonedWeapons.frame(shortSummon.id()) != null && mines.positions(shortMine.id()).isEmpty(),
                    "A tracked mine either failed to summon its weapon or fell back to the closer mob");
            h.assertTrue(longPoints.size() == 1 && longPoints.getFirst().subtract(far.position()).horizontalDistanceSqr() < 1e-8,
                    "Target-feet deployment did not bind the summon to the selected Move Set target");
            h.succeed();
        } finally {
            near.discard();
            far.discard();
            core.forceDeath();
        }
    }

    private static Cow target(GameTestHelper h, Vec3 position) {
        var target = EntityType.COW.create(h.getLevel());
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(position);
        h.getLevel().addFreshEntity(target);
        return target;
    }

    private static void ground(GameTestHelper h, Vec3 center) {
        var floor = BlockPos.containing(center.add(0, -3, 0));
        for (int x = -8; x <= 16; x++) {
            for (int z = -8; z <= 8; z++) h.getLevel().setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
        }
    }

    private static VirtualModule mine(HeartBlockEntity core) {
        var mine = core.modules().add(VirtualModule.SENSOR_MINE);
        mine.edit(ModuleFields.MINE_DEPLOY_MODE, 0, "");
        mine.edit("mineDetectRadius", 1.5, "");
        mine.edit("target", 1, "");
        mine.edit("blastDamage", 2, "");
        mine.edit("mineLifetime", 120, "");
        return mine;
    }

    private static void fill(VirtualModule mine) {
        mine.edit("mineSpread", 2, "");
        mine.edit("mineLength", 8, "");
        mine.edit("mineWidth", 4, "");
        mine.edit("mineSpacing", 1, "");
        mine.edit("mineArmDelay", 40, "");
    }

    private static VirtualModule targetMine(HeartBlockEntity core, int range) {
        var mine = mine(core);
        mine.edit("enabled", 0, "");
        mine.edit("releasePosition", 1, "");
        mine.edit("castTargetRange", range, "");
        return mine;
    }

    private static VirtualModule summon(HeartBlockEntity core, VirtualModule source) {
        var summon = core.modules().add("summoned_weapon");
        summon.summonAttack(source.id());
        summon.anchors(java.util.List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST)));
        summon.edit("startDistance", 3, "");
        summon.edit("target", 1, "");
        return summon;
    }

    private static void activate(GameTestHelper h, HeartBlockEntity core) {
        core.tryActivate(TestActors.creative(h.getLevel()));
        h.assertTrue(core.operational(), "Fixture core did not activate");
        core.modules().tick(core);
    }
}
