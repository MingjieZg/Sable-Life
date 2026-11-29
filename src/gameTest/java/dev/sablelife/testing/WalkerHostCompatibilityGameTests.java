package dev.sablelife.testing;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.combat.BodyCombat;
import dev.sablelife.compat.StructureRemovalApi;
import dev.sablelife.compat.letitwalk.WalkerLegDamage;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.LifeLifecycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@GameTestHolder("sablelife_walker_host_tests")
@PrefixGameTestTemplate(false)
public final class WalkerHostCompatibilityGameTests {
    private static final TicketType<UUID> FIXTURE_TICKET = TicketType.create("sablelife_walker_host_test", UUID::compareTo);

    @GameTest(template = "combat", batch = "walker_kinetic_compatibility", timeoutTicks = 160)
    public static void KineticWalkerRoutesAndCleansNativeLegs(GameTestHelper test) throws ReflectiveOperationException {
        verify(test, true);
    }

    @GameTest(template = "combat", batch = "walker_connector_compatibility", timeoutTicks = 160)
    public static void ConnectorWalkerRoutesAndCleansNativeLegs(GameTestHelper test) throws ReflectiveOperationException {
        verify(test, false);
    }

    private static void verify(GameTestHelper test, boolean kinetic) throws ReflectiveOperationException {
        var version = ModList.get().getModContainerById("let_it_walk")
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
        test.assertTrue(version.equals("1.0.0"), "This regression requires Let it Walk 1.0.0");
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(8, 52, 8));
        retainFixtureChunks(test, origin);
        var container = SubLevelContainer.getContainer(level);
        var existing = container.getAllSubLevels().stream().map(SubLevel::getUniqueId).collect(Collectors.toSet());
        var type = Class.forName(kinetic ? "dev.letitwalk.content.KineticWalkerCoreBlockEntity"
                : "dev.letitwalk.content.ConnectorBlockEntity");
        var anchor = placeDemo(level, origin, kinetic);
        test.assertTrue(type.isInstance(level.getBlockEntity(anchor)), "Native demo placed a different controller");
        Class.forName("dev.letitwalk.walker.WalkerAssembler").getMethod("assemble", ServerLevel.class, BlockPos.class)
                .invoke(null, level, anchor);
        test.runAfterDelay(12, () -> {
            var host = container.getAllSubLevels().stream().filter(body -> !existing.contains(body.getUniqueId()))
                    .flatMap(body -> WalkerLegDamageGameTests.blockEntities(body).stream())
                    .filter(type::isInstance).findFirst().orElseThrow();
            var hull = Sable.HELPER.getContaining(level, host.getBlockPos());
            var legs = new ArrayList<SubLevel>();
            ((BlockEntitySubLevelActor) host).sable$getLoadingDependencies().forEach(legs::add);
            var expectedIds = legs.stream().map(SubLevel::getUniqueId).collect(Collectors.toSet());
            test.assertTrue(legs.size() >= 2 && expectedIds.size() == legs.size() && !expectedIds.contains(hull.getUniqueId()),
                    "Demo did not build independent native leg plots");
            var heartPos = host.getBlockPos().above();
            test.assertTrue(level.getBlockState(heartPos).isAir() && Sable.HELPER.getContaining(level, heartPos) == hull,
                    "Demo has no free hull block for a Heart Core");
            level.setBlockAndUpdate(heartPos, SableLife.HEART.get().defaultBlockState());
            var heart = (HeartBlockEntity) level.getBlockEntity(heartPos);
            heart.configure(1000, 20);
            heart.tryActivate(TestActors.creative(level));
            test.assertTrue(heart.operational(), "Sable Life Heart Core did not activate");
            var independent = independentBody(level, origin.above(20).east(16));
            var firstLeg = (ServerSubLevel) legs.getFirst();
            var initialPositions = legs.stream().collect(Collectors.toMap(SubLevel::getUniqueId,
                    leg -> new Vector3d(leg.logicalPose().position())));
            SubLevelPhysicsSystem.get(level).getPipeline().addLinearAndAngularVelocity(firstLeg,
                    new Vector3d(1, 0, .5), new Vector3d(0, .3, 0));
            test.runAfterDelay(5, () -> {
                var moving = legs.stream().filter(leg -> leg.logicalPose().position()
                                .distanceSquared(initialPositions.get(leg.getUniqueId())) > .0001)
                        .findFirst().orElse(null);
                test.assertTrue(moving != null, "Native legs had not moved before testing damage");
                var targets = legs.stream().map(leg -> WalkerLegDamageGameTests.solidBlock(level, leg)).toList();
                var ownership = BodyOwnership.get(level);
                test.assertTrue(targets.stream().allMatch(pos -> ownership.owner(pos) == null
                                && WalkerLegDamage.owner(level, pos) == heart),
                        "One or more moving native leg plots failed to forward to the hull Heart Core");
                var shared = arrow(level, 7);
                impact(shared, WalkerLegDamageGameTests.solidBlock(level, moving));
                for (var target : targets) impact(shared, target);
                impact(shared, heartPos);
                test.assertTrue(heart.health().current() == 993, "One projectile did not damage the Walker exactly once");

                var id = heart.creatureId();
                impact(arrow(level, 2000), heartPos);
                var job = pendingDeath(level, id);
                test.assertTrue(heart.health().state() == HeartState.DYING && job != null,
                        "Hull impact did not schedule normal death cleanup");
                var recorded = job.getList("WalkerAttachments", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                        .map(row -> row.getUUID("Body")).collect(Collectors.toSet());
                test.assertTrue(recorded.equals(expectedIds), "Death job did not record exactly all native leg plots");
                test.succeedWhen(() -> {
                    test.assertTrue(host.isRemoved() && heart.isRemoved() && container.getSubLevel(hull.getUniqueId()) == null
                                    && pendingDeath(level, id) == null && !ownership.hasOwned(id) && legs.stream().allMatch(leg -> StructureRemovalApi.permanentlyRemoved(
                                            container, leg.getUniqueId(), leg.getPlot().getCenterBlock())),
                            "Defeat left a hull, pending cleanup, or leg plot");
                    test.assertTrue(container.getSubLevel(independent.getUniqueId()) == independent,
                            "Death cleanup removed an unrelated Sable plot");
                });
            });
        });
    }

    private static BlockPos placeDemo(ServerLevel level, BlockPos origin, boolean kinetic) throws ReflectiveOperationException {
        if (kinetic) {
            var type = Class.forName("dev.letitwalk.demo.DemoWalkers$Type");
            return (BlockPos) Class.forName("dev.letitwalk.demo.DemoWalkers")
                    .getMethod("place", ServerLevel.class, BlockPos.class, Direction.class, type, int.class)
                    .invoke(null, level, origin, Direction.NORTH, type.getField("BUILT_SPIDER").get(null), origin.getY());
        }
        var type = Class.forName("dev.letitwalk.demo.StandaloneWalkers$Core");
        return (BlockPos) Class.forName("dev.letitwalk.demo.StandaloneWalkers")
                .getMethod("placeSpider", ServerLevel.class, BlockPos.class, Direction.class, boolean.class, boolean.class, type)
                .invoke(null, level, origin, Direction.NORTH, false, true, type.getField("CONNECTOR").get(null));
    }

    private static ServerSubLevel independentBody(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        return SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()));
    }

    private static Arrow arrow(ServerLevel level, float damage) {
        var arrow = new Arrow(level, 0, 0, 0, new ItemStack(Items.ARROW), null);
        arrow.setBaseDamage(damage / 2);
        arrow.setDeltaMovement(2, 0, 0);
        return arrow;
    }

    private static void impact(Arrow arrow, BlockPos pos) {
        BodyCombat.onProjectileImpact(new ProjectileImpactEvent(arrow, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false)));
    }

    private static CompoundTag pendingDeath(ServerLevel level, UUID id) {
        var lifecycle = LifeLifecycle.get(level.getServer()).save(new CompoundTag(), level.registryAccess());
        return lifecycle.getList("Deaths", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(row -> row.hasUUID("Id") && id.equals(row.getUUID("Id"))).findFirst().orElse(null);
    }

    private static void retainFixtureChunks(GameTestHelper test, BlockPos origin) {
        var level = test.getLevel();
        var chunkSource = level.getChunkSource();
        var fixture = UUID.randomUUID();
        var forced = new ArrayList<ChunkPos>();
        test.testInfo.addListener(new GameTestListener() {
            private void close() {
                for (var chunk : forced) chunkSource.removeRegionTicket(FIXTURE_TICKET, chunk, 2, fixture, true);
                forced.clear();
            }

            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testAddedForRerun(GameTestInfo original, GameTestInfo retry, GameTestRunner runner) { close(); }
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        });
        for (int x = (origin.getX() >> 4) - 2; x <= (origin.getX() >> 4) + 2; x++) {
            for (int z = (origin.getZ() >> 4) - 2; z <= (origin.getZ() >> 4) + 2; z++) {
                var chunk = new ChunkPos(x, z);
                chunkSource.addRegionTicket(FIXTURE_TICKET, chunk, 2, fixture, true);
                forced.add(chunk);
                level.getChunk(x, z);
            }
        }
    }
}
