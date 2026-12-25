package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.compat.StructureRemovalApi;
import dev.sablelife.compat.letitwalk.WalkerLegDamage;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.ownership.ArenaRespawns;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@GameTestHolder("sablelife_walker_arena_tests")
@PrefixGameTestTemplate(false)
public final class ArenaWalkerRespawnGameTests {
    @GameTest(template = "combat", timeoutTicks = 340)
    public static void RecordedWalkerRespawnsWithNativeLegs(GameTestHelper test) throws ReflectiveOperationException {
        var version = ModList.get().getModContainerById("let_it_walk")
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
        boolean originalHost = version.equals("0.1.5");
        boolean kinetic = Boolean.getBoolean("sablelife.walkerArenaKinetic");
        boolean dormantRecord = Boolean.getBoolean("sablelife.walkerArenaDormant");
        test.assertTrue((originalHost || version.equals("1.0.0")) && ArenaRespawns.available(),
                "Load a supported Let it Walk version and Photomancy before running the Walker Arena suite");

        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(8, originalHost ? 100 : 68, 8));
        var container = SubLevelContainer.getContainer(level);
        var sentinelPosition = origin.offset(12, 0, 2);
        level.setBlockAndUpdate(sentinelPosition, Blocks.GOLD_BLOCK.defaultBlockState());
        var sentinel = SubLevelAssemblyHelper.assembleBlocks(level, sentinelPosition, List.of(sentinelPosition),
                new BoundingBox3i(sentinelPosition.getX(), sentinelPosition.getY(), sentinelPosition.getZ(),
                        sentinelPosition.getX(), sentinelPosition.getY(), sentinelPosition.getZ()));
        var existing = container.getAllSubLevels().stream().map(SubLevel::getUniqueId).collect(Collectors.toSet());
        Class<?> hostClass;
        if (originalHost) {
            WalkerLegDamageGameTests.buildWalker(level, origin);
            hostClass = Class.forName("dev.letitwalk.content.WalkerCoreBlockEntity");
        } else {
            var anchor = WalkerHostCompatibilityGameTests.placeDemo(level, origin, kinetic);
            hostClass = Class.forName(kinetic ? "dev.letitwalk.content.KineticWalkerCoreBlockEntity"
                    : "dev.letitwalk.content.ConnectorBlockEntity");
            test.assertTrue(hostClass.isInstance(level.getBlockEntity(anchor)), "Demo placed the wrong native controller");
            Class.forName("dev.letitwalk.walker.WalkerAssembler").getMethod("assemble", ServerLevel.class, BlockPos.class)
                    .invoke(null, level, anchor);
        }
        System.out.println("ARENA_WALKER_HOST " + version + " " + hostClass.getSimpleName());

        var monitor = new Runnable[1];
        test.onEachTick(() -> {
            if (monitor[0] != null) monitor[0].run();
        });
        test.runAfterDelay(12, () -> {
            var host = container.getAllSubLevels().stream().filter(body -> !existing.contains(body.getUniqueId()))
                    .flatMap(body -> WalkerLegDamageGameTests.blockEntities(body).stream()).filter(hostClass::isInstance)
                    .findFirst().orElseThrow();
            var hull = Sable.HELPER.getContaining(level, host.getBlockPos());
            var heartPos = host.getBlockPos().above();
            test.assertTrue(level.getBlockState(heartPos).isAir() && Sable.HELPER.getContaining(level, heartPos) == hull,
                    "The native hull has no space for its Life Core");
            level.setBlockAndUpdate(heartPos, SableLife.HEART.get().defaultBlockState());
            var core = (HeartBlockEntity) level.getBlockEntity(heartPos);
            var originalId = core.creatureId();
            var oldLegs = dependencies((BlockEntitySubLevelActor) host);
            test.assertTrue(oldLegs.size() >= 2 && !oldLegs.contains(hull), "Native fixture did not assemble separate legs");
            var oldParts = new ArrayList<>(oldLegs);
            oldParts.add(hull);
            var expected = oldParts.stream().map(SubLevel::getUniqueId).collect(Collectors.toSet());
            var centers = oldParts.stream().collect(Collectors.toMap(SubLevel::getUniqueId,
                    part -> part.getPlot().getCenterBlock().immutable()));

            var arena = core.modules().add("arena");
            var label = "W" + originalId;
            arena.edit("name", 0, label);
            arena.edit("arenaRespawnEnabled", 1, "");
            arena.edit("arenaRespawnDelay", 100, "");
            var center = ModuleArena.corePosition(core);
            arena.arenaCenter(center, level.dimension().location().toString());

            var operator = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ArenaWalkerOperator")) {
                @Override public boolean canUseGameMasterBlocks() { return isCreative(); }
            };
            operator.setGameMode(GameType.CREATIVE);
            operator.setPos(center.add(0, -operator.getEyeHeight(), 2));
            core.configure(1000, 0);
            if (!dormantRecord) core.tryActivate(operator);
            test.assertTrue(core.health().state() == (dormantRecord ? HeartState.DORMANT : HeartState.ALIVE)
                            && ArenaRespawns.record(operator, core, arena),
                    "Arena could not record the native Walker in the requested life state");
            var row = ArenaRespawns.get(level.getServer()).save(new CompoundTag(), level.registryAccess())
                    .getList("Entries", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                    .filter(entry -> originalId.equals(entry.getUUID("Creature"))).findFirst().orElseThrow();
            var recorded = new java.util.HashSet<java.util.UUID>();
            for (var part : SableBlueprint.load(row.getCompound("Template")).subLevels()) recorded.add(part.sourceUuid());
            System.out.println("ARENA_WALKER_CAPTURE state=" + core.health().state()
                    + " expected=" + expected.size() + " recorded=" + recorded.size());
            if (dormantRecord) core.tryActivate(operator);
            test.assertTrue(core.operational(), "The Walker did not activate before defeat");
            core.forceDeath();

            monitor[0] = () -> {
                var alive = LoadedCoreIndex.all(level).stream().filter(candidate ->
                        !originalId.equals(candidate.creatureId()) && candidate.health().state() == HeartState.ALIVE
                        && candidate.modules().all().stream().anyMatch(module -> module.name().equals(label))).toList();
                if (alive.isEmpty()) return;
                monitor[0] = null;
                test.assertTrue(alive.size() == 1, "Arena produced duplicate live Walkers");
                var restored = alive.getFirst();
                var restoredHull = Sable.HELPER.getContaining(level, restored.getBlockPos());
                var nativeHost = WalkerLegDamageGameTests.blockEntities(restoredHull).stream()
                        .filter(hostClass::isInstance)
                        .map(BlockEntitySubLevelActor.class::cast).findFirst().orElseThrow();
                var newLegs = dependencies(nativeHost);
                System.out.println("ARENA_WALKER_RESPAWN expectedLegs=" + oldLegs.size() + " restoredLegs=" + newLegs.size());
                test.assertTrue(recorded.equals(expected), "Arena omitted or added blueprint parts: expected "
                        + expected + ", recorded " + recorded + ", restored legs " + newLegs.size());
                test.assertTrue(newLegs.size() == oldLegs.size()
                                && newLegs.stream().noneMatch(part -> expected.contains(part.getUniqueId())),
                        "Arena did not give the new Walker a fresh instance of every leg");
                test.assertTrue(restored.limbCleanup().enabled(), "Detached-limb cleanup was disabled in the fixture");
                test.runAfterDelay(75, () -> {
                    test.assertTrue(centers.entrySet().stream().allMatch(entry ->
                                    StructureRemovalApi.permanentlyRemoved(container, entry.getKey(), entry.getValue())),
                            "Original Walker left one or more unremoved parts");
                    test.assertTrue(container.getSubLevel(sentinel.getUniqueId()) == sentinel && !sentinel.isRemoved(),
                            "Arena touched the nearby unrelated body");
                    test.assertTrue(restored.operational() && dependencies(nativeHost).equals(newLegs)
                                    && restored.limbCleanup().save().getList("Pending", Tag.TAG_COMPOUND).isEmpty()
                                    && newLegs.stream().allMatch(leg -> container.getSubLevel(leg.getUniqueId()) == leg
                                            && WalkerLegDamage.owner(level, WalkerLegDamageGameTests.solidBlock(level, leg)) == restored),
                            "Still-connected Walker legs were lost or slated for cleanup after respawn");
                    var restoredParts = new ArrayList<>(newLegs);
                    restoredParts.add(restoredHull);
                    var hingeChildren = restoredParts.stream().flatMap(part -> WalkerLegDamageGameTests.blockEntities(part).stream())
                            .map(WalkerLegDamageGameTests::linkedChild).filter(java.util.Objects::nonNull)
                            .collect(Collectors.toSet());
                    test.assertTrue(hingeChildren.equals(newLegs.stream().map(SubLevel::getUniqueId).collect(Collectors.toSet())),
                            "Restored hinge block entities do not point to exactly the new legs");
                    var restoredArena = restored.modules().all().stream().filter(module ->
                            module.type().equals("arena") && module.name().equals(label)).findFirst().orElseThrow();
                    test.assertTrue(ArenaRespawns.clear(operator, restored, restoredArena), "Could not clear the test record");
                    test.succeed();
                });
            };
        });
    }

    private static Set<SubLevel> dependencies(BlockEntitySubLevelActor nativeHost) {
        var legs = new HashSet<SubLevel>();
        nativeHost.sable$getLoadingDependencies().forEach(legs::add);
        return legs;
    }
}
