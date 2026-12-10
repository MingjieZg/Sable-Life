package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.api.core.CoreDeathEvent;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.core.CoreSignalApi;
import dev.sablelife.api.module.ModuleBehavior;
import dev.sablelife.api.module.ModuleContext;
import dev.sablelife.api.module.ModuleDefinition;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.api.module.ModuleRegistry;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.heart.HeartState;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("sablelife_addon_integration_tests")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = "sablelife_tests")
public final class AddonCoreIntegrationGameTests {
    private static final ResourceLocation PAGE = id("movement_recovery");
    private static final ResourceLocation MODULE = id("recovery_output");
    private static final ResourceLocation LEG_DEATH = id("leg_death");
    private static final ResourceLocation OTHER = id("another_source");
    private static final Map<UUID, Consumer<CoreDeathEvent>> DEATH_LISTENERS = new HashMap<>();
    private static final Map<UUID, ModuleProbe> MODULES = new HashMap<>();

    private static final class ModuleProbe {
        int starts;
        int stops;
        int input;
        double configuredStrength;
        boolean held;
    }

    @SubscribeEvent
    public static void onDeath(CoreDeathEvent event) {
        var listener = DEATH_LISTENERS.get(event.creatureId());
        if (listener != null) listener.accept(event);
    }

    @GameTest(template = "combat", batch = "addon_integration_move", timeoutTicks = 45)
    public static void LegDeathPulsesParentMoveSetAndReadsStoredCoreSetting(GameTestHelper test) {
        registerRecoveryModule();
        var level = test.getLevel();
        var parent = assembled(test, SableLife.HEART.get(), 3);
        var leg = assembled(test, SableLife.HEART.get(), 10);
        var author = TestActors.creative(level);
        author.setPos(worldPosition(parent));
        var settings = new HeartSettingsMenu(1, author.getInventory(), parent);
        test.assertTrue(settings.action(author, "addonPage", 0, PAGE.toString())
                        && settings.action(author, "addonSetting", 7, PAGE + "|recovery_strength"),
                "Could not store the parent's non-default recovery strength through Core Settings");
        int incoming = channel(parent, 3);
        int outgoing = channel(parent, 3);
        var recovery = parent.modules().add(MODULE.toString());
        var moveSet = parent.modules().add("move_set");
        test.assertTrue(moveSet.edit("trigger", 2, "") && moveSet.edit("channel", incoming, "")
                        && moveSet.edit("ignoreConditions", 1, "")
                        && moveSet.moveSet().edit("add", 0, "", parent.modules())
                        && moveSet.moveSet().edit("action_add", 0, "0|" + recovery.id(), parent.modules())
                        && moveSet.moveSet().edit("action_duration", .15, "0|0", parent.modules())
                        && moveSet.moveSet().get(0).config().edit("dispatchCooldown", 40, ""),
                "Could not configure the native Move Set");

        parent.tryActivate(author);
        leg.tryActivate(author);
        test.assertTrue(parent.operational() && leg.operational()
                        && !worldPosition(parent).equals(parent.getBlockPos().getCenter()),
                "The fixture requires two distinct operational Sable assemblies and real world-coordinate transforms");
        parent.wireless().programOutputs("fixture_builtin", Map.of(outgoing - 1, 4));
        var probe = new ModuleProbe();
        MODULES.put(parent.creatureId(), probe);
        var death = new CoreDeathEvent[1];
        var count = new int[1];
        var sent = new boolean[1];
        var legId = leg.creatureId();
        DEATH_LISTENERS.put(legId, event -> {
            if (++count[0] != 1) return;
            death[0] = event;
            sent[0] = CoreSignalApi.pulse(event.level(), parent.creatureId(), LEG_DEATH, incoming, 11, 8);
        });

        test.runAfterDelay(2, () -> {
            test.assertTrue(probe.starts == 0 && CoreSignalApi.read(level, parent.creatureId(), outgoing) == 4,
                    "The parent move started before the leg died or lost its original output");
            test.assertTrue(leg.damage(1) && count[0] == 0, "Nonlethal damage posted a core death");
            var deathPosition = worldPosition(leg);
            test.assertTrue(leg.forceDeath() && sent[0] && count[0] == 1 && !leg.operational() && parent.operational(),
                    "Leg death did not send exactly one pulse to the still-operational parent");
            test.assertTrue(death[0].creatureId().equals(legId) && death[0].coreType() == Core.HEART
                            && death[0].level() == level && death[0].position().distanceTo(deathPosition) < .01,
                    "Core death used the wrong identity, level, type or coordinate space");
            test.assertTrue(!leg.forceDeath(), "A core accepted a second lethal transition");
        });
        test.runAfterDelay(4, () -> {
            parent.wireless().tick(level);
            test.assertTrue(probe.starts == 1 && probe.input == 11 && probe.configuredStrength == 7 && probe.held
                            && CoreSignalApi.read(level, parent.creatureId(), outgoing) == 7,
                    "The real Move Set did not use the internal pulse and actual parent's stored setting");
        });
        test.runAfterDelay(7, () -> {
            test.assertTrue(probe.stops == 1 && CoreSignalApi.read(level, parent.creatureId(), outgoing) == 4,
                    "The move's expired addon hold did not leave the original channel contribution intact");
        });
        test.runAfterDelay(14, () -> {
            test.assertTrue(CoreSignalApi.read(level, parent.creatureId(), incoming) == 0
                            && CoreSignalApi.read(level, parent.creatureId(), outgoing) == 4
                            && count[0] == 1 && probe.starts == 1,
                    "Pulse expiry, independent output, or event/move deduplication failed");
            MODULES.remove(parent.creatureId());
            DEATH_LISTENERS.remove(legId);
            test.succeed();
        });
    }

    @GameTest(template = "combat", batch = "addon_integration_signal", timeoutTicks = 35)
    public static void PulsesRespectModesMergeSourcesAndExpire(GameTestHelper test) {
        var level = test.getLevel();
        var core = assembled(test, SableLife.REDSTONE_CORE.get(), 3);
        int internal = channel(core, 3);
        int external = channel(core, 4);
        core.wireless().channel(external - 1).frequency(false, new ItemStack(Items.REDSTONE));
        int secondInternal = channel(core, 3);
        var coreId = core.creatureId();
        LoadedCoreIndex.observe(core);
        test.assertTrue(core.operational(), "Redstone fixture is not operational");
        core.wireless().tick(level);
        core.wireless().programOutputs("fixture_builtin", Map.of(internal - 1, 4, external - 1, 8));
        test.assertTrue(CoreSignalApi.read(level, coreId, internal) == 4
                        && CoreSignalApi.read(level, coreId, external) == 0,
                "API read exposed a non-internal channel or ignored existing internal strength");
        test.assertTrue(!CoreSignalApi.pulse(level, coreId, LEG_DEATH, external, 15, 6)
                        && !CoreSignalApi.pulse(level, coreId, LEG_DEATH, 0, 15, 6)
                        && !CoreSignalApi.pulse(level, coreId, LEG_DEATH, internal, 0, 6)
                        && !CoreSignalApi.pulse(level, coreId, LEG_DEATH, internal, 16, 6)
                        && !CoreSignalApi.pulse(level, coreId, LEG_DEATH, internal, 15, 0)
                        && !CoreSignalApi.pulse(level, coreId, LEG_DEATH, internal, 15, CoreSignalApi.MAX_PULSE_TICKS + 1)
                        && !CoreSignalApi.pulse(level, UUID.randomUUID(), LEG_DEATH, internal, 15, 6),
                "Pulse accepted an external channel, invalid argument, or unknown loaded core");

        test.assertTrue(CoreSignalApi.pulse(level, coreId, LEG_DEATH, internal, 13, 1)
                        && CoreSignalApi.pulse(level, coreId, OTHER, internal, 6, 5)
                        && CoreSignalApi.pulse(level, coreId, OTHER, secondInternal, 12, 5),
                "Pulse rejected supported internal outputs");
        test.runAfterDelay(1, () -> {
            core.wireless().tick(level);
            test.assertTrue(CoreSignalApi.read(level, coreId, internal) == 13
                            && CoreSignalApi.read(level, coreId, secondInternal) == 12
                            && core.wireless().output(external - 1) == 8,
                    "A one-tick pulse was lost, failed max merge, or overwrote a different channel");
            core.wireless().channel(secondInternal - 1).set(6, 4);
            core.wireless().channel(secondInternal - 1).frequency(false, new ItemStack(Items.DIAMOND));
            test.assertTrue(core.wireless().output(secondInternal - 1) == 0,
                    "Changing the channel mode leaked a pending internal pulse to external TX");
        });
        test.runAfterDelay(2, () -> {
            core.wireless().tick(level);
            test.assertTrue(CoreSignalApi.read(level, coreId, internal) == 6
                            && core.wireless().output(external - 1) == 8
                            && core.wireless().output(secondInternal - 1) == 0,
                    "Expiring the stronger source or changing a different channel cleared valid contributors");
        });
        test.runAfterDelay(6, () -> {
            core.wireless().tick(level);
            test.assertTrue(CoreSignalApi.read(level, coreId, internal) == 4
                            && core.wireless().output(external - 1) == 8,
                    "Pulse expiry removed existing output or left stale addon power");
            test.assertTrue(CoreSignalApi.pulse(level, coreId, OTHER, internal, 15, 20), "Longer pulse was unexpectedly rejected");
            core.wireless().master(false);
            test.assertTrue(!CoreSignalApi.pulse(level, coreId, OTHER, internal, 15, 20)
                            && CoreSignalApi.read(level, coreId, internal) == 0,
                    "Master off retained or accepted addon power");
            core.wireless().master(true);
        });
        test.runAfterDelay(8, () -> {
            core.wireless().tick(level);
            test.assertTrue(CoreSignalApi.read(level, coreId, internal) == 0,
                    "A discarded addon pulse reappeared after restarting wireless");
            test.succeed();
        });
    }

    @GameTest(template = "combat", batch = "addon_integration_death", timeoutTicks = 30)
    public static void SurvivalDeathUsesPreReleaseIdentityAndManualReleaseDoesNotPost(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var core = assembled(test, SableLife.SURVIVAL_LIFE_CORE.get(), 3);
        var released = assembled(test, SableLife.HEART.get(), 10);
        core.refundAttackTokens(1_000_000);
        core.tryActivate(author);
        released.tryActivate(author);
        test.assertTrue(core.operational() && released.operational(), "Could not activate both death fixtures");
        var id = core.creatureId();
        var releaseId = released.creatureId();
        var eventCount = new int[1];
        var releaseCount = new int[1];
        var observed = new CoreDeathEvent[1];
        var survivalStateAtDispatch = new HeartState[1];
        DEATH_LISTENERS.put(id, event -> {
            eventCount[0]++;
            observed[0] = event;
            survivalStateAtDispatch[0] = core.health().state();
        });
        DEATH_LISTENERS.put(releaseId, event -> releaseCount[0]++);
        test.assertTrue(released.resetForCreative(author) && releaseCount[0] == 0,
                "Manual core release was reported as a death");
        test.assertTrue(core.adjustOwnHealth(-core.health().maximum(), false) && eventCount[0] == 0,
                "A configured nonlethal health adjustment posted a death");
        var position = worldPosition(core);
        test.assertTrue(core.adjustOwnHealth(-core.health().maximum(), true)
                        && survivalStateAtDispatch[0] == HeartState.DORMANT && eventCount[0] == 1,
                "Survival lethal health adjustment did not finish normal release before dispatch");
        test.assertTrue(observed[0].creatureId().equals(id) && observed[0].coreType() == Core.SURVIVAL
                        && observed[0].position().distanceTo(position) < .01,
                "Survival death reported the released core rather than the defeated core");
        test.runAfterDelay(4, () -> {
            test.assertTrue(eventCount[0] == 1 && releaseCount[0] == 0,
                    "Cleanup emitted a duplicate or synthetic death event");
            DEATH_LISTENERS.remove(id);
            DEATH_LISTENERS.remove(releaseId);
            test.succeed();
        });
    }

    private static void registerRecoveryModule() {
        if (CoreSettingsRegistry.find(PAGE) == null) {
            CoreSettingsRegistry.register(new CoreSettingsPage(PAGE, "test.recovery", Set.of(Core.HEART),
                    List.of(CoreSetting.integer("recovery_strength", "test.recovery.strength", 0, 15, 3, 1))));
        }
        if (ModuleRegistry.find(MODULE.toString()) == null) {
            ModuleRegistry.register(new ModuleDefinition(MODULE, "Test recovery output", "Test recovery output",
                    ModuleDefinition.Category.FUNCTION, Set.of(Core.HEART), ModuleDefinition.MarkMode.NONE,
                    List.of(), () -> new ModuleBehavior() {
                @Override public void onStart(ModuleContext context) {
                    var probe = MODULES.get(context.creatureId());
                    if (probe != null) probe.starts++;
                }

                @Override public void onTick(ModuleContext context) {
                    var probe = MODULES.get(context.creatureId());
                    if (probe == null) return;
                    probe.input = context.internalSignal(1);
                    probe.configuredStrength = context.coreSetting(PAGE, "recovery_strength");
                    probe.held = context.setInternalSignal(2, (int) probe.configuredStrength);
                }

                @Override public void onStop(ModuleContext context) {
                    var probe = MODULES.get(context.creatureId());
                    if (probe != null) probe.stops++;
                }
            }));
        }
    }

    private static int channel(HeartBlockEntity core, int mode) {
        int index = core.wireless().add();
        core.wireless().channel(index).set(6, mode);
        return index + 1;
    }

    private static HeartBlockEntity assembled(GameTestHelper test, Block type, int x) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(x, 7, 4));
        level.setBlockAndUpdate(pos, type.defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        LoadedCoreIndex.observe(core);
        return core;
    }

    private static Vec3 worldPosition(HeartBlockEntity core) {
        return SableBodyProbe.toWorld(core.getLevel(), core.getBlockPos().getCenter());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("addon_integration_test", path);
    }
}
