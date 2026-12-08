package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.SurvivalTokens;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@GameTestHolder("sablelife_surface_tests")
@PrefixGameTestTemplate(false)
public final class SensorMineGameTests {
    @GameTest(template = "combat", batch = "sensor_mine_point_native", timeoutTicks = 100)
    public static void PointDeploymentArmsFiltersHitsOnceAndPulses(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineArmDelay", 12, "mineDetectRadius", 1, "mineLifetime", 80,
                    "target", 1, "blastRadius", 2, "blastDamage", 4, "minePulse", 8, "sensorPower", 7));
            h.assertTrue(f.core().relations().excludeMob("minecraft:pig"), "Could not set fixture's real mob whitelist");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var point = positions(f, mine).getFirst();
                var protectedMob = mob(h, EntityType.PIG, point);
                var target = mob(h, EntityType.COW, point);
                float targetStart = target.getHealth();
                float protectedStart = protectedMob.getHealth();
                h.runAfterDelay(5, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(target.getHealth() == targetStart && f.pulse() == 0,
                            "The sensor fired before arming or on the deployment pulse");
                    target.setPos(point.add(0, 0, 8));
                });
                h.runAfterDelay(16, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(protectedMob.getHealth() == protectedStart && f.pulse() == 0,
                            "An excluded mob triggered the armed mine or received damage");
                    target.setPos(point);
                    h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                        h.assertTrue(target.getHealth() == targetStart - 4 && protectedMob.getHealth() == protectedStart,
                                "Real trigger did not affect the eligible mob exactly once while preserving the whitelist");
                        h.assertTrue(f.pulse() == 7, "Detonation did not publish the configured pulse strength");
                        h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(point.add(0, -.2, 0))).is(Blocks.STONE),
                                "Default deployment damaged the supporting terrain");
                    }).thenIdle(10).thenExecute(() -> {
                        expectCount(h, f, 0);
                        h.assertTrue(target.getHealth() == targetStart - 4 && f.pulse() == 0,
                                "The spent mine damaged again or left its output latched");
                        target.discard();
                        protectedMob.discard();
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_rectangle_native", timeoutTicks = 80)
    public static void SixByFourGridPlacesSixStableWorldPoints(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 2, "mineLength", 6, "mineWidth", 4,
                    "mineSpacing", 2, "mineArmDelay", 80, "mineLifetime", 100));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 6)).thenExecute(() -> {
                f.power(false);
                var cast = positions(f, mine);
                h.assertTrue(cast.stream().distinct().count() == 6, "Grid generated duplicate positions");
                for (var p : cast) {
                    var nearest = cast.stream().filter(other -> !other.equals(p)).mapToDouble(p::distanceTo).min().orElseThrow();
                    h.assertTrue(Math.abs(nearest - 2) < .06 && Math.abs(p.y - f.floorHeight()) < .2,
                            "Spacing or world terrain projection changed at " + p + ": nearest=" + nearest);
                    var visuals = visuals(h.getLevel(), p);
                    h.assertTrue(visuals.size() == 1 && !visuals.getFirst().shouldBeSaved()
                                    && visuals.getFirst().getSlot(0).get().is(Items.HEAVY_WEIGHTED_PRESSURE_PLATE),
                            "One unsaved native pressure-plate visual did not accompany each deployed mine");
                }
                var pose = f.body().logicalPose();
                RigidBodyHandle.of(f.body()).teleport(new Vector3d(pose.position()).add(0, 4, 0), new Quaterniond().rotationY(.8));
                h.runAfterDelay(6, () -> {
                    h.assertTrue(positions(f, mine).equals(cast), "An already-deployed grid followed the rotated core or vanished on signal loss");
                    var world = f.core().saveWithoutMetadata(h.getLevel().registryAccess());
                    var copiedCore = new HeartBlockEntity(f.core().getBlockPos(), f.core().getBlockState());
                    copiedCore.loadWithComponents(world, h.getLevel().registryAccess());
                    var storedMine = copiedCore.modules().find(mine.id());
                    h.assertTrue(storedMine != null && storedMine.value("mineSpread") == 2 && storedMine.value("mineSpacing") == 2
                                    && storedMine.anchors().equals(mine.anchors()) && copiedCore.modules().sensorMine().count() == 0,
                            "World saved live mines or lost the selected spread and honest mark");
                    f.core().wireless().master(false);
                    h.runAfterDelay(3, () -> {
                        expectCount(h, f, 0);
                        h.assertTrue(f.pulse() == 0 && cast.stream().allMatch(point -> visuals(h.getLevel(), point).isEmpty()),
                                "Core master stop retained a detonation pulse or native visual entity");
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_expiry_cleanup", timeoutTicks = 100)
    public static void ExpiryDoesNotDetonateOrRecirculateHeldTrigger(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineArmDelay", 35, "mineLifetime", 20, "blastDamage", 5));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                var target = mob(h, EntityType.COW, positions(f, mine).getFirst());
                float health = target.getHealth();
                h.runAfterDelay(27, () -> {
                    expectCount(h, f, 0);
                    h.assertTrue(target.getHealth() == health && f.pulse() == 0,
                            "An unarmed expired mine detonated or repeated with the original held signal");
                    target.discard();
                    f.power(false);
                    h.runAfterDelay(3, () -> {
                        f.power(true);
                        h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                            h.assertTrue(f.core().resetForCreative(f.author()), "Could not manually release the real core");
                            expectCount(h, f, 0);
                            h.assertTrue(f.pulse() == 0, "Releasing life retained the pulse");
                            h.succeed();
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_move_set", timeoutTicks = 70)
    public static void OverlappingScriptActionsDeployOnceEach(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineArmDelay", 80, "mineLifetime", 100));
            var table = f.core().modules().add("move_set");
            configure(h, table, Map.of("ignoreConditions", 1));
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            move(h, f, menu, table, "add", 0, "");
            move(h, f, menu, table, "action_add", 0, "0|" + mine.id());
            move(h, f, menu, table, "action_start", .2, "0|0");
            move(h, f, menu, table, "action_duration", .4, "0|0");
            move(h, f, menu, table, "action_add", 0, "0|" + mine.id());
            move(h, f, menu, table, "action_start", .4, "0|1");
            move(h, f, menu, table, "action_duration", .4, "0|1");
            move(h, f, menu, table, "dispatchCooldown", 1000, "0");
            h.assertTrue(mine.value("trigger") == 4, "Move Set did not take control of the author-selected Sensor Mine");
            activate(h, f);
            h.runAfterDelay(2, () -> expectCount(h, f, 0));
            h.runAfterDelay(6, () -> expectCount(h, f, 1));
            h.runAfterDelay(11, () -> expectCount(h, f, 2));
            h.runAfterDelay(20, () -> {
                expectCount(h, f, 2);
                h.assertTrue(f.pulse() == 0, "Arming the script announced a detonation before any target");
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_surface_overlap", timeoutTicks = 100)
    public static void LinkedSurfaceImpactSharesDamageClockAcrossSimultaneousMines(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 1, "mineLength", 4, "mineSpacing", 2,
                    "mineArmDelay", 0, "mineDetectRadius", .35, "blastDamage", 0, "mineLifetime", 80));
            var field = f.core().modules().add("surface_field");
            configure(h, field, Map.of("fieldRadius", 3, "damage", 1, "hitInterval", 5,
                    "fieldDuration", 40, "density", 0));
            var link = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", "impactArea", 2, "");
            h.assertTrue(action(new HeartDashboardMenu(1, f.author().getInventory(), f.core()), f.author(), link)
                            && field.id().equals(VirtualModule.load(mine.save()).impactFieldId())
                            && ModulePreset.create(mine.save()).impactFieldId() == null,
                    "Sensor Mine's Surface Field reference could not be selected, saved or safely removed from a preset");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 2)).thenExecute(() -> {
                f.power(false);
                var points = positions(f, mine);
                var first = mob(h, EntityType.COW, points.getFirst());
                var second = mob(h, EntityType.COW, points.getLast());
                var shared = mob(h, EntityType.COW, points.getFirst().lerp(points.getLast(), .5));
                float health = shared.getHealth();
                h.startSequence().thenWaitUntil(() -> {
                    expectCount(h, f, 0);
                    h.assertTrue(f.core().modules().surfaceFields.count() == 2 && shared.getHealth() < health,
                            "Both real mine impacts did not leave two overlapping fields on the ground");
                }).thenExecute(() -> h.assertTrue(shared.getHealth() == health - 1,
                        "Overlapping fields damaged the same target twice in one shared hit interval"))
                        .thenWaitUntil(() -> h.assertTrue(shared.getHealth() < health - 1, "Periodic field damage did not resume"))
                        .thenExecute(() -> {
                            h.assertTrue(shared.getHealth() == health - 2, "Overlapping fields did not reuse the same clock on the next hit");
                            first.discard();
                            second.discard();
                            shared.discard();
                            h.succeed();
                        });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_survival_budget", timeoutTicks = 90)
    public static void SurvivalChargesAcceptedBatchOnceAndUnaffordableEdgeCreatesNothing(GameTestHelper h) {
        var f = fixture(h, true);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 2, "mineLength", 6, "mineWidth", 4, "mineSpacing", 2,
                    "mineLifetime", 200, "mineArmDelay", 20, "mineDetectRadius", 1, "blastRadius", 2, "blastDamage", 3));
            h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND, 2)),
                    "Survival fixture could not deposit actual Energy fuel");
            activate(h, f);
            var estimate = new CompoundTag();
            SurvivalTokens.writeEstimate(f.core(), mine, estimate);
            long cost = estimate.getLong("TokenEstimate") * 6;
            h.assertTrue(cost > 0 && f.core().survivalTokenBalance() > cost
                            && f.core().spendAttackTokens(f.core().survivalTokenBalance() - (cost - 1)),
                    "Fixture could not establish a balance one Energy short of the whole batch");
            f.power(true);
            h.runAfterDelay(4, () -> {
                expectCount(h, f, 0);
                h.assertTrue(f.core().survivalTokenBalance() == cost - 1, "An unaffordable deployment charged a partial batch");
                f.power(false);
                h.runAfterDelay(3, () -> {
                    h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND)), "Refuel of active Survival core failed");
                    long balance = f.core().survivalTokenBalance();
                    f.power(true);
                    h.startSequence().thenWaitUntil(() -> expectCount(h, f, 6)).thenExecute(() -> {
                        h.assertTrue(f.core().survivalTokenBalance() == balance - cost,
                                "Successful six-point deployment did not charge exactly the accepted batch");
                        h.runAfterDelay(6, () -> {
                            expectCount(h, f, 6);
                            h.assertTrue(f.core().survivalTokenBalance() == balance - cost,
                                    "Steady trigger charged or deployed the same Survival batch again");
                            assertPaidMineSnapshot(h, f, mine);
                        });
                    });
                });
            });
        });
    }

    private static void assertPaidMineSnapshot(GameTestHelper h, Fixture f, VirtualModule mine) {
        var exposed = positions(f, mine).stream().max(Comparator.comparingDouble(point -> point.x)).orElseThrow();
        var probe = mob(h, EntityType.COW, exposed.add(3, 0, 0));
        float health = probe.getHealth();
        // Emulate an authoritative config change while the already-paid batch remains active.
        configure(h, mine, Map.of("mineDetectRadius", 4, "blastDamage", 9));
        h.runAfterDelay(20, () -> {
            expectCount(h, f, 6);
            h.assertTrue(probe.getHealth() == health && f.pulse() == 0, "Live settings enlarged the paid batch's detection range");
            probe.setPos(exposed);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 5)).thenExecute(() -> {
                h.assertTrue(probe.getHealth() == health - 3, "Live settings increased an already-paid mine's damage");
                probe.discard();
                h.succeed();
            });
        });
    }

    private static Fixture fixture(GameTestHelper h) {
        return fixture(h, false);
    }

    private static Fixture fixture(GameTestHelper h, boolean survival) {
        var level = h.getLevel();
        var root = h.absolutePos(new BlockPos(4, 16, 5));
        var mount = root.east();
        int floorY = root.getY() - 2;
        for (int x = -3; x <= 14; x++)
            for (int z = -7; z <= 7; z++) level.setBlockAndUpdate(new BlockPos(root.getX() + x, floorY, root.getZ() + z), Blocks.STONE.defaultBlockState());
        var block = survival ? SableLife.SURVIVAL_LIFE_CORE.get() : SableLife.HEART.get();
        level.setBlockAndUpdate(root, block.defaultBlockState());
        level.setBlockAndUpdate(mount, Blocks.IRON_BLOCK.defaultBlockState());
        var body = (ServerSubLevel) SubLevelAssemblyHelper.assembleBlocks(level, root, List.of(root, mount),
                new BoundingBox3i(root.getX(), root.getY(), root.getZ(), mount.getX(), mount.getY(), mount.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        core.configure(survival ? 100 : 1000, 60);
        for (int i = 0; i < 2; i++) {
            var channel = core.wireless().channel(core.wireless().add());
            channel.set(0, 1);
            channel.set(6, 3);
        }
        return new Fixture(core, body, TestActors.creative(level), floorY + 1);
    }

    private static VirtualModule authorMine(GameTestHelper h, Fixture f) {
        var block = f.core().getBlockPos().east();
        var face = Direction.EAST;
        var localPoint = block.getCenter().add(.5, 0, 0);
        var aim = f.body().logicalPose().transformPosition(localPoint);
        var eye = aim.add(f.body().logicalPose().transformNormal(new Vec3(1, 0, 0)).scale(2));
        var look = aim.subtract(eye);
        var player = f.author();
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        player.setXRot((float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
        var menu = new HeartDashboardMenu(1, player.getInventory(), f.core());
        var add = new ModuleNetworking.Action(1, f.core().modules().revision(), new UUID(0, 0), "add", VirtualModule.SENSOR_MINE, 0, "");
        h.assertTrue(action(menu, player, add), "Sensor Mine could not be added through the world dashboard");
        var mine = f.core().modules().all().getLast();
        h.assertTrue(mine.value("mineSpread") == 0, "A new Sensor Mine must start with a single point");
        h.assertTrue(mine.edit("trigger", 2, "") && mine.edit("channel", 1, ""), "Could not connect the trigger to wireless output");
        configure(h, mine, Map.of("sensorChannel", 2, "startDistance", 5));
        var mark = ModuleNetworking.Action.mark(1, f.core().modules().revision(), mine.id(), false);
        h.assertTrue(action(menu, player, mark) && MarkingSessions.isMarking(player), "Dashboard could not start Sensor Mine marking");
        try {
            ServerLevel level = h.getLevel();
            var ray = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(player.blockInteractionRange() + 1)),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            h.assertTrue(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(block) && ray.getDirection() == face,
                    "Server marking fixture did not actually reach its east emitter face");
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(localPoint, face, block, false));
            h.assertTrue(!MarkingSessions.isMarking(player) && mine.anchors().equals(List.of(ModuleAnchor.create(f.core(), block, face))),
                    "Real Sensor Mine marking did not preserve the selected launch point");
        } finally {
            MarkingSessions.cancel(player);
        }
        return mine;
    }

    private static boolean action(HeartDashboardMenu menu, ServerPlayer player, ModuleNetworking.Action action) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            return menu.action(player, decoded.revision(), decoded.module(), decoded.operation(), decoded.key(), decoded.value(), decoded.text());
        } finally {
            buffer.release();
        }
    }

    private static void move(GameTestHelper h, Fixture f, HeartDashboardMenu menu, VirtualModule table,
                             String key, double value, String text) {
        var request = new ModuleNetworking.Action(1, f.core().modules().revision(), table.id(), "move_set", key, value, text);
        h.assertTrue(action(menu, f.author(), request), "Could not configure real Move Set action " + key);
    }

    private static void configure(GameTestHelper h, VirtualModule module, Map<String, ? extends Number> settings) {
        settings.forEach((field, value) -> h.assertTrue(module.edit(field, value.doubleValue(), ""),
                "Could not configure " + module.type() + " property " + field));
    }

    private static void activate(GameTestHelper h, Fixture f) {
        f.core().tryActivate(f.author());
        h.assertTrue(f.core().operational(), "Native assembled Sensor Mine core could not activate");
    }

    private static void expectCount(GameTestHelper h, Fixture f, int expected) {
        int count = f.core().modules().sensorMine().count();
        h.assertTrue(count == expected, "Expected " + expected + " live mines, found " + count);
    }

    private static List<Vec3> positions(Fixture f, VirtualModule mine) {
        return f.core().modules().sensorMine().positions(mine.id());
    }

    private static <T extends Mob> T mob(GameTestHelper h, EntityType<T> type, Vec3 position) {
        var mob = type.create(h.getLevel());
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.noPhysics = true;
        mob.setPos(position);
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static List<Display.ItemDisplay> visuals(ServerLevel level, Vec3 point) {
        return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(point, point).inflate(.45), entity -> !entity.isRemoved());
    }

    private record Fixture(HeartBlockEntity core, ServerSubLevel body, ServerPlayer author, int floorHeight) {
        void power(boolean on) {
            core.wireless().programOutputs("sensor_mine_fixture", on ? Map.of(0, 15) : Map.of());
        }

        int pulse() {
            return core.wireless().output(1);
        }
    }
}
