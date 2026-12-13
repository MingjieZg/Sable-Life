package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.api.moveset.MoveSetConditionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.ModuleMoveSet;
import dev.sablelife.module.ModuleCombat;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.MoveRules;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class MoveSetDamageGameTests {
    private static final String DAMAGE = "dispatchDamage", THRESHOLD = "dispatchDamageThreshold",
            WINDOW = "dispatchDamageWindow", INTERRUPT = "dispatchInterrupt";

    private record Fixture(HeartBlockEntity core, ServerPlayer editor, VirtualModule table, BlockPos world) {
        void tick() { core.modules().tick(core); }
        boolean powered(VirtualModule output) { return HeartModules.triggered(output, core); }
    }

    @GameTest(template = "combat", batch = "moveset_addon_condition", timeoutTicks = 35)
    public static void AddonConditionEnablesPriorityInterruptionOnlyForTheConfiguredMove(GameTestHelper h) {
        checkAddonInterrupt(h, false);
    }

    @GameTest(template = "combat", batch = "moveset_addon_condition", timeoutTicks = 35)
    public static void RoamingAddonCanInterruptWithoutATarget(GameTestHelper h) {
        checkAddonInterrupt(h, true);
    }

    private static void checkAddonInterrupt(GameTestHelper h, boolean roaming) {
        var f = fixture(h);
        var id = ResourceLocation.fromNamespaceAndPath("sablelife_test", (roaming ? "r" : "a").repeat(49));
        h.assertTrue(id.toString().length() == MoveSetConditionRegistry.MAX_ID_LENGTH, "Incorrect boundary fixture");
        var approved = new AtomicBoolean();
        var seen = new AtomicBoolean();
        var reaction = f.core().modules().add("wireless_redstone");
        add(h, f, 0, reaction, 1, 0);
        var move = f.table().moveSet().get(0);
        MoveSetConditionRegistry.register(new MoveSetConditionRegistry.Definition(id, "test.condition", "",
                Set.of(Core.HEART), context -> {
                    if (context.level() != h.getLevel() || !context.creatureId().equals(f.core().creatureId())
                            || !context.moveSetId().equals(f.table().id()) || !context.moveId().equals(move.config().id())
                            || context.coreType() != Core.HEART) return false;
                    seen.set(true);
                    return approved.get();
                }));
        if (roaming) {
            h.assertTrue(f.table().edit("ignoreConditions", 2, ""), "Could not enable roaming");
            f.core().modules().changed();
        }
        edit(h, f, MoveRules.ADDON_CONDITION, 1, "0|" + id);
        h.assertTrue(!request(h, f, MoveRules.ADDON_CONDITION, 1, "0|" + id + "a")
                        && !request(h, f, MoveRules.ADDON_CONDITION, 2, "0|" + id),
                "Invalid addon condition edits were accepted");
        h.assertTrue(!request(h, f, MoveRules.ADDON_CONDITION, 1, "31|" + id), "Missing move could be configured");
        var oversized = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(oversized, new ModuleNetworking.Action(1, 0, f.table().id(),
                    "move_set", MoveRules.ADDON_CONDITION, 1, "31|" + id + "a"));
            h.fail("An oversized addon condition packet was encoded");
        } catch (io.netty.handler.codec.EncoderException expected) {
        } finally {
            oversized.release();
        }
        h.assertTrue(MoveRules.load(move.config().save()).addonConditionEnabled(id), "Enabled condition was not saved");
        edit(h, f, "selection_mode", 1, "0");
        edit(h, f, INTERRUPT, 1, "0");
        var normal = f.core().modules().add("wireless_redstone");
        if (roaming) add(h, f, 1, normal, 3, 0);
        else normalMove(h, f, 1, normal, 3, 0);
        h.assertTrue(!f.table().moveSet().get(1).config().addonConditionEnabled(id), "Condition leaked to a different move");
        start(h, f);
        h.runAfterDelay(4, () -> {
            h.assertTrue(seen.get() && f.powered(normal) && !f.powered(reaction), "False condition did not keep the ordinary move");
            approved.set(true);
            f.tick();
            h.assertTrue(!f.powered(normal) && f.powered(reaction), "True condition did not interrupt the active move");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_addon_isolation")
    public static void MissingAddonMethodDoesNotStopFallbackOrRunDuringSnapshots(GameTestHelper h) {
        var f = fixture(h);
        var bad = f.core().modules().add("wireless_redstone");
        var good = f.core().modules().add("wireless_redstone");
        add(h, f, 0, bad, 1, 1);
        add(h, f, 1, good, 1, 1);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var broken = ResourceLocation.fromNamespaceAndPath("sablelife_test", "unlinked");
        var healthy = ResourceLocation.fromNamespaceAndPath("sablelife_test", "healthy");
        MoveSetConditionRegistry.register(new MoveSetConditionRegistry.Definition(broken, "test.broken", "",
                Set.of(Core.HEART), context -> {
                    calls.incrementAndGet();
                    throw new NoSuchMethodError("Synthetic missing addon interface");
                }));
        MoveSetConditionRegistry.register(new MoveSetConditionRegistry.Definition(healthy, "test.healthy", "",
                Set.of(Core.HEART), context -> true));
        edit(h, f, MoveRules.ADDON_CONDITION, 1, "0|" + broken);
        edit(h, f, MoveRules.ADDON_CONDITION, 1, "1|" + healthy);
        edit(h, f, "selection_mode", 1, "0");
        edit(h, f, INTERRUPT, 1, "0");
        h.assertTrue(row(f,0).getString("Status").equals("conditions") && calls.get() == 0, "Editor ran the condition");
        start(h,f);
        h.runAfterDelay(5, () -> {
            h.assertTrue(f.powered(good) && !f.powered(bad) && row(f,0).getString("Status").equals("conditions")
                    && row(f,1).getString("Status").equals("ready"), "Broken condition blocked an unrelated addon or looked ready");
            h.assertTrue(calls.get()==1 && f.table().moveSet().get(0).config().addonConditionEnabled(broken),
                    "Broken condition was retried every tick or removed");
            f.core().modules().changed();
            f.tick();
            h.assertTrue(calls.get()==2, "Condition was never retried after editing");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_addon_recovery")
    public static void TemporaryFailureAndFalsePredicateShowBlockedWithoutExtraCalls(GameTestHelper h) {
        var f = fixture(h);
        var out = f.core().modules().add("wireless_redstone");
        add(h, f, 0, out, 1, 1);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var enabled = new AtomicBoolean();
        var id = ResourceLocation.fromNamespaceAndPath("sablelife_test", "temporary");
        MoveSetConditionRegistry.register(new MoveSetConditionRegistry.Definition(id, "test.temporary", "",
                Set.of(Core.HEART), context -> {
                    if (calls.incrementAndGet() == 1) throw new IllegalStateException("Synthetic temporary addon failure");
                    return enabled.get();
                }));
        edit(h, f, MoveRules.ADDON_CONDITION, 1, "0|" + id);
        start(h, f);
        h.runAfterDelay(3, () -> {
            int before = calls.get();
            h.assertTrue(before > 1 && row(f,0).getString("Status").equals("conditions")
                    && calls.get()==before && !f.powered(out), "False predicate looked ready or snapshot ran its callback");
            enabled.set(true);
        });
        h.runAfterDelay(6, () -> {
            h.assertTrue(f.powered(out) && row(f,0).getString("Status").equals("ready"), "Condition never recovered");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_addon_missing")
    public static void MissingAddonConditionSurvivesLoadingAndCanBeIgnoredOrRemoved(GameTestHelper h) {
        var f = fixture(h);
        var output = f.core().modules().add("wireless_redstone");
        add(h, f, 0, output, 1, 0);
        var saved = f.table().moveSet().save();
        var id = ResourceLocation.fromNamespaceAndPath("missing_addon", "later");
        var config = saved.getCompound(0).getCompound("Config");
        h.assertTrue(MoveRules.load(config).addonConditions().isEmpty(), "Old configuration unexpectedly enabled an addon condition");
        var ids = new ListTag();
        ids.add(StringTag.valueOf(id.toString()));
        config.put("AddonConditions", ids);
        f.table().moveSet().load(saved);
        h.assertTrue(f.table().moveSet().save().equals(saved), "Loading dropped the missing addon's ID");
        f.table().edit("ignoreConditions", 1, "");
        f.core().modules().changed();
        h.assertTrue(!request(h, f, MoveRules.ADDON_CONDITION, 0, "0|" + id), "Ignore conditions did not lock the edit");
        f.table().edit("ignoreConditions", 0, "");
        f.core().modules().changed();
        edit(h, f, MoveRules.ADDON_CONDITION, 0, "0|" + id);
        h.assertTrue(f.table().moveSet().get(0).config().addonConditions().isEmpty(), "Missing addon condition could not be removed");
        f.table().moveSet().load(saved);
        f.core().modules().changed();
        start(h, f);
        h.assertTrue(!f.powered(output), "A move with a missing condition was allowed");
        f.table().edit("ignoreConditions", 2, "");
        f.core().modules().changed();
        f.tick();
        h.assertTrue(!f.powered(output) && row(f,0).getString("Status").equals("conditions")
                        && f.table().moveSet().get(0).config().addonConditionEnabled(id),
                "Roaming bypassed a missing addon or discarded its saved condition");
        f.table().edit("ignoreConditions", 1, "");
        f.core().modules().changed();
        f.tick();
        h.assertTrue(f.powered(output), "Ignore conditions did not bypass the addon condition");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "moveset_damage_flame", timeoutTicks = 45)
    public static void HeavyHitInterruptsFlameAndFlameCanResume(GameTestHelper h) {
        var f = fixture(h);
        var stagger = reaction(h, f, 0, 80, 80, true, .8, 30);
        var wireless = f.core().wireless();
        int channel = wireless.add();
        h.assertTrue(channel >= 0 && wireless.channel(channel).set(6, 3), "Could not create a programmed relay channel");
        stagger.edit("redstoneChannel", channel + 1, "");
        stagger.edit("redstonePower", 11, "");
        var flame = f.core().modules().add("flame");
        flame.anchors(List.of(ModuleAnchor.create(f.core(), f.core().getBlockPos().east(), Direction.EAST)));
        flame.edit("range", 5, "");
        flame.edit("flameSpeed", 4, "");
        flame.edit("damage", 2, "");
        flame.edit("burn", 0, "");
        normalMove(h, f, 1, flame, 4, 1);
        var first = cow(h, f, flame);
        var replacement = new Cow[1];
        start(h, f);
        h.runAfterDelay(6, () -> {
            h.assertTrue(f.powered(flame) && first.getHealth() < 20, "The original move emitted no real flame hit");
            first.discard();
            hit(h, f, 80);
            f.tick();
            h.assertTrue(f.powered(stagger) && !f.powered(flame), "A qualifying hit did not interrupt the flame move");
        });
        h.runAfterDelay(9, () -> replacement[0] = cow(h, f, flame));
        h.runAfterDelay(17, () -> {
            h.assertTrue(f.powered(stagger) && wireless.output(channel) == 11, "The reaction did not run its real redstone relay");
            h.assertTrue(!f.powered(flame) && replacement[0].getHealth() == 20, "Flame kept damaging fresh targets during stagger");
        });
        h.runAfterDelay(33, () -> {
            h.assertTrue(f.powered(flame) && replacement[0].getHealth() < 20 && wireless.output(channel) == 0,
                    "The ordinary move did not resume after the stagger timeline");
            replacement[0].discard();
        });
        h.runAfterDelay(38, () -> {
            for (int damage : new int[]{30, 30}) {
                hit(h, f, damage);
                f.tick();
                h.assertTrue(f.powered(flame) && !f.powered(stagger), "A sub-threshold hit interrupted the flame early");
            }
            hit(h, f, 20);
            f.tick();
            h.assertTrue(f.powered(stagger) && !f.powered(flame), "Three hits totaling the threshold did not interrupt the flame");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_damage_conditions")
    public static void SettledHitsAccumulateWithoutRequiringAnEnemyOrSensor(GameTestHelper h) {
        var f = fixture(h);
        var stagger = reaction(h, f, 0, 80, 80, true, 1, 0);
        edit(h, f, "phaseUpper", 90, "0");
        f.table().edit("facingSource", 1, "");
        h.assertTrue(f.core().adaptiveDefense().configure(true, .1, 75, 20), "Could not configure adaptive mitigation");
        start(h, f);
        for (int n = 1; n <= 3; n++) {
            h.assertTrue(Math.abs(hit(h, f, 80) - 20) < .001, "Fixture did not settle the expected actual HP loss");
            f.tick();
            var state = row(f, 0);
            h.assertTrue(!f.powered(stagger) && !state.getBoolean("DamageReady")
                            && Math.abs(state.getDouble("DamageProgress") - n * 20) < .001,
                    "Raw damage was counted in place of post-mitigation damage");
        }
        hit(h, f, 80);
        f.tick();
        h.assertTrue(!f.powered(stagger) && row(f, 0).getBoolean("DamageReady"),
                "Damage bypassed the configured HP phase");
        h.assertTrue(f.core().adjustOwnHealth(-25, false), "Could not enter the configured HP phase");
        f.tick();
        h.assertTrue(f.powered(stagger) && f.core().modules().moveTarget(stagger.id()) == null,
                "Accumulated damage failed to trigger without a living target or assigned sensor");
        hit(h, f, 80);
        f.tick();
        h.assertTrue(row(f, 0).getDouble("DamageProgress") == 0,
                "An active stagger with zero reuse cooldown still collected damage");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "moveset_damage_window", timeoutTicks = 34)
    public static void FiniteDamageExpiresAndIndefinitePriorityWaitsForTheActiveMove(GameTestHelper h) {
        var f = fixture(h);
        var expiring = reaction(h, f, 0, 80, 3, false, 1, 0);
        var indefinite = reaction(h, f, 1, 80, 0, false, 1, 0);
        var normal = f.core().modules().add("wireless_redstone");
        normalMove(h, f, 2, normal, .6, 3);
        start(h, f);
        hit(h, f, 45);
        f.tick();
        h.assertTrue(row(f, 0).getDouble("DamageProgress") == 45 && row(f, 1).getDouble("DamageProgress") == 45,
                "The first hit was not recorded for both configured window lengths");
        h.runAfterDelay(6, () -> {
            h.assertTrue(row(f, 0).getDouble("DamageProgress") == 0 && row(f, 1).getDouble("DamageProgress") == 45,
                    "Finite and indefinite damage windows expired in the same way");
            hit(h, f, 35);
            f.tick();
            h.assertTrue(row(f, 0).getDouble("DamageProgress") == 35 && row(f, 1).getBoolean("DamageReady")
                            && f.powered(normal) && !f.powered(indefinite),
                    "An armed Priority reaction without interruption did not wait for the current move");
        });
        h.runAfterDelay(13, () -> h.assertTrue(!f.powered(indefinite), "Priority alone bypassed the outgoing move's rest"));
        h.runAfterDelay(19, () -> {
            h.assertTrue(f.powered(indefinite) && !f.powered(expiring),
                    "The retained indefinite receipt did not start the appropriate reaction after rest");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_damage_cooldown", timeoutTicks = 38)
    public static void ReceiptIsConsumedAcrossRowsAndDamageDuringCooldownDoesNotQueue(GameTestHelper h) {
        var f = fixture(h);
        var first = reaction(h, f, 0, 80, 80, true, .3, 20);
        var second = reaction(h, f, 1, 80, 80, true, .3, 0);
        var normal = f.core().modules().add("wireless_redstone");
        normalMove(h, f, 2, normal, 4, 1);
        start(h, f);
        hit(h, f, 90);
        f.tick();
        h.assertTrue(f.powered(first) && !f.powered(second) && !row(f, 1).getBoolean("DamageReady"),
                "One damage receipt armed multiple authored reaction rows");
        h.runAfterDelay(3, () -> {
            hit(h, f, 80);
            f.tick();
            h.assertTrue(f.powered(first) && !f.powered(second) && !row(f, 1).getBoolean("DamageReady"),
                    "Damage during an active stagger armed another reaction");
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(f.powered(normal), "The outgoing reaction did not relinquish control");
            hit(h, f, 80);
            f.tick();
            h.assertTrue(!f.powered(first) && !f.powered(second), "Damage during reuse cooldown triggered another row");
        });
        h.runAfterDelay(23, () -> {
            h.assertTrue(f.powered(normal) && !f.powered(first) && !f.powered(second),
                    "Damage received during reuse cooldown queued an automatic stagger");
            hit(h, f, 80);
            f.tick();
            h.assertTrue(f.powered(first) && !f.powered(second), "A fresh hit did not rearm after reuse cooldown");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_damage_late")
    public static void AHitAfterTheSchedulerGetsOnePassWithTheShortestWindow(GameTestHelper h) {
        var f = fixture(h);
        var stagger = reaction(h, f, 0, 80, 1, true, 1, 0);
        var normal = f.core().modules().add("wireless_redstone");
        normalMove(h, f, 1, normal, 4, 1);
        start(h, f);
        hit(h, f, 80);
        h.assertTrue(f.powered(normal) && row(f, 0).getBoolean("DamageReady"),
                "The late hit did not enter the pool while the outgoing move was still running");
        h.runAfterDelay(1, () -> {
            f.tick();
            h.assertTrue(f.powered(stagger) && !f.powered(normal),
                    "The minimum window expired without giving a late hit a scheduler pass");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_damage_conditions")
    public static void IgnoreSuppressesInterruptionAndDiscardsReceivedDamage(GameTestHelper h) {
        var f = fixture(h);
        var stagger = reaction(h, f, 0, 80, 80, true, 1, 0);
        var normal = f.core().modules().add("wireless_redstone");
        normalMove(h, f, 1, normal, 4, 1);
        start(h, f);
        hit(h, f, 80);
        h.assertTrue(row(f, 0).getBoolean("DamageReady") && f.powered(normal),
                "Fixture did not queue a stagger threshold during the current move");

        f.table().edit("ignoreConditions", 1, "");
        f.tick();
        h.assertTrue(f.powered(normal) && !f.powered(stagger) && row(f, 0).getDouble("DamageProgress") == 0,
                "Ignore still interrupted the active move or retained its queued damage");
        hit(h, f, 80);
        f.tick();
        h.assertTrue(f.powered(normal) && !f.powered(stagger), "Damage received during Ignore interrupted the active move");

        f.table().edit("ignoreConditions", 0, "");
        f.tick();
        h.assertTrue(f.powered(normal) && row(f, 0).getDouble("DamageProgress") == 0,
                "Turning Ignore off restored damage recorded before or during Ignore");
        hit(h, f, 50);
        f.tick();
        h.assertTrue(f.powered(normal) && row(f, 0).getDouble("DamageProgress") == 50,
                "Turning Ignore off did not restore the saved threshold");
        hit(h, f, 30);
        f.tick();
        h.assertTrue(f.powered(stagger) && !f.powered(normal), "Fresh damage no longer triggered the restored reaction");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "moveset_damage_conditions")
    public static void DamageAndObstacleConditionsCombineAndLegacyRowsKeepDefaults(GameTestHelper h) {
        var f = fixture(h);
        var stagger = f.core().modules().add("wireless_redstone");
        add(h, f, 0, stagger, 1, 1);
        var old = f.table().moveSet().get(0).config().save();
        for (String key : List.of(DAMAGE, THRESHOLD, WINDOW)) old.getCompound("Settings").remove(key);
        var loaded = MoveRules.load(old);
        h.assertTrue(loaded.value(DAMAGE) == 0 && loaded.value(THRESHOLD) == 80 && loaded.value(WINDOW) == 80,
                "A legacy move gained a damage condition or the wrong defaults");
        edit(h, f, DAMAGE, 1, "0");
        h.assertTrue(!request(h, f, INTERRUPT, 1, "0"), "A weighted reaction was allowed to interrupt");
        h.assertTrue(!request(h, f, WINDOW, -1, "0") && !request(h, f, WINDOW, 12001, "0"),
                "An invalid damage window passed the codec and settings validator");
        edit(h, f, WINDOW, 12000, "0");
        edit(h, f, THRESHOLD, 1_000_000, "0");
        h.assertTrue(!request(h, f, THRESHOLD, 1_000_001, "0"), "An invalid damage threshold reached storage");
        edit(h, f, WINDOW, 80, "0");
        edit(h, f, THRESHOLD, 80, "0");
        edit(h, f, "selection_mode", 1, "0");
        edit(h, f, "dispatchObstacle", 1, "0");
        edit(h, f, "obstacle_mark", 0, "0");
        h.assertTrue(MarkingSessions.select(f.editor(), f.core().getBlockPos().east(), Direction.EAST),
                "Could not commit the obstacle face");
        var wall = f.world().east(2);
        var level = h.getLevel();
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        start(h, f);
        h.assertTrue(!f.powered(stagger), "Obstacle alone bypassed the received-damage requirement");
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        hit(h, f, 80);
        f.tick();
        h.assertTrue(!f.powered(stagger), "Damage alone bypassed the obstacle requirement");
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        f.tick();
        h.assertTrue(f.powered(stagger), "Both enabled conditions matched without starting the move");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "move_target_patrol", timeoutTicks = 65)
    public static void PatrolYieldsToAnAttackAndResumesWithoutAChannel(GameTestHelper h) {
        var f = fixture(h);
        var core = f.core();
        var patrol = core.modules().add("linear_movement");
        patrol.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.EAST)));
        patrol.edit("linearMode",1,"");
        patrol.edit("chargeTime",0,"");
        patrol.edit("travelSpeed",1,"");
        patrol.edit("interval",0,"");
        var attack = core.modules().add("flame");
        attack.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.EAST)));
        attack.edit("range",5,"");
        attack.edit("flameSpeed",4,"");
        attack.edit("damage",2,"");
        attack.edit("burn",0,"");
        add(h,f,0,attack,1,1);
        add(h,f,1,patrol,4,1);
        for (String row : List.of("0","1")) {
            edit(h,f,"target",1,row);
            edit(h,f,"dispatchFar",8,row);
            edit(h,f,"dispatchCooldown",0,row);
            edit(h,f,"dispatchRepeat",1,row);
        }
        edit(h,f,"dispatchTargetGate",3,"1");
        edit(h,f,"dispatchTargetGate",1,"0");
        edit(h,f,"selection_mode",1,"0");
        edit(h,f,INTERRUPT,1,"0");
        var target = new Cow[1];
        var initial = ModuleArena.corePosition(core);
        start(h,f);
        h.runAtTickTime(6,()->{
            h.assertTrue(f.powered(patrol) && !f.powered(attack),"Patrol never started");
            h.assertTrue(ModuleArena.corePosition(core).subtract(initial).horizontalDistance()>.05,
                    "Patrol did not move");
            target[0] = cow(h,f,attack);
        });
        h.runAtTickTime(15,()->{
            h.assertTrue(f.powered(attack) && !f.powered(patrol) && target[0].getHealth()<20,
                    "Priority attack did not interrupt patrol and hit the new target");
            h.assertTrue(row(f,1).getString("Status").equals("conditions"),"Patrol still eligible in combat");
            target[0].discard();
        });
        h.runAtTickTime(34,()->{
            h.assertTrue(f.powered(patrol) && !f.powered(attack),"Patrol did not resume after combat");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "move_target_gate")
    public static void TargetModesValidatePacketsAndRetainFiltersAndPhase(GameTestHelper h) {
        var f = fixture(h);
        var out = f.core().modules().add("wireless_redstone");
        add(h,f,0,out,1,1);
        var rule = f.table().moveSet().get(0).config();
        for (double bad : new double[]{-1,.5,4}) {
            h.assertTrue(!request(h,f,"dispatchTargetGate",bad,"0") && rule.value("dispatchTargetGate")==0,
                    "Accepted invalid mode "+bad);
        }
        edit(h,f,"dispatchTargetGate",3,"0");
        edit(h,f,"dispatchFar",7,"0");
        h.assertTrue(!request(h,f,"inheritMoveTarget",1,"0"),"Patrol inherited an absent target");
        edit(h,f,"dispatchTargetGate",2,"0");
        h.assertTrue(!request(h,f,"dispatchFar",9,"0"),"Ignored filters still editable");
        edit(h,f,"phaseUpper",80,"0");
        for(int mode : new int[]{0,1,2,3}) {
            edit(h,f,"dispatchTargetGate",mode,"0");
            var restored = VirtualModule.load(f.table().save()).moveSet().get(0).config();
            h.assertTrue(restored.value("dispatchTargetGate")==mode && restored.value("dispatchFar")==7
                    && restored.value("phaseUpper")==80 && restored.value("inheritMoveTarget")==1,"Lost settings "+mode);
        }
        start(h,f);
        for(int mode : new int[]{3,2}) {
            rule.edit("dispatchTargetGate",mode,"");
            h.assertTrue(row(f,0).getString("Status").equals("conditions"),"Target mode bypassed HP check");
        }
        h.assertTrue(f.core().adjustOwnHealth(-300,false),"Could not enter HP phase");
        f.tick();
        h.assertTrue(f.powered(out),"Ignore target still searched for a target");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "move_patrol_sight", timeoutTicks = 140)
    public static void PatrolWaitsForItsOwnSightMemoryAndReacquires(GameTestHelper h) {
        var f = fixture(h);
        var out = f.core().modules().add("wireless_redstone");
        add(h,f,0,out,3,1);
        edit(h,f,"dispatchTargetGate",3,"0");
        edit(h,f,"target",1,"0");
        edit(h,f,"lineOfSight",1,"0");
        edit(h,f,"sightMemory",100,"0");
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(f.world().getCenter().add(0,0,-4));
        h.getLevel().addFreshEntity(cow);
        start(h,f);
        var rule = f.table().moveSet().get(0).config();
        h.runAtTickTime(5, () -> {
            h.assertTrue(rule.targetPresent(f.core()) && !f.powered(out), "Patrol ignored a visible target");
            patrolWall(h, f, true);
        });
        h.runAtTickTime(9, () -> {
            h.assertTrue(!rule.targetPresent(f.core()) && !f.powered(out)
                    && row(f,0).getString("Status").equals("conditions"), "Obscured target was forgotten immediately");
            patrolWall(h, f, false);
        });
        h.runAtTickTime(15, () -> {
            h.assertTrue(rule.targetPresent(f.core()), "Target was not visible after removing the wall");
            patrolWall(h, f, true);
        });
        h.runAtTickTime(110, () -> h.assertTrue(!f.powered(out), "Reacquisition did not reset the patrol timer"));
        h.runAtTickTime(120, () -> {
            h.assertTrue(f.powered(out) && f.core().modules().moveTarget(out.id()) == null,
                    "Patrol remained blocked after expiry or inherited an absent target");
            cow.discard();
            h.succeed();
        });
    }

    private static void patrolWall(GameTestHelper h, Fixture f, boolean present) {
        for (int x=-1;x<=1;x++) for (int y=-1;y<=3;y++)
            h.getLevel().setBlockAndUpdate(f.world().offset(x,y,-2), (present ? Blocks.STONE : Blocks.AIR).defaultBlockState());
    }

    @GameTest(template = "combat", batch = "move_target_filters")
    public static void NoTargetUsesValidFiltersAndOldInactiveInterruptStaysInactive(GameTestHelper h) {
        var f = fixture(h);
        var out = f.core().modules().add("wireless_redstone");
        add(h,f,0,out,1,1);
        edit(h,f,"dispatchTargetGate",1,"0");
        edit(h,f,"selection_mode",1,"0");
        edit(h,f,INTERRUPT,1,"0");
        var rule = f.table().moveSet().get(0).config();
        var old = rule.save();
        h.assertTrue(MoveRules.load(old).value(INTERRUPT)==1,"New target interrupt lost on reload");
        old.remove("TargetInterrupt");
        var dormant = MoveRules.load(old);
        h.assertTrue(dormant.value(INTERRUPT)==0 && MoveRules.load(dormant.save()).value(INTERRUPT)==0,
                "Activated an old interrupt without a reaction");
        dormant.edit("dispatchDamage",1,"");
        h.assertTrue(dormant.value(INTERRUPT)==1,"Forgot original interrupt with reaction restored");
        old.getCompound("Settings").remove("dispatchTargetGate");
        h.assertTrue(MoveRules.load(old).requiresTarget(),"Older move lost its default target check");

        edit(h,f,"dispatchTargetGate",3,"0");
        edit(h,f,"target",1,"0");
        edit(h,f,"dispatchFar",8,"0");
        var c = EntityType.COW.create(h.getLevel());
        c.setNoGravity(true);
        c.setNoAi(true);
        c.setPos(f.world().getCenter().add(0,0,-4));
        h.getLevel().addFreshEntity(c);
        start(h,f);
        h.assertTrue(!f.powered(out),"No-target move ran near a valid target");
        rule.edit("dispatchFar",2,"");
        h.assertTrue(row(f,0).getString("Status").equals("ready"),"Out-of-range target blocked patrol");
        rule.edit("dispatchNear",5,"");
        h.assertTrue(row(f,0).getString("Status").equals("conditions"),"Invalid range allowed patrol");
        rule.edit("dispatchNear",0,"");
        f.table().edit("facingSource",1,"");
        h.assertTrue(row(f,0).getString("Status").equals("conditions"),"Missing sensor counted as a clear area");
        f.table().edit("ignoreConditions",2,"");
        h.assertTrue(row(f,0).getString("Status").equals("ready")
                && ModuleMoveSet.ruleLocked(f.table(),f.table().moveSet().get(0),INTERRUPT,false),
                "Outer override left a target-only interrupt enabled");
        c.discard();
        h.succeed();
    }

    private static Fixture fixture(GameTestHelper h) {
        var level = h.getLevel();
        var base = h.absolutePos(new BlockPos(4, 20, 4));
        var muzzle = base.east();
        level.setBlockAndUpdate(base, SableLife.HEART.get().defaultBlockState());
        for (var pos : List.of(muzzle, base.below(), muzzle.below()))
            level.setBlockAndUpdate(pos, Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(base.getX(), base.getY(), base.getZ(), muzzle.getX(), muzzle.getY(), muzzle.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, base, List.of(base, muzzle), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var editor = TestActors.creative(level);
        editor.setPos(base.getCenter().add(-1, 0, 0));
        h.assertTrue(core.editCore(editor, "health", 1000, ""), "Could not configure fixture HP");
        return new Fixture(core, editor, core.modules().add("move_set"), base);
    }

    @GameTest(template = "combat", batch = "moveset_new_stage", timeoutTicks = 24)
    public static void AStageLimitedSignalMoveRearmsWhenHealthLeavesAndReturns(GameTestHelper h) {
        var f = fixture(h);
        var out = f.core().modules().add("wireless_redstone");
        add(h, f, 0, out, .1, 1);
        var wireless = f.core().wireless();
        int channel = wireless.add();
        h.assertTrue(channel >= 0 && wireless.channel(channel).set(6, 3), "Could not configure a programmed channel");
        edit(h, f, "dispatchSignalChannel", channel + 1, "0");
        edit(h, f, "dispatchStageLimit", 1, "0");
        edit(h, f, "dispatchCooldown", 0, "0");
        edit(h, f, "phaseUpper", 90, "0");
        edit(h, f, "phaseLower", 20, "0");
        start(h, f);
        wireless.programOutputs("moveset_test", Map.of(channel, 15));
        h.runAtTickTime(3, () -> {
            h.assertTrue(!f.powered(out), "Channel should not bypass the health phase");
            h.assertTrue(f.core().adjustOwnHealth(-200, false), "Could not enter health phase");
            f.tick();
            h.assertTrue(f.powered(out), "Signal could not qualify a targetless move inside its phase");
        });
        h.runAtTickTime(9, () -> {
            h.assertTrue(!f.powered(out) && row(f, 0).getString("Status").equals("conditions"),
                    "Holding the signal replayed a once-per-stage move");
            h.assertTrue(f.core().adjustOwnHealth(200, false), "Could not leave health phase");
            f.tick();
        });
        h.runAtTickTime(12, () -> {
            h.assertTrue(f.core().adjustOwnHealth(-200, false), "Could not reenter health phase");
            f.tick();
            h.assertTrue(f.powered(out), "Leaving and reentering a health phase did not replenish its uses");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_new_signal", timeoutTicks = 25)
    public static void RisingChannelNeedsANewEdgeAndSurvivesWirelessReindexing(GameTestHelper h) {
        var f = fixture(h);
        var out = f.core().modules().add("wireless_redstone");
        add(h, f, 0, out, .1, 1);
        var wireless = f.core().wireless();
        int unused = wireless.add();
        int channel = wireless.add();
        h.assertTrue(channel > unused && wireless.channel(channel).set(6, 3), "Could not configure the second channel");
        edit(h, f, "dispatchSignalChannel", channel + 1, "0");
        edit(h, f, "dispatchSignalMode", 2, "0");
        edit(h, f, "dispatchCooldown", 0, "0");
        start(h, f);
        h.assertTrue(!f.powered(out), "A low signal started a rising-edge move");
        h.runAtTickTime(4, () -> {
            wireless.programOutputs("moveset_test", Map.of(channel, 15));
            f.tick();
        });
        h.runAtTickTime(5, () -> {
            h.assertTrue(f.powered(out), "The rising edge did not start its move");
        });
        h.runAtTickTime(10, () -> {
            h.assertTrue(!f.powered(out), "Holding the signal kept starting a rising-edge move");
            h.assertTrue(f.table().wirelessChannelDeleted(unused)
                    && f.table().moveSet().get(0).config().value("dispatchSignalChannel") == channel,
                    "Deleting an earlier channel did not shift the saved reference");
            h.assertTrue(f.table().wirelessChannelDeleted(channel - 1)
                    && f.table().moveSet().get(0).config().value("dispatchSignalChannel") == 0,
                    "Deleting a watched channel did not clear its reference");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_new_part")
    public static void DamageConditionCountsOnlyTheMarkedConnectedPart(GameTestHelper h) throws ReflectiveOperationException {
        var f = fixture(h);
        var level = h.getLevel();
        var corePos = f.core().getBlockPos();
        var bearing = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("simulated", "swivel_bearing"));
        h.assertTrue(bearing != Blocks.AIR, "Native swivel fixture dependency missing");
        var joint = corePos.west();
        level.setBlockAndUpdate(joint, bearing.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(joint.above(), Blocks.IRON_BLOCK.defaultBlockState());
        var controller = level.getBlockEntity(joint);
        controller.getClass().getMethod("assemble").invoke(controller);
        var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, corePos);
        var child = dev.ryanhcode.sable.api.SubLevelHelper.getConnectedChain(body).stream()
                .filter(candidate -> candidate != body).findFirst().orElseThrow();
        var mark = child.getPlot().getCenterBlock();
        if (!level.getBlockState(mark).is(Blocks.IRON_BLOCK)) mark = mark.above();
        var out = reaction(h, f, 0, 80, 80, false, 1, 0);
        edit(h, f, "dispatchDamageScope", 1, "0");
        edit(h, f, "damage_mark", 0, "0");
        h.assertTrue(MarkingSessions.select(f.editor(), mark, Direction.NORTH), "Could not mark the connected arm");
        var loaded = MoveRules.load(f.table().moveSet().get(0).config().save());
        h.assertTrue(loaded.damageMark() != null && loaded.damageMark().bodyId().equals(child.getUniqueId()),
                "Marked damage part did not survive through the saved rule");
        start(h, f);
        h.assertTrue(f.core().damageFromHit(corePos, 80, f.editor()), "Main-body hit did not settle");
        f.tick();
        h.assertTrue(!f.powered(out) && row(f, 0).getDouble("DamageProgress") == 0, "Unmarked body damage counted");
        h.assertTrue(f.core().damageFromHit(mark, 80, f.editor()), "Marked-arm hit did not settle");
        f.tick();
        h.assertTrue(f.powered(out), "A qualifying hit on the selected arm did not start the move");
        h.succeed();
    }

    private static VirtualModule reaction(GameTestHelper h, Fixture f, int index, double threshold, int window,
                                          boolean interrupt, double duration, int cooldown) {
        var output = f.core().modules().add("wireless_redstone");
        add(h, f, index, output, duration, 1);
        var row = String.valueOf(index);
        edit(h, f, DAMAGE, 1, row);
        edit(h, f, THRESHOLD, threshold, row);
        edit(h, f, WINDOW, window, row);
        edit(h, f, "selection_mode", 1, row);
        if (interrupt) edit(h, f, INTERRUPT, 1, row);
        edit(h, f, "dispatchCooldown", cooldown, row);
        return output;
    }

    private static void normalMove(GameTestHelper h, Fixture f, int index, VirtualModule output, double duration, int rest) {
        add(h, f, index, output, duration, rest);
        var row = String.valueOf(index);
        edit(h, f, "dispatchCooldown", 0, row);
        edit(h, f, "target", 1, row);
        edit(h, f, "dispatchFar", 8, row);
        var target = EntityType.COW.create(h.getLevel());
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(f.world().getCenter().add(0, 0, -3));
        h.getLevel().addFreshEntity(target);
    }

    private static void add(GameTestHelper h, Fixture f, int index, VirtualModule output, double duration, int rest) {
        var row = String.valueOf(index);
        edit(h, f, "add", 0, "");
        edit(h, f, "action_add", 0, row + "|" + output.id());
        edit(h, f, "action_duration", duration, row + "|0");
        edit(h, f, "dispatchBusy", 1, row);
        edit(h, f, "dispatchRest", rest, row);
    }

    private static void start(GameTestHelper h, Fixture f) {
        f.core().tryActivate(f.editor());
        h.assertTrue(f.core().operational(), "Could not activate fixture core");
        f.tick();
    }

    private static Cow cow(GameTestHelper h, Fixture f, VirtualModule flame) {
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(20);
        cow.setHealth(20);
        cow.setPos(ModuleCombat.nozzle(f.core(), flame).add(2, -.7, 0));
        h.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static double hit(GameTestHelper h, Fixture f, float raw) {
        double before = f.core().health().current();
        h.assertTrue(f.core().damageFromHit(f.core().getBlockPos().east(), raw, f.editor()),
                "The test hit never passed normal damage settlement");
        return before - f.core().health().current();
    }

    private static CompoundTag row(Fixture f, int index) {
        var modules = f.core().modules().snapshot(f.core(), false).getList("Modules", 10);
        for (var tag : modules) {
            var module = (CompoundTag) tag;
            if (module.hasUUID("Id") && f.table().id().equals(module.getUUID("Id")))
                return module.getCompound("MoveSetRuntime").getList("Rows", 10).getCompound(index);
        }
        throw new IllegalStateException("Fixture Move Set missing from server snapshot");
    }

    private static void edit(GameTestHelper h, Fixture f, String key, double value, String args) {
        h.assertTrue(request(h, f, key, value, args), "Move Set editor rejected " + key);
    }

    private static boolean request(GameTestHelper h, Fixture f, String key, double value, String args) {
        var menu = new HeartDashboardMenu(1, f.editor().getInventory(), f.core());
        var action = new ModuleNetworking.Action(1, f.core().modules().revision(), f.table().id(), "move_set", key, value, args);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var read = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(read.equals(action), "Move Set damage setting changed during packet round-trip");
            return menu.action(f.editor(), read.revision(), read.module(), read.operation(), read.key(), read.value(), read.text());
        } finally {
            buffer.release();
        }
    }

    private MoveSetDamageGameTests() {}
}
