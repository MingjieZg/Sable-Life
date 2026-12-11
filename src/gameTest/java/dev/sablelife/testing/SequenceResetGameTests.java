package dev.sablelife.testing;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ChannelDiagnostics;
import dev.sablelife.module.ModuleConnections;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.VirtualModule;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class SequenceResetGameTests {
    private static final String RESET = ModuleFields.SEQUENCE_RESET_CHANNEL;

    @GameTest(template = "combat", batch = "sequence_reset_auto")
    public static void AutomaticResetFollowsEffectiveOutputAndNativeReceiver(GameTestHelper test) {
        var core = core(test);
        var wireless = core.wireless();
        var module = core.modules().add("sequence");
        configureSequence(module);
        test.assertTrue(module.edit(RESET, 2, ""), "Could not bind reset to channel 2");
        var reset = wireless.channel(1);
        reset.set(7, 1);
        reset.frequency(false, Items.NETHER_STAR.getDefaultInstance());
        var graph = ModuleConnections.endpoints(core.modules().all());
        core.tryActivate(TestActors.creative(test.getLevel()));
        wireless.programOutputs("independent", Map.of(2, 7));
        core.modules().tick(core);
        test.assertTrue(running(core, module) && wireless.output(0) == 15 && !diagnosticExternal(core, graph),
                "The sequence did not start, or the internal reset endpoint was classified as RX");
        wireless.programOutputs("reset", Map.of(1, 9));
        wireless.programOutputs("reset", Map.of());
        core.modules().tick(core);
        test.assertTrue(wireless.output(1) == 9 && !running(core, module) && wireless.output(0) == 0,
                "The Sequence reset did not read the effective latched output");

        reset.set(6, 1);
        test.assertTrue(diagnosticExternal(core, graph),
                "The cached graph did not follow the reset channel's live RX mode");
        test.runAfterDelay(2, () -> {
            var level = test.getLevel();
            wireless.tick(level);
            core.modules().tick(core);
            test.assertTrue(wireless.input(1) == 0 && running(core, module) && wireless.output(2) == 7,
                    "The idle receiver retained the old reset or disturbed another channel");
            var sender = new Sender(core.getBlockPos(), Couple.create(Frequency.of(reset.first()), Frequency.of(reset.second())));
            var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
            network.addToNetwork(level, sender);
            try {
                core.modules().tick(core);
                test.assertTrue(wireless.input(1) == 15 && wireless.output(1) == 0
                                && !running(core, module) && wireless.output(0) == 0 && wireless.output(2) == 7,
                        "The Sequence did not stop on native external RX");
                reset.set(0, 0);
                core.modules().tick(core);
                test.assertTrue(wireless.input(1) == 0 && running(core, module) && wireless.output(2) == 7,
                        "Disabling the configured receiver retained its reset or changed independent output");
            } finally {
                network.removeFromNetwork(level, sender);
            }
            test.succeed();
        });
    }

    @GameTest(template = "combat", batch = "sequence_reset_legacy")
    public static void LegacyDirectionsSurviveReloadCopyPresetAndChannelDeletion(GameTestHelper test) {
        var core = core(test);
        var oldOutput = legacySequence(1);
        var oldInput = legacySequence(0);
        var oldDefault = legacySequence(-1);
        var saved = new CompoundTag();
        var list = new ListTag();
        list.add(oldOutput);
        list.add(oldInput);
        list.add(oldDefault);
        saved.put("Modules", list);
        core.modules().load(saved);
        var modules = core.modules().all();
        var output = modules.get(0);
        var input = modules.get(1);
        var implicitInput = modules.get(2);
        assertLegacy(test, output, 2, 1);
        assertLegacy(test, input, 2, 0);
        assertLegacy(test, implicitInput, 2, 0);
        var copied = core.modules().copy(implicitInput.id());
        assertLegacy(test, copied, 2, 0);
        assertLegacy(test, ModulePreset.create(oldOutput), 2, 1);
        assertLegacy(test, VirtualModule.load(input.save()), 2, 0);
        core.modules().remove(copied.id());

        core.tryActivate(TestActors.creative(test.getLevel()));
        core.wireless().programOutputs("reset", Map.of(1, 15));
        core.modules().tick(core);
        test.assertTrue(!running(core, output) && running(core, input) && running(core, implicitInput),
                "Internal output reset a legacy RX binding or failed to reset a legacy output binding");

        test.assertTrue(core.wireless().remove(0), "Could not delete channel ahead of the legacy reset");
        assertLegacy(test, input, 1, 0);
        assertLegacy(test, output, 1, 1);
        test.assertTrue(core.wireless().remove(0) && input.value(RESET) == 0
                        && !input.save().getCompound("Settings").contains("resetSource"),
                "Deleting the bound channel silently redirected its legacy reset");
        test.succeed();
    }

    private static boolean running(HeartBlockEntity core, VirtualModule module) {
        return core.modules().sequenceSnapshot(module.id()).getBoolean("Running");
    }

    private static boolean diagnosticExternal(HeartBlockEntity core, List<ModuleConnections.Endpoint> endpoints) {
        var rows = ChannelDiagnostics.snapshot(core, 1, endpoints).getList("Links", Tag.TAG_COMPOUND);
        if (rows.size() != 1 || !rows.getCompound(0).getString("Detail").equals("reset")) {
            throw new IllegalStateException("Reset link is missing from channel diagnostics");
        }
        return rows.getCompound(0).getBoolean("External");
    }

    private static CompoundTag legacySequence(int direction) {
        var module = new VirtualModule("sequence");
        configureSequence(module);
        module.edit(RESET, 2, "");
        var saved = module.save();
        var settings = saved.getCompound("Settings");
        settings.remove("ResetFollowsChannel");
        if (direction >= 0) settings.putDouble("resetSource", direction);
        return saved;
    }

    private static void configureSequence(VirtualModule module) {
        module.edit("sequenceRepeat", 1, "");
        module.editSequence("add", 0, 0);
        module.editSequence("time", 0, 4);
    }

    private static void assertLegacy(GameTestHelper test, VirtualModule module, int channel, int direction) {
        var settings = module.save().getCompound("Settings");
        test.assertTrue(module.value(RESET) == channel && settings.contains("resetSource", Tag.TAG_ANY_NUMERIC)
                        && settings.getInt("resetSource") == direction && !settings.getBoolean("ResetFollowsChannel"),
                "Legacy reset direction was lost during load, copy, preset, or renumbering");
    }

    private static HeartBlockEntity core(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(3, 30, 3));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var box = new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()), box);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        for (int i = 0; i < 3; i++) core.wireless().channel(core.wireless().add()).set(6, 3);
        return core;
    }

    private record Sender(BlockPos getLocation, Couple<Frequency> getNetworkKey) implements IRedstoneLinkable {
        @Override public int getTransmittedStrength() { return 15; }
        @Override public void setReceivedStrength(int value) {}
        @Override public boolean isListening() { return false; }
        @Override public boolean isAlive() { return true; }
    }
}
