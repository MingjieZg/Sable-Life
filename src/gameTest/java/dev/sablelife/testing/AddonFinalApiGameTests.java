package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.api.CoreOverrideApi;
import dev.sablelife.api.core.CoreActivatedEvent;
import dev.sablelife.api.core.CoreOverrideSucceededEvent;
import dev.sablelife.api.core.CoreReleasedEvent;
import dev.sablelife.api.core.CoreStatusApi;
import dev.sablelife.api.core.CoreTargetApi;
import dev.sablelife.api.core.CoreTargetApi.Query;
import dev.sablelife.api.core.CoreTargetApi.SearchResult;
import dev.sablelife.api.core.CoreTargetApi.Status;
import dev.sablelife.api.core.CoreTargetApi.TargetType;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.CoreRelease;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.module.ModuleTargets;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("sablelife_addon_final_api_tests")
@PrefixGameTestTemplate(false)
public final class AddonFinalApiGameTests {
    @GameTest(template = "combat", batch = "addon_target_search_filters")
    public static void searchUsesNativeCategoriesPriorityAndWorldRadius(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var source = assemble(test, SableLife.HEART.get(), 3);
        var allied = assemble(test, SableLife.HEART.get(), 7);
        var hostile = assemble(test, SableLife.HEART.get(), 11);
        var origin = worldPosition(source);
        var faction = FactionRegistry.get(level.getServer()).create(author, "Search " + source.creatureId().toString().substring(0, 8));
        test.assertTrue(faction != null, "Could not register the test faction");
        source.relations().faction(faction);
        allied.relations().faction(faction);
        source.relations().prioritizeMob("minecraft:pig");
        source.relations().excludeMob("minecraft:rabbit");
        var id = source.creatureId();
        var mobsQuery = new Query(9, TargetType.MOBS, 3, false);
        test.assertTrue(CoreTargetApi.search(level, id, mobsQuery).status() == Status.UNAVAILABLE
                        && CoreTargetApi.search(level, UUID.randomUUID(), mobsQuery).status() == Status.UNAVAILABLE,
                "Dormant or unknown core could search for targets");
        source.tryActivate(author);
        allied.tryActivate(author);
        hostile.tryActivate(author);

        var near = mob(level, EntityType.COW, origin.add(0, 0, 2));
        var tieA = mob(level, EntityType.COW, origin.add(0, 0, 3));
        var tieB = mob(level, EntityType.COW, origin.add(0, 0, -3));
        var priority = mob(level, EntityType.PIG, origin.add(0, 0, -7));
        var excludedMob = mob(level, EntityType.RABBIT, origin.add(0, 0, -1));
        var diagonal = mob(level, EntityType.COW, origin.add(7, 0, 7));
        var player = survival(level, "SearchPlayer");
        var excludedPlayer = survival(level, "SearchExcluded");
        var creative = TestActors.creative(level);
        source.relations().exclude(excludedPlayer.getScoreboardName());
        for (var candidate : List.of(player, excludedPlayer, creative)) {
            candidate.setNoGravity(true);
            candidate.setPos(origin.add(0, 0, 4));
            level.addNewPlayer(candidate);
        }
        try {
            var mobs = CoreTargetApi.search(level, id, mobsQuery);
            var firstTie = tieA.getUUID().compareTo(tieB.getUUID()) < 0 ? tieA : tieB;
            test.assertTrue(mobs.status() == Status.READY
                            && ids(mobs).equals(List.of(priority.getUUID(), near.getUUID(), firstTie.getUUID()))
                            && mobs.targets().getFirst().type() == TargetType.MOBS
                            && mobs.targets().getFirst().position().equals(priority.getBoundingBox().getCenter()),
                    "Mob search changed native priority, deterministic distance ordering, or world coordinates: " + mobs);
            var allMobs = CoreTargetApi.search(level, id, new Query(9, TargetType.MOBS, 32, false));
            test.assertTrue(allMobs.status() == Status.READY
                            && !ids(allMobs).contains(excludedMob.getUUID()) && !ids(allMobs).contains(diagonal.getUUID()),
                    "Search accepted a blacklisted mob or used cube bounds instead of the world-space radius");
            var players = CoreTargetApi.search(level, id, new Query(9, TargetType.PLAYERS, 32, false));
            test.assertTrue(players.status() == Status.READY && ids(players).equals(List.of(player.getUUID()))
                            && players.targets().getFirst().type() == TargetType.PLAYERS,
                    "Player search returned a creative or whitelisted player: " + players);
            var coreQuery = new Query(9, TargetType.LIFE_CORES, 32, false);
            var nested = new ArrayList<SearchResult>();
            boolean[] attempted = {false};
            Consumer<EntityEvent.EntityConstructing> duringTargetConstruction = event -> {
                if (!(event.getEntity() instanceof ModuleTargets.LifeTarget) || attempted[0]) return;
                attempted[0] = true;
                nested.add(CoreTargetApi.search(level, id, coreQuery));
                nested.add(CoreTargetApi.search(level, hostile.creatureId(), coreQuery));
            };
            SearchResult cores;
            NeoForge.EVENT_BUS.addListener(duringTargetConstruction);
            try {
                cores = CoreTargetApi.search(level, id, coreQuery);
            } finally {
                NeoForge.EVENT_BUS.unregister(duringTargetConstruction);
            }
            test.assertTrue(nested.size() == 2 && nested.stream()
                            .allMatch(result -> result.status() == Status.UNAVAILABLE && result.targets().isEmpty()),
                    "Target construction allowed a reentrant query on the same level: " + nested);
            test.assertTrue(cores.status() == Status.READY && ids(cores).equals(List.of(hostile.creatureId()))
                            && cores.targets().getFirst().type() == TargetType.LIFE_CORES
                            && cores.targets().getFirst().position().equals(LoadedCoreIndex.bounds(hostile).getCenter()),
                    "Core search included an ally or the source or lost the target's world coordinates: " + cores);
            test.assertTrue(CoreTargetApi.search(level, id, coreQuery).equals(cores)
                            && CoreTargetApi.search(level, hostile.creatureId(), coreQuery).status() == Status.READY,
                    "The completed search did not preserve its snapshot or clear the reentrancy guard");
            test.succeed();
        } finally {
            List.of(near, tieA, tieB, priority, excludedMob, diagonal).forEach(Mob::discard);
            List.of(player, excludedPlayer, creative).forEach(ServerPlayer::discard);
        }
    }

    @GameTest(template = "combat", batch = "addon_target_search_budget")
    public static void searchChecksSightCachesPerTickAndDoesNotLoadChunks(GameTestHelper test) {
        var level = test.getLevel();
        var source = assemble(test, SableLife.HEART.get(), 3);
        source.tryActivate(TestActors.creative(level));
        var id = source.creatureId();
        var origin = worldPosition(source);
        test.assertTrue(rejects(() -> new Query(0, TargetType.ALL, 1, false))
                        && rejects(() -> new Query(64.01, TargetType.ALL, 1, false))
                        && rejects(() -> new Query(Double.NaN, TargetType.ALL, 1, false))
                        && rejects(() -> new Query(1, TargetType.ALL, 0, false))
                        && rejects(() -> new Query(1, TargetType.ALL, 33, false)),
                "Invalid query parameters were accepted");
        var wall = BlockPos.containing(origin.add(0, 0, 4));
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var visible = mob(level, EntityType.COW, origin.add(0, 0, 2));
        var behind = mob(level, EntityType.COW, origin.add(0, 0, 6));
        var blind = new Query(7, TargetType.MOBS, 32, false);
        var sight = new Query(7, TargetType.MOBS, 32, true);
        var fifth = new Query(6, TargetType.ALL, 2, false);
        try {
            var before = CoreTargetApi.search(level, id, blind);
            var checked = CoreTargetApi.search(level, id, sight);
            test.assertTrue(before.status() == Status.READY
                            && ids(before).equals(List.of(visible.getUUID(), behind.getUUID()))
                            && checked.status() == Status.READY
                            && ids(checked).equals(List.of(visible.getUUID())),
                    "Sight filtering did not exclude the cow behind the wall: " + checked);
            visible.discard();
            test.assertTrue(CoreTargetApi.search(level, id, new Query(7, TargetType.MOBS, 32, false)).equals(before),
                    "Repeating the same query in a tick lost the cached snapshot");
            var loadedChunks = level.getChunkSource().getLoadedChunksCount();
            test.assertTrue(CoreTargetApi.search(level, id, new Query(64, TargetType.MOBS, 32, true)).status() == Status.READY
                            && CoreTargetApi.search(level, id, new Query(1, TargetType.ALL, 1, false)).status() == Status.READY
                            && level.getChunkSource().getLoadedChunksCount() == loadedChunks,
                    "Valid boundary queries were limited early or loaded world chunks");
            var limited = CoreTargetApi.search(level, id, fifth);
            test.assertTrue(limited.status() == Status.LIMIT_REACHED && limited.targets().isEmpty()
                            && CoreTargetApi.search(level, id, sight).equals(checked),
                    "Fifth distinct query was accepted or the limit blocked cached queries");
        } catch (RuntimeException | Error failure) {
            visible.discard();
            behind.discard();
            level.removeBlock(wall, false);
            throw failure;
        }
        test.runAfterDelay(3, () -> {
            try {
                var after = CoreTargetApi.search(level, id, blind);
                test.assertTrue(after.status() == Status.READY && ids(after).equals(List.of(behind.getUUID()))
                                && CoreTargetApi.search(level, id, fifth).status() == Status.READY,
                        "The next tick retained an old target or the previous tick's query budget: " + after);
                test.succeed();
            } finally {
                behind.discard();
                level.removeBlock(wall, false);
            }
        });
    }

    @GameTest(template = "combat", batch = "addon_core_lifecycle")
    public static void activationAndReleaseEventsFollowCommittedState(GameTestHelper test) {
        var level = test.getLevel();
        var core = assemble(test, SableLife.HEART.get(), 3);
        var originalId = core.creatureId();
        var author = TestActors.creative(level);
        var unauthorized = survival(level, "ReleaseDenied");
        var ownership = BodyOwnership.get(level);
        record Activation(CoreActivatedEvent event, boolean active, UUID owner, Vec3 point) {}
        record Release(CoreReleasedEvent event, boolean dormant, boolean priorOwned, boolean nextIndexed) {}
        var activations = new ArrayList<Activation>();
        var releases = new ArrayList<Release>();
        Consumer<CoreActivatedEvent> onActivation = event -> {
            if (event.level() == level && event.creatureId().equals(core.creatureId())) {
                activations.add(new Activation(event, core.operational(), ownership.owner(core.getBlockPos()), worldPosition(core)));
            }
        };
        Consumer<CoreReleasedEvent> onRelease = event -> {
            if (event.level() == level && event.newCreatureId().equals(core.creatureId())) {
                var status = CoreStatusApi.read(level, event.newCreatureId());
                releases.add(new Release(event, core.health().state() == HeartState.DORMANT,
                        ownership.hasOwned(event.creatureId()), status != null && status.state() == CoreStatusApi.State.DORMANT));
            }
        };
        NeoForge.EVENT_BUS.addListener(onActivation);
        NeoForge.EVENT_BUS.addListener(onRelease);
        try {
            core.tryActivate(author);
            core.tryActivate(author);
            test.assertTrue(activations.size() == 1, "Manual activation posted a duplicate event or no event");
            var activation = activations.getFirst();
            test.assertTrue(activation.active() && originalId.equals(activation.owner()),
                    "Activation event exposed uncommitted ownership: " + activation.owner());
            test.assertTrue(activation.event().coreType() == Core.HEART && author.getUUID().equals(activation.event().playerId()),
                    "Activation event reported the wrong core type or actor");
            test.assertTrue(activation.event().position().equals(activation.point()),
                    "Activation event used " + activation.event().position() + " instead of " + activation.point());

            test.assertTrue(!CoreRelease.release(core, unauthorized) && releases.isEmpty() && core.operational(),
                    "An ordinary player released a Heart Core or emitted a release event");
            var releaseOrigin = worldPosition(core);
            test.assertTrue(CoreRelease.release(core, author) && releases.size() == 1,
                    "Manual release did not post exactly one event");
            var release = releases.getFirst();
            test.assertTrue(release.dormant() && !release.priorOwned() && release.nextIndexed()
                            && author.getUUID().equals(release.event().playerId())
                            && originalId.equals(release.event().creatureId()) && !originalId.equals(core.creatureId()),
                    "Release listeners did not see dormant state, replacement identity, and relinquished ownership: " + release);
            test.assertTrue(release.event().coreType() == Core.HEART && release.event().position().equals(releaseOrigin),
                    "Release event reported the wrong core type or world point");
            CoreRelease.release(core, author);
            test.assertTrue(releases.size() == 1, "A dormant core reset posted a release event");
            test.assertTrue(core.activateForRespawn() && activations.size() == 2
                            && activations.getLast().event().playerId() == null && activations.getLast().active(),
                    "Automatic activation did not post a committed event with an absent player");
            test.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(onRelease);
            NeoForge.EVENT_BUS.unregister(onActivation);
        }
    }

    @GameTest(template = "combat", batch = "addon_survival_lifecycle")
    public static void survivalReleaseEventRequiresAnExplicitPermittedAction(GameTestHelper test) {
        var level = test.getLevel();
        var core = assemble(test, SableLife.SURVIVAL_LIFE_CORE.get(), 3);
        var author = survival(level, "SurvivalRelease");
        var spectator = survival(level, "ReleaseSpectate");
        spectator.setGameMode(GameType.SPECTATOR);
        test.assertTrue(core.depositSurvivalTokens(author, new ItemStack(Items.NETHERITE_INGOT, 3)),
                "Could not fund the Survival Heart Core");
        var releases = new ArrayList<CoreReleasedEvent>();
        Consumer<CoreReleasedEvent> onRelease = event -> {
            if (event.level() == level && event.newCreatureId().equals(core.creatureId())) releases.add(event);
        };
        NeoForge.EVENT_BUS.addListener(onRelease);
        try {
            core.tryActivate(author);
            test.assertTrue(core.operational() && !CoreRelease.releaseSurvival(core, spectator) && releases.isEmpty(),
                    "An unauthorized Survival release changed the core or emitted an event");
            test.assertTrue(CoreRelease.releaseSurvival(core, author) && releases.size() == 1
                            && releases.getFirst().coreType() == Core.SURVIVAL
                            && author.getUUID().equals(releases.getFirst().playerId()),
                    "A permitted Survival player release did not emit exactly one Survival release event");
            core.tryActivate(author);
            test.assertTrue(core.operational() && core.forceDeath() && core.health().state() == HeartState.DORMANT
                            && releases.size() == 1,
                    "A lethal Survival reset posted an explicit player release event");
            test.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(onRelease);
        }
    }

    @GameTest(template = "combat", batch = "addon_override_lifecycle", timeoutTicks = 40)
    public static void overrideSuccessEventObservesLeaseAndPulse(GameTestHelper test) {
        var level = test.getLevel();
        var core = assemble(test, SableLife.HEART.get(), 3);
        var author = TestActors.creative(level);
        var owner = survival(level, "OverrideAlly");
        var operator = survival(level, "OverrideCaptor");
        var point = worldPosition(core);
        for (var player : List.of(author, owner, operator)) player.setPos(point.add(0, 0, 1));
        var wireless = core.wireless();
        for (int i = 0; i < 2; i++) wireless.channel(wireless.add()).set(6, 3);
        test.assertTrue(core.editCore(author, CoreOverrideSettings.ENABLED, 1, "")
                        && core.editCore(author, CoreOverrideSettings.OUTPUT_CHANNEL, 1, ""),
                "Could not configure the Override fixture");
        core.relations().ownerName(owner.getScoreboardName());
        core.tryActivate(author);
        wireless.programOutputs("fixture", Map.of(0, 7, 1, 4));
        record Success(CoreOverrideSucceededEvent event, CoreOverride.Lease lease, int power, int otherPower, Vec3 point) {}
        var successes = new ArrayList<Success>();
        Consumer<CoreOverrideSucceededEvent> onSuccess = event -> {
            if (event.level() == level && event.creatureId().equals(core.creatureId())) {
                successes.add(new Success(event, CoreOverride.active(core), wireless.output(0), wireless.output(1), worldPosition(core)));
            }
        };
        NeoForge.EVENT_BUS.addListener(onSuccess);
        try {
            test.assertTrue(!CoreOverrideApi.tryActivate(core, owner) && successes.isEmpty() && wireless.output(0) == 7,
                    "A friendly Override attempt posted an event or pulsed the channel");
            test.assertTrue(CoreOverrideApi.tryActivate(core, operator) && successes.size() == 1
                            && !CoreOverrideApi.tryActivate(core, operator) && successes.size() == 1,
                    "A successful or repeated request emitted the wrong number of events");
            var success = successes.getFirst();
            test.assertTrue(success.lease() != null && success.event().expiresAt() == success.lease().expiresAt()
                            && success.event().expiresAt() > level.getServer().overworld().getGameTime(),
                    "Override success event was sent before the lease was committed: " + success.lease());
            test.assertTrue(success.power() == 15 && success.otherPower() == 4,
                    "Override success event was sent with incorrect wireless outputs: " + success.power() + " / " + success.otherPower());
            test.assertTrue(success.event().coreType() == Core.HEART && operator.getUUID().equals(success.event().playerId()),
                    "Override success event reported the wrong core type or actor");
            test.assertTrue(success.event().position().equals(success.point()),
                    "Override success event used " + success.event().position() + " instead of " + success.point());
        } finally {
            NeoForge.EVENT_BUS.unregister(onSuccess);
        }
        test.runAfterDelay(21, () -> {
            test.assertTrue(wireless.output(0) == 7 && wireless.output(1) == 4 && CoreOverride.active(core) != null,
                    "Override success pulse did not drain back to the prior output while the lease remained active");
            test.succeed();
        });
    }

    private static HeartBlockEntity assemble(GameTestHelper test, Block block, int x) {
        var level = test.getLevel();
        var position = test.absolutePos(new BlockPos(x, 40, 4));
        var neighbor = position.east();
        level.setBlockAndUpdate(position, block.defaultBlockState());
        level.setBlockAndUpdate(neighbor, Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(position.getX(), position.getY(), position.getZ(),
                neighbor.getX(), neighbor.getY(), neighbor.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, position, List.of(position, neighbor), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        LoadedCoreIndex.observe(core);
        return core;
    }

    private static Vec3 worldPosition(HeartBlockEntity core) {
        return SableBodyProbe.toWorld(core.getLevel(), core.getBlockPos().getCenter());
    }

    private static Mob mob(ServerLevel level, EntityType<? extends Mob> type, Vec3 center) {
        var mob = type.create(level);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPos(center.add(0, -mob.getBbHeight() / 2, 0));
        level.addFreshEntity(mob);
        return mob;
    }

    private static ServerPlayer survival(ServerLevel level, String name) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), name));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static List<UUID> ids(SearchResult results) {
        return results.targets().stream().map(CoreTargetApi.Target::id).toList();
    }

    private static boolean rejects(Runnable construction) {
        try {
            construction.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }
}
