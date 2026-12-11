package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.attack.ModuleShot;
import dev.sablelife.attack.ShotTrajectory;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleCombat;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModuleSphereBlast;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@GameTestHolder("sablelife_long_range_tests")
public final class LongRangeCombatGameTests {
    private static final String TEMPLATE = "sablelife_long_range_tests:combat";
    private static final int DISTANCE = 248;
    private static final int LANE_LENGTH = 272;
    private static final int LANE_MARGIN = 16;

    private record Attack(String type, String range, int distance, int flightTicks, Map<String, Double> settings) {}

    @GameTestGenerator
    public static List<TestFunction> remoteAttacks() {
        var attacks = List.of(
                new Attack("laser", "beamLength", DISTANCE, 12, Map.of("chargeTime", 0., "beamHits", 1.)),
                new Attack("gun", "range", DISTANCE, 50, Map.of("speed", 8.)),
                new Attack("slash", "range", DISTANCE, 85, Map.of("slashSpeed", 80.)),
                new Attack("flame", "range", DISTANCE, 85, Map.of("flameSpeed", 4.)),
                new Attack("sphere_blast", "sphereDistance", 256, 12, Map.of("chargeTime", 0.)),
                new Attack("homing", "targetRange", DISTANCE, 155,
                        Map.of("homingDeploy", 0., "chargeTime", 0., "speed", 2., "homingLife", 220.)),
                new Attack("mortar", "targetRange", DISTANCE, 180,
                        Map.of("aimMode", 1., "startDistance", 1., "speed", 4., "explode", 1., "blastDamage", 8.)),
                new Attack("ground_strike", "strikeRange", DISTANCE, 40,
                        Map.of("strikeMode", 2., "warningTime", 5., "strikeSpeed", 8.)),
                new Attack("quake", "quakeRange", DISTANCE, 85,
                        Map.of("quakeSpeed", 4., "warningTime", 1., "quakeGrounded", 1.))
        );
        var tests = new ArrayList<TestFunction>();
        for (var attack : attacks) {
            tests.add(new TestFunction("long_range_" + attack.type(), attack.type() + "_hits_at_range",
                    TEMPLATE, attack.flightTicks() + 200, 0, true, h -> hitsAtRange(h, attack)));
        }
        return List.copyOf(tests);
    }

    private static void hitsAtRange(GameTestHelper h, Attack attack) {
        var level = h.getLevel();
        var block = h.absolutePos(new BlockPos(2048 + 4, 145, 2048 + 4));
        forLaneChunks(block, chunk -> {
            level.setChunkForced(chunk.x, chunk.z, true);
            level.getChunk(chunk.x, chunk.z);
        });
        h.startSequence().thenWaitUntil(() -> forLaneChunks(block, chunk ->
                h.assertTrue(level.isPositionEntityTicking(chunk.getWorldPosition()),
                        "Attack lane chunk is not entity ticking at " + chunk)))
                .thenExecute(() -> fireAtTarget(h, attack, level, block));
    }

    private static void fireAtTarget(GameTestHelper h, Attack attack, ServerLevel level, BlockPos block) {
        level.setBlockAndUpdate(block, SableLife.HEART.get().defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, block, List.of(block),
                new BoundingBox3i(block.getX(), block.getY(), block.getZ(), block.getX(), block.getY(), block.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var mark = ModuleAnchor.create(core, core.getBlockPos(), Direction.EAST);
        var hover = core.modules().add("hover_anchor");
        hover.anchors(List.of(mark));
        hover.edit("trigger", 0, "");
        hover.edit("hoverRotation", 1, "");

        var weapon = core.modules().add(attack.type());
        weapon.anchors(List.of(mark));
        weapon.edit("trigger", 0, "");
        if (ModuleFields.find(attack.type(), "target") != null) set(h, weapon, "target", 1);
        set(h, weapon, "interval", Math.min(400, ModuleFields.find(attack.type(), "interval").max()));
        set(h, weapon, attack.range(), 256);
        h.assertTrue(VirtualModule.load(weapon.save()).value(attack.range()) == 256,
                attack.type() + " could not keep its 256 block setting after save/load");
        attack.settings().forEach((key, value) -> set(h, weapon, key, value));
        var origin = switch (attack.type()) {
            case "sphere_blast" -> ModuleSphereBlast.start(core, weapon);
            case "quake", "ground_strike" -> mark.world(core, false);
            default -> ModuleCombat.nozzle(core, weapon);
        };
        var far = attack.type().equals("sphere_blast") ? ModuleSphereBlast.center(core, weapon)
                : origin.add(attack.distance(), 0, 0);
        if (attack.type().equals("sphere_blast")) {
            h.assertTrue(Math.abs(far.distanceTo(origin) - 256) < .001,
                    "Sphere blast center did not resolve 256 blocks from its release point");
        }
        layFloor(level, block, far);
        boolean grounded = List.of("mortar", "ground_strike", "quake").contains(attack.type());
        var victim = target(level, new Vec3(far.x, grounded ? block.getY() : far.y - .4, far.z));
        var beyond = attack.type().equals("laser") ? target(level, origin.add(264, -.4, 0)) : null;
        h.assertTrue(level.getEntitiesOfClass(Pig.class, victim.getBoundingBox(), entity -> entity == victim).contains(victim),
                "Target chunk was not ready for entity queries");
        core.tryActivate(TestActors.creative(level));
        h.assertTrue(core.operational(), "Core activation failed");
        var shells = new ArrayList<ModuleShot>();
        if (attack.type().equals("mortar")) {
            var velocities = ShotTrajectory.previewVelocities(level, core, weapon);
            h.assertTrue(!velocities.isEmpty(), "No legal ballistic solution for the 248-block target");
            var landing = ShotTrajectory.trace(level, ModuleCombat.nozzle(core, weapon), velocities.getFirst()).landing();
            h.assertTrue(landing != null && landing.distanceTo(victim.position()) <= weapon.value("blastRadius"),
                    "Previewed shell does not land within blast radius: " + landing);
            h.runAfterDelay(5, () -> {
                shells.addAll(level.getEntitiesOfClass(ModuleShot.class, new AABB(origin, origin).inflate(26), ModuleShot::mortar));
                h.assertTrue(!shells.isEmpty(), "The core did not launch a mortar shell");
            });
        }
        float health = victim.getHealth();
        h.runAfterDelay(attack.flightTicks(), () -> {
            try {
                h.assertTrue(victim.getHealth() < health, attack.type() + " missed at " + attack.distance() + " blocks"
                        + (shells.isEmpty() ? "" : ", shell at " + shells.getFirst().position() + " after "
                        + shells.getFirst().tickCount + " ticks (" + shells.getFirst().getRemovalReason() + ")"
                        + ", target at " + victim.position()));
                if (beyond != null) {
                    h.assertTrue(beyond.getHealth() == beyond.getMaxHealth(), "Beam hit beyond 256 blocks");
                }
                System.out.printf("LONG_RANGE_HIT %s distance=%d damage=%.2f%n",
                        attack.type(), attack.distance(), health - victim.getHealth());
                h.succeed();
            } finally {
                victim.discard();
                if (beyond != null) beyond.discard();
                core.resetForCreative(TestActors.creative(level));
            }
        });
    }

    private static void set(GameTestHelper h, VirtualModule module, String key, double value) {
        h.assertTrue(module.edit(key, value, "") && module.value(key) == value,
                module.type() + " rejected " + key + "=" + value);
    }

    private static Pig target(ServerLevel level, Vec3 position) {
        var pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(position.x, position.y, position.z);
        level.addFreshEntity(pig);
        return pig;
    }

    private static void forLaneChunks(BlockPos start, Consumer<ChunkPos> visit) {
        for (int x = (start.getX() - LANE_MARGIN) >> 4; x <= (start.getX() + LANE_LENGTH) >> 4; x++) {
            for (int z = (start.getZ() - LANE_MARGIN) >> 4; z <= (start.getZ() + LANE_MARGIN) >> 4; z++) {
                visit.accept(new ChunkPos(x, z));
            }
        }
    }

    private static void layFloor(ServerLevel level, BlockPos start, Vec3 end) {
        if (end.x < start.getX()) throw new IllegalArgumentException("Test lane must face east");
        for (int x = start.getX(); x <= Math.ceil(end.x) + 3; x++) {
            level.setBlock(new BlockPos(x, start.getY() - 1, start.getZ()), Blocks.STONE.defaultBlockState(), 3);
        }
    }
}
