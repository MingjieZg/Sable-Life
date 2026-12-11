package dev.sablelife.testing;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.MoveRules;
import dev.sablelife.module.MoveSet;
import dev.sablelife.module.VirtualModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class DenseMoveSetConditionGameTests {
    private record Fixture(HeartBlockEntity core, ServerPlayer editor, BlockPos limb) {}

    @GameTest(template = "combat", batch = "moveset_dense_conditions", timeoutTicks = 68)
    public static void FullSavedTableCombinesDamageScopeSignalsStageCountsAndPreviousCompletion(GameTestHelper h)
            throws ReflectiveOperationException {
        var f = fixture(h);
        var modules = f.core().modules();
        var wireless = f.core().wireless();
        int markedChannel = channel(h, f);
        int allChannel = channel(h, f);
        int lastChannel = channel(h, f);
        int gateChannel = channel(h, f);
        var table = modules.add("move_set");
        h.assertTrue(table.edit("trigger", 2, "") && table.edit("channel", gateChannel + 1, ""),
                "Could not bind the table to its internal start/stop channel");
        var outputs = new ArrayList<UUID>();
        for (int i = 0; i < MoveSet.LIMIT; i++) {
            var output = modules.add("wireless_redstone");
            outputs.add(output.id());
            int rowChannel = i == 0 ? markedChannel : i == 1 ? allChannel : lastChannel;
            addRow(h, modules, table.moveSet(), i, output, rowChannel);
        }
        h.assertTrue(!table.moveSet().edit("add", 0, "", modules), "A full table accepted a 33rd move");

        var markedPart = ModuleAnchor.create(f.core(), f.limb(), Direction.NORTH);
        h.assertTrue(markedPart != null, "Could not create a mark on the connected fixture limb");
        var rows = table.moveSet().save();
        for (int i = 0; i < rows.size(); i++) {
            if (usesMarkedPart(i)) rows.getCompound(i).getCompound("Config").put(MoveRules.DAMAGE_MARK, markedPart.save());
        }
        table.moveSet().load(rows);
        modules.changed();
        var tableId = table.id();
        modules.load(modules.save());
        var reloaded = modules.find(tableId);
        h.assertTrue(reloaded != null && reloaded.moveSet().save().equals(rows),
                "Reload changed the full table's ordering, rule IDs, action references, or damage marks");
        f.core().tryActivate(f.editor());
        h.assertTrue(f.core().operational(), "Dense Move Set fixture failed to activate");
        f.core().wireless().programOutputs("dense_moveset_gate", Map.of(gateChannel, 15));

        h.runAtTickTime(3, () -> {
            h.assertTrue(f.core().adjustOwnHealth(-150, false), "Could not enter the configured HP phase");
            signal(f, Map.of(markedChannel, 15));
        });
        h.runAtTickTime(5, () -> {
            assertOnly(h, f, outputs, -1);
            hit(h, f, f.core().getBlockPos());
            assertOnly(h, f, outputs, -1);
            h.assertTrue(progress(f, reloaded, 0) == 0 && progress(f, reloaded, 1) == 80,
                    "Unmarked-body damage leaked into the marked part's history");
        });
        h.runAtTickTime(7, () -> signal(f, Map.of()));
        h.runAtTickTime(9, () -> {
            hit(h, f, f.limb());
            assertOnly(h, f, outputs, -1);
            h.assertTrue(progress(f, reloaded, 0) == 80 && progress(f, reloaded, 1) == 160,
                    "Marked and all-body damage histories did not remain distinct");
        });
        h.runAtTickTime(11, () -> signal(f, Map.of(markedChannel, 15, allChannel, 15)));
        h.runAtTickTime(13, () -> {
            assertOnly(h, f, outputs, 0);
            h.assertTrue(progress(f, reloaded, 0) == 0 && progress(f, reloaded, 1) == 0,
                    "Starting the marked move did not consume the table's shared damage history");
            signal(f, Map.of(markedChannel, 15));
        });
        h.runAtTickTime(18, () -> {
            hit(h, f, f.limb());
            assertOnly(h, f, outputs, -1);
            h.assertTrue(progress(f, reloaded, 0) == 80, "The once-per-phase gate lost a confirmed damage sample");
            signal(f, Map.of(allChannel, 15));
        });
        h.runAtTickTime(20, () -> assertOnly(h, f, outputs, 1));
        h.runAtTickTime(25, () -> {
            assertOnly(h, f, outputs, -1);
            hit(h, f, f.core().getBlockPos());
            assertOnly(h, f, outputs, 1);
        });
        h.runAtTickTime(32, () -> {
            hit(h, f, f.core().getBlockPos());
            assertOnly(h, f, outputs, -1);
            signal(f, Map.of());
            h.assertTrue(f.core().adjustOwnHealth(1000, false), "Could not leave the HP phase and reset stage uses");
        });
        h.runAtTickTime(35, () -> {
            h.assertTrue(f.core().adjustOwnHealth(-150, false), "Could not return to the HP phase");
            hit(h, f, f.limb());
            signal(f, Map.of(markedChannel, 15, allChannel, 15));
        });
        h.runAtTickTime(37, () -> {
            assertOnly(h, f, outputs, 0);
            signal(f, Map.of());
        });
        h.runAtTickTime(44, () -> {
            hit(h, f, f.limb());
            assertOnly(h, f, outputs, -1);
            signal(f, Map.of(lastChannel, 15));
        });
        h.runAtTickTime(46, () -> {
            assertOnly(h, f, outputs, MoveSet.LIMIT - 1);
            f.core().wireless().programOutputs("dense_moveset_gate", Map.of());
            signal(f, Map.of(markedChannel, 15));
        });
        h.runAtTickTime(50, () -> {
            h.assertTrue(f.core().operational() && !HeartModules.triggered(reloaded, f.core()),
                    "The whole-table channel did not stop only the Move Set");
            hit(h, f, f.limb());
            assertOnly(h, f, outputs, -1);
        });
        h.runAtTickTime(53, () -> f.core().wireless().programOutputs("dense_moveset_gate", Map.of(gateChannel, 15)));
        h.runAtTickTime(56, () -> {
            h.assertTrue(HeartModules.triggered(reloaded, f.core()), "The whole-table channel did not re-enable the Move Set");
            assertOnly(h, f, outputs, -1);
            h.assertTrue(progress(f, reloaded, 0) == 0, "The stopped table banked damage for the next round");
            hit(h, f, f.limb());
            assertOnly(h, f, outputs, 0);
            h.succeed();
        });
    }

    private static void addRow(GameTestHelper h, HeartModules modules, MoveSet moves,
                               int row, VirtualModule output, int channel) {
        var index = Integer.toString(row);
        edit(h, modules, moves, "add", 0, "");
        edit(h, modules, moves, "name", 0, index + "|Combo " + (row + 1));
        edit(h, modules, moves, "action_add", 0, index + "|" + output.id());
        edit(h, modules, moves, "action_duration", .2, index + "|0");
        edit(h, modules, moves, "selection_mode", 1, index);
        edit(h, modules, moves, "dispatchBusy", 1, index);
        edit(h, modules, moves, "dispatchRest", 1, index);
        edit(h, modules, moves, "dispatchCooldown", 0, index);
        edit(h, modules, moves, "phaseLower", 20, index);
        edit(h, modules, moves, "phaseUpper", 90, index);
        edit(h, modules, moves, "dispatchDamage", 1, index);
        edit(h, modules, moves, "dispatchDamageScope", usesMarkedPart(row) ? 1 : 0, index);
        edit(h, modules, moves, "dispatchDamageThreshold", row < 2 || row == MoveSet.LIMIT - 1 ? 80 : 1000 + row, index);
        edit(h, modules, moves, "dispatchDamageWindow", 80, index);
        edit(h, modules, moves, "dispatchSignalChannel", channel + 1, index);
        edit(h, modules, moves, "dispatchStageLimit", row == 0 ? 1 : 2, index);
        if (row == MoveSet.LIMIT - 1) edit(h, modules, moves, "dispatchResult", 4, index);
    }

    private static boolean usesMarkedPart(int row) {
        return row % 2 == 0 || row == MoveSet.LIMIT - 1;
    }

    private static void edit(GameTestHelper h, HeartModules modules, MoveSet moves, String key, double value, String text) {
        h.assertTrue(moves.edit(key, value, text, modules), "Could not configure " + key + " for " + text);
    }

    private static Fixture fixture(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var base = h.absolutePos(new BlockPos(4, 20, 4));
        var block = base.east();
        level.setBlockAndUpdate(base, SableLife.HEART.get().defaultBlockState());
        for (var pos : List.of(block, base.below(), block.below()))
            level.setBlockAndUpdate(pos, Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(base.getX(), base.getY(), base.getZ(), block.getX(), block.getY(), block.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, base, List.of(base, block), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var editor = TestActors.creative(level);
        editor.setPos(base.getCenter().add(-1, 0, 0));
        h.assertTrue(core.editCore(editor, "health", 1000, ""), "Could not configure fixture health");
        var bearing = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("simulated", "swivel_bearing"));
        h.assertTrue(bearing != Blocks.AIR, "Native swivel fixture dependency missing");
        var joint = core.getBlockPos().west();
        level.setBlockAndUpdate(joint, bearing.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(joint.above(), Blocks.IRON_BLOCK.defaultBlockState());
        var controller = level.getBlockEntity(joint);
        controller.getClass().getMethod("assemble").invoke(controller);
        var main = Sable.HELPER.getContaining(level, core.getBlockPos());
        var limb = SubLevelHelper.getConnectedChain(main).stream().filter(candidate -> candidate != main).findFirst().orElseThrow();
        var mark = limb.getPlot().getCenterBlock();
        if (!level.getBlockState(mark).is(Blocks.IRON_BLOCK)) mark = mark.above();
        return new Fixture(core, editor, mark);
    }

    private static int channel(GameTestHelper h, Fixture f) {
        var wireless = f.core().wireless();
        int channel = wireless.add();
        h.assertTrue(channel >= 0 && wireless.channel(channel).set(6, 3), "Could not configure a program channel");
        return channel;
    }

    private static void signal(Fixture f, Map<Integer, Integer> strengths) {
        f.core().wireless().programOutputs("dense_moveset_test", strengths);
    }

    private static void hit(GameTestHelper h, Fixture f, BlockPos block) {
        h.assertTrue(f.core().damageFromHit(block, 80, f.editor()), "Fixture damage was refused");
    }

    private static void assertOnly(GameTestHelper h, Fixture f, List<UUID> outputs, int expectedRow) {
        var modules = f.core().modules();
        modules.tick(f.core());
        for (int i = 0; i < outputs.size(); i++) {
            h.assertTrue(HeartModules.triggered(modules.find(outputs.get(i)), f.core()) == (i == expectedRow),
                    "Incorrect action state for row " + (i + 1) + ", expected active row " + (expectedRow + 1));
        }
    }

    private static double progress(Fixture f, VirtualModule table, int row) {
        var modules = f.core().modules().snapshot(f.core(), false).getList("Modules", 10);
        for (var entry : modules) {
            var tag = (CompoundTag) entry;
            if (tag.hasUUID("Id") && tag.getUUID("Id").equals(table.id()))
                return tag.getCompound("MoveSetRuntime").getList("Rows", 10).getCompound(row).getDouble("DamageProgress");
        }
        throw new IllegalStateException("Reloaded dense table was absent from its dashboard snapshot");
    }
}
