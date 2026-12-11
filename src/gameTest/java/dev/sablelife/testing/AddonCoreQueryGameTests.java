package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.core.CoreStatusApi;
import dev.sablelife.api.core.CoreTargetApi;
import dev.sablelife.api.module.ModuleBehavior;
import dev.sablelife.api.module.ModuleContext;
import dev.sablelife.api.module.ModuleDefinition;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.api.module.ModuleRegistry;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("sablelife_core_settings_addon_tests")
@PrefixGameTestTemplate(false)
public final class AddonCoreQueryGameTests {
    private static final ResourceLocation PROBE_PAGE = ResourceLocation.fromNamespaceAndPath("addon_query_test", "probe");
    private static final ResourceLocation PROBE_MODULE = ResourceLocation.fromNamespaceAndPath("addon_query_test", "read");
    private static final Map<UUID, Probe> PROBES = new HashMap<>();

    private static final class Probe {
        final UUID sensorId;
        CoreStatusApi.Snapshot status;
        CoreTargetApi.SensorTarget target;
        String choice;

        Probe(UUID sensorId) { this.sensorId = sensorId; }
    }

    @GameTest(template = "combat", batch = "addon_core_query_state")
    public static void statusUsesTheLoadedCoreAndWorldPosition(GameTestHelper test) {
        var level = test.getLevel();
        var owner = TestActors.creative(level);
        var heart = assemble(test, SableLife.HEART.get(), 3);
        var control = assemble(test, SableLife.REDSTONE_CORE.get(), 9);
        var id = heart.creatureId();
        var before = CoreStatusApi.read(level, id);
        test.assertTrue(before != null && before.creatureId().equals(id)
                        && before.coreType() == Core.HEART && before.state() == CoreStatusApi.State.DORMANT
                        && !before.operational() && before.position().equals(worldPosition(heart))
                        && !before.position().equals(heart.getBlockPos().getCenter()),
                "Dormant snapshot lost the creature identity or returned the Sable storage position");
        var controlStatus = CoreStatusApi.read(level, control.creatureId());
        test.assertTrue(controlStatus != null && controlStatus.coreType() == Core.REDSTONE
                        && controlStatus.state() == CoreStatusApi.State.CONTROL
                        && controlStatus.health() == 0 && controlStatus.maxHealth() == 0,
                "Redstone Core snapshot exposed a living core's HP or state");

        var faction = FactionRegistry.get(level.getServer()).create(owner, "API " + UUID.randomUUID().toString().substring(0, 8));
        test.assertTrue(faction != null, "Could not create the test faction");
        heart.relations().faction(faction);
        heart.tryActivate(owner);
        test.assertTrue(heart.damage(5), "Could not damage the active test core");
        var active = CoreStatusApi.read(level, id);
        test.assertTrue(active != null && active.state() == CoreStatusApi.State.ALIVE && active.operational()
                        && active.health() == active.maxHealth() - 5 && faction.equals(active.factionId()),
                "Active snapshot did not reflect damage, operational state or faction");
        test.assertTrue(before.state() == CoreStatusApi.State.DORMANT && !before.operational(),
                "Reading current state mutated the previous immutable snapshot");
        test.assertTrue(CoreStatusApi.read(level, UUID.randomUUID()) == null,
                "Unknown creature ID returned a snapshot");
        test.assertTrue(heart.forceDeath(), "Could not start the test core's death");
        var dying = CoreStatusApi.read(level, id);
        test.assertTrue(dying != null && dying.state() == CoreStatusApi.State.DYING && dying.health() == 0,
                "Lethal damage was not represented in the immediate snapshot");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "addon_core_query_relation")
    public static void candidateQueriesRespectNativeFactionAndPlayerFilters(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var heart = assemble(test, SableLife.HEART.get(), 3);
        var other = assemble(test, SableLife.HEART.get(), 9);
        var id = heart.creatureId();
        var targetId = other.creatureId();
        var factions = FactionRegistry.get(level.getServer());
        var faction = factions.create(author, "API " + UUID.randomUUID().toString().substring(0, 8));
        test.assertTrue(faction != null, "Could not create the test faction");
        heart.relations().faction(faction);
        other.relations().faction(faction);
        heart.tryActivate(author);
        other.tryActivate(author);
        test.assertTrue(CoreTargetApi.alliedCores(level, id, targetId)
                        && !CoreTargetApi.canTargetCore(level, id, targetId)
                        && !CoreTargetApi.canTargetCore(level, id, id),
                "The query permitted self targeting or acquisition of an allied core");
        test.assertTrue(factions.toggle(author, faction) && !CoreTargetApi.canTargetCore(level, id, targetId),
                "Opt-in incidental friendly fire was treated as permission to acquire an ally");
        other.relations().faction(null);
        test.assertTrue(!CoreTargetApi.alliedCores(level, id, targetId)
                        && CoreTargetApi.canTargetCore(level, id, targetId),
                "Removing alliance left the active target core ineligible");

        var candidate = TestActors.creative(level);
        candidate.setGameMode(GameType.SURVIVAL);
        candidate.setNoGravity(true);
        candidate.setPos(worldPosition(heart).add(2, 0, 0));
        level.addNewPlayer(candidate);
        try {
            var playerId = candidate.getUUID();
            test.assertTrue(CoreTargetApi.canTargetEntity(level, id, playerId),
                    "An ordinary loaded Survival player was ineligible");
            heart.relations().exclude(candidate.getGameProfile().getName());
            test.assertTrue(!CoreTargetApi.canTargetEntity(level, id, playerId),
                    "The query considered an excluded player eligible");
            heart.relations().remove(candidate.getGameProfile().getName());
            candidate.setGameMode(GameType.CREATIVE);
            test.assertTrue(!CoreTargetApi.canTargetEntity(level, id, playerId)
                            && !CoreTargetApi.canTargetEntity(level, UUID.randomUUID(), playerId),
                    "The query accepted a creative player or unavailable source core");
        } finally {
            candidate.discard();
        }
        test.succeed();
    }

    @GameTest(template = "combat", batch = "addon_core_query_sensor", timeoutTicks = 40)
    public static void sensorTargetReadsTheNativeSampleWithoutAcquiringATarget(GameTestHelper test) {
        registerProbe();
        var level = test.getLevel();
        var heart = assemble(test, SableLife.HEART.get(), 4);
        var registries = level.registryAccess();
        var saved = heart.saveWithoutMetadata(registries);
        var pages = new CompoundTag();
        var options = new CompoundTag();
        options.putString("mode", "guard");
        pages.put(PROBE_PAGE.toString(), options);
        saved.put("AddonCoreSettings", pages);
        heart.loadWithComponents(saved, registries);
        var sensor = heart.modules().add("sensor");
        var anchor = ModuleAnchor.create(heart, heart.getBlockPos().east(), Direction.NORTH);
        sensor.anchors(List.of(anchor));
        sensor.edit("trigger", 0, "");
        sensor.edit("target", 1, "");
        sensor.edit("lineOfSight", 1, "");
        sensor.edit("radius", 12, "");
        sensor.edit(ModuleFields.SENSOR_OUTPUT_MODE, 1, "");
        sensor.edit(ModuleFields.SENSOR_DISTANCE_MIN, 2, "");
        sensor.edit(ModuleFields.SENSOR_DISTANCE_MAX, 10, "");
        heart.modules().add(PROBE_MODULE.toString()).edit("trigger", 0, "");
        var probe = new Probe(sensor.id());
        PROBES.put(heart.creatureId(), probe);
        heart.tryActivate(TestActors.creative(level));
        var cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        placeTarget(heart, anchor, cow);
        level.addFreshEntity(cow);
        try {
            var coreId = heart.creatureId();
            var sensorId = sensor.id();
            test.assertTrue(CoreTargetApi.sensorTarget(level, coreId, sensorId) == null,
                    "A read acquired a target before the sensor's first native sample");
            heart.modules().tick(heart);
            var sample = CoreTargetApi.sensorTarget(level, coreId, sensorId);
            test.assertTrue(sample != null && sample.id().equals(cow.getUUID()) && sample.visible()
                            && sample.point().equals(cow.getBoundingBox().getCenter()),
                    "The query did not return the sampled visible target and its world position");
            test.assertTrue(probe.status != null && probe.status.creatureId().equals(coreId)
                            && probe.status.state() == CoreStatusApi.State.ALIVE && sample.equals(probe.target)
                            && "guard".equals(probe.choice),
                    "A registered module could not read its core status, sampled target and persisted choice in onTick");
            test.assertTrue(CoreTargetApi.sensorTarget(level, coreId, UUID.randomUUID()) == null,
                    "Unknown sensor returned a target");
            sensor.edit("enabled", 0, "");
            heart.modules().tick(heart);
            test.assertTrue(CoreTargetApi.sensorTarget(level, coreId, sensorId) == null,
                    "A disabled sensor kept exposing its old sample after native processing");
        } finally {
            cow.discard();
            PROBES.remove(heart.creatureId());
        }
        test.succeed();
    }

    private static void registerProbe() {
        if (CoreSettingsRegistry.find(PROBE_PAGE) == null) {
            CoreSettingsRegistry.register(new CoreSettingsPage(PROBE_PAGE, "test.query.page", Set.of(Core.HEART),
                    List.of(CoreSetting.choice("mode", "test.query.mode", "monitor", List.of(
                            new CoreSetting.Choice("monitor", "test.query.monitor"),
                            new CoreSetting.Choice("guard", "test.query.guard"))))));
        }
        if (ModuleRegistry.find(PROBE_MODULE.toString()) == null) {
            ModuleRegistry.register(new ModuleDefinition(PROBE_MODULE, "test.query.module", "test.query.module.help",
                    ModuleDefinition.Category.FUNCTION, Set.of(Core.HEART), ModuleDefinition.MarkMode.NONE, List.of(),
                    () -> new ModuleBehavior() {
                        @Override public void onTick(ModuleContext context) {
                            var probe = PROBES.get(context.creatureId());
                            if (probe == null) return;
                            probe.status = context.coreStatus();
                            probe.target = context.sensorTarget(probe.sensorId);
                            probe.choice = context.coreChoice(PROBE_PAGE, "mode");
                        }
                    }));
        }
    }

    private static HeartBlockEntity assemble(GameTestHelper test, Block block, int x) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(x, 40, 4));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()), bounds);
        var heart = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        LoadedCoreIndex.observe(heart);
        return heart;
    }

    private static Vec3 worldPosition(HeartBlockEntity core) {
        return SableBodyProbe.toWorld(core.getLevel(), core.getBlockPos().getCenter());
    }

    private static void placeTarget(HeartBlockEntity core, ModuleAnchor anchor, LivingEntity target) {
        target.setPos(anchor.world(core, false).add(0, -target.getBbHeight() / 2, -6));
    }
}
