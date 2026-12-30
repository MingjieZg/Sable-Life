package dev.sablelife.testing;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.*;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleSignals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class HeartWirelessGameTests {
    @GameTest(template = "combat", batch = "wireless_channel_local_edit", timeoutTicks = 45)
    public static void liveRedstoneMenuEditsPreserveIndependentLatchAndCreateLinks(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(3, 6, 3), SableLife.REDSTONE_CORE.get());
        var level = h.getLevel(); var wireless = heart.wireless();
        var player = TestActors.creative(level);
        player.setPos(SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter()));
        var held = wireless.channel(1); held.set(6, 3); held.set(7, 1);
        held.frequency(false, new ItemStack(Items.AMETHYST_SHARD));
        var output = wireless.channel(2);
        output.frequency(false, new ItemStack(Items.HEART_OF_THE_SEA));
        output.frequency(true, new ItemStack(Items.BLAZE_ROD));
        output.set(6, 2); output.set(3, 0); output.set(4, 7); output.set(2, Integer.MAX_VALUE);
        var input = wireless.channel(3);
        input.frequency(false, output.first()); input.frequency(true, output.second()); input.set(6, 1);
        var receiver = receiver(h, new BlockPos(6, 6, 7), Items.HEART_OF_THE_SEA, Items.BLAZE_ROD);
        wireless.programOutputs("local-edit-fixture", java.util.Map.of(1, 9));
        wireless.programOutputs("local-edit-fixture", java.util.Map.of());
        // Create refreshes links on a global five-tick cadence. Wait for both ends of the
        // initial link, then check the menu edits immediately and again three ticks later.
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(heart.operational() && heart.canEdit(player) && wireless.output(1) == 9
                            && wireless.input(3) == 7 && receiver.getReceivedSignal() == 7,
                    "Editable live Redstone Core latch/RX/TX fixture did not settle: latch=" + wireless.output(1)
                            + " rx=" + wireless.input(3) + " tx=" + receiver.getReceivedSignal());
        }).thenExecute(() -> {
            var menu = new HeartWirelessMenu(1, player.getInventory(), heart);
            h.assertTrue(menu.clickMenuButton(player, 4 << 16 | 9)
                            && menu.clickMenuButton(player, 9 << 16 | 3)
                            && menu.clickMenuButton(player, 9 << 16 | 3),
                    "Changed or unchanged channel A menu edit was rejected");
            output.frequency(false, new ItemStack(Items.HEART_OF_THE_SEA, 64));
            output.set(4, 7); output.set(2, Integer.MAX_VALUE); output.set(2, Integer.MAX_VALUE);
            held.set(4, 99); held.set(8, -1); held.frequency(false, new ItemStack(Items.AMETHYST_SHARD, 64));
            h.assertTrue(menu.rename(player, 0, "Renamed A") && menu.clickMenuButton(player, 10 << 16),
                    "Normal rename or add-channel request was rejected");
            h.assertTrue(wireless.output(1) == 9 && wireless.input(3) == 7 && receiver.getReceivedSignal() == 7,
                    "Editing, resubmitting, renaming or adding A disrupted independent live latch/RX/TX");
        }).thenExecuteAfter(3, () ->
                h.assertTrue(wireless.output(1) == 9 && wireless.input(3) == 7 && receiver.getReceivedSignal() == 7,
                        "Independent channel state was lost on the following ticks")).thenSucceed();
    }

    @GameTest(template = "combat", batch = "wireless_program_edit")
    public static void compatibleProgramEditsPreserveSignalsAndInvalidModesCannotResurrectThem(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(3, 6, 3), SableLife.REDSTONE_CORE.get());
        var wireless = heart.wireless();
        var channel = wireless.channel(0); channel.set(6, 3);
        channel.frequency(false, new ItemStack(Items.AMETHYST_SHARD));
        wireless.channel(1).set(6, 3);
        var producer = java.util.UUID.randomUUID();
        wireless.programOutputs("program-edit-fixture", java.util.Map.of(0, 11, 1, 7),
                java.util.Map.of(producer, java.util.Map.of(0, 11, 1, 7)));
        h.assertTrue(channel.cycleMode(1) && channel.value(6) == 4 && wireless.output(0) == 11
                        && wireless.output(1) == 7 && wireless.moduleContributions(0).getOrDefault(producer, 0) == 11,
                "Compatible internal-to-external Sequence edit dropped active contributions");
        h.assertTrue(channel.cycleMode(-1) && channel.value(6) == 3 && wireless.output(0) == 11,
                "Compatible external-to-internal Sequence edit dropped active contributions");
        channel.set(6, 1);
        h.assertTrue(wireless.output(0) == 0 && wireless.moduleContributions(0).isEmpty()
                        && wireless.output(1) == 7 && wireless.moduleContributions(1).getOrDefault(producer, 0) == 7,
                "Leaving Sequence kept stale output or erased another channel from the same producer");
        channel.set(6, 3);
        h.assertTrue(wireless.output(0) == 0 && wireless.output(1) == 7,
                "Returning to Sequence resurrected invalidated producer state");
        wireless.programOutputs("program-edit-fixture", java.util.Map.of(0, 9, 1, 7));
        channel.set(0, 0); channel.set(0, 1);
        h.assertTrue(wireless.output(0) == 0 && wireless.output(1) == 7 && !channel.cycleMode(0)
                        && !channel.cycleMode(Integer.MIN_VALUE),
                "Disable/re-enable restored stale output or invalid direction changed the mode");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "wireless_override_local_edit", timeoutTicks = 40)
    public static void overridePulseSurvivesSiblingNoopAndCompatibleProgramEdits(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(3, 6, 3)); var level = h.getLevel();
        var author = TestActors.creative(level);
        author.setPos(SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter()));
        var wireless = heart.wireless(); var channel = wireless.channel(0);
        channel.set(6, 3); channel.frequency(false, new ItemStack(Items.AMETHYST_SHARD));
        h.assertTrue(heart.editCore(author, "overrideEnabled", 1, "")
                        && heart.editCore(author, CoreOverrideSettings.OUTPUT_CHANNEL, 1, "")
                        && heart.activateForRespawn(), "Override fixture configuration failed");
        dev.sablelife.ownership.LoadedCoreIndex.observe(heart);
        var operator = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "WirelessOperator"));
        operator.setGameMode(GameType.SURVIVAL); operator.setPos(author.position());
        h.assertTrue(CoreOverride.tryActivate(heart, operator) && wireless.output(0) == 15,
                "Override fixture did not emit its success pulse");
        h.runAfterDelay(3, () -> {
            // Live Life cores deliberately reject authoring menus; these calls cover internal consumers.
            wireless.channel(1).set(4, 9); channel.set(6, 3);
            channel.frequency(false, new ItemStack(Items.AMETHYST_SHARD, 64)); channel.set(6, 4);
            h.assertTrue(wireless.output(0) == 15 && CoreOverride.active(heart) != null,
                    "Sibling/no-op/compatible edit interrupted the Override success pulse");
        });
        h.runAfterDelay(19, () -> h.assertTrue(wireless.output(0) == 15, "Edited Override pulse ended early"));
        h.runAfterDelay(21, () -> {
            h.assertTrue(wireless.output(0) == 0 && CoreOverride.active(heart) != null,
                    "Edited Override pulse outlived its one-second deadline or ended the lease");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "wireless_add_enabled")
    public static void addChannelEnablesOnlyNewChannel(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(3, 6, 3));
        var level = h.getLevel();
        var player = TestActors.creative(level);
        player.setPos(SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter()));
        var menu = new HeartWirelessMenu(1, player.getInventory(), heart);
        h.assertTrue(menu.clickMenuButton(player, 0), "Could not disable the existing channel");
        h.assertTrue(menu.clickMenuButton(player, 7 << 16), "Could not turn off the wireless master");

        int next = menu.count();
        h.assertTrue(menu.clickMenuButton(player, 10 << 16), "Could not add a channel from the menu");
        h.assertTrue(menu.count() == next + 1 && menu.selected() == next && menu.setting(next, 0) == 1,
                "The new channel was not selected and enabled in the menu");

        var registries = level.registryAccess();
        var settings = heart.wireless().save(registries);
        heart.wireless().load(settings, registries);
        h.assertTrue(heart.wireless().channel(0).value(0) == 0 && heart.wireless().channel(next).value(0) == 1,
                "Saved channel switches did not survive reload");
        h.assertTrue(menu.value(HeartWirelessMenu.MASTER) == 0, "Adding a channel turned on the wireless master");

        h.assertTrue(menu.clickMenuButton(player, 7 << 16 | 1), "Could not turn on the wireless master");
        h.assertTrue(heart.wireless().output(next) == 0, "The new channel output power while dormant");
        heart.tryActivate(player);
        heart.wireless().tick(level);
        h.assertTrue(heart.wireless().channel(next).value(6) == 3 && heart.wireless().output(next) == 0,
                "New internal sequence channel must wait for a programmed output");
        heart.wireless().programOutputs("new-channel-test", java.util.Map.of(next, 15, 0, 15));
        heart.wireless().tick(level);
        h.assertTrue(heart.wireless().output(next) == 15 && heart.wireless().output(0) == 0,
                "Only the newly enabled sequence channel should transmit");
        h.succeed();
    }

    @GameTest(template = "combat", timeoutTicks = 100, batch="audit_heartwirelessgametests_externalreceivermatchescreatelinkandneverrunsownwaveform")
    public static void externalReceiverMatchesCreateLinkAndNeverRunsOwnWaveform(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(3, 6, 3)); var channel = heart.wireless().channel(15);
        channel.frequency(false, new ItemStack(Items.NETHER_STAR)); channel.frequency(true, new ItemStack(Items.COPPER_INGOT));
        channel.set(0, 1); channel.set(6, 1); channel.set(2, 100); channel.set(4, 15);
        var module = heart.modules().add("arrow"); module.anchors(List.of(dev.sablelife.module.ModuleAnchor.create(heart, heart.getBlockPos().east(), Direction.EAST)));
        module.edit("trigger", 3, ""); module.edit("channel", 16, ""); heart.tryActivate(dev.sablelife.testing.TestActors.creative(h.getLevel()));
        heart.wireless().tick(h.getLevel());
        h.assertTrue(heart.wireless().input(15) == 0 && heart.wireless().output(15) == 0 && !dev.sablelife.module.HeartModules.triggered(module, heart), "RX self-triggered from own waveform");
        var pos = h.absolutePos(new BlockPos(5, 6, 7)); var level = h.getLevel();
        level.setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(pos, AllBlocks.REDSTONE_LINK.getDefaultState().setValue(RedstoneLinkBlock.RECEIVER, false).setValue(RedstoneLinkBlock.FACING, Direction.UP));
        var transmitter = (RedstoneLinkBlockEntity) level.getBlockEntity(pos); transmitter.loadWithComponents(new net.minecraft.nbt.CompoundTag(), level.registryAccess()); transmitter.tick();
        var link = transmitter.getBehaviour(LinkBehaviour.TYPE); link.setFrequency(true, new ItemStack(Items.NETHER_STAR)); link.setFrequency(false, new ItemStack(Items.COPPER_INGOT));
        h.runAfterDelay(6, () -> {
            h.assertTrue(heart.wireless().input(15) > 0 && heart.wireless().output(15) == 0 && dev.sablelife.module.HeartModules.triggered(module, heart), "External Create transmitter did not gate virtual module");
            var tag = heart.wireless().save(level.registryAccess()); heart.wireless().load(tag, level.registryAccess());
            h.assertTrue(heart.wireless().channel(15).receiving(), "RX mode lost on reload"); level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(12, () -> { h.assertTrue(heart.wireless().input(15) == 0 && !dev.sablelife.module.HeartModules.triggered(module, heart), "External off left stale power"); heart.onChunkUnloaded(); h.succeed(); });
    }
    @GameTest(template = "combat", batch = "wireless_existing_create_signal", timeoutTicks = 45)
    public static void ReceiverReadsHeldAnalogSignalOnActivationAndReactivation(GameTestHelper h) {
        var level = h.getLevel();
        var origin = new BlockPos(3, 6, 3);
        level.setBlockAndUpdate(h.absolutePos(origin.below()), Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(h.absolutePos(origin.east().below()), Blocks.OBSIDIAN.defaultBlockState());
        var heart = fixture(h, origin);
        var player = TestActors.creative(level);
        var first = new ItemStack(Items.PRISMARINE_CRYSTALS);
        var second = new ItemStack(Items.MANGROVE_PROPAGULE);
        var channel = heart.wireless().channel(0);
        channel.frequency(false, first);
        channel.frequency(true, second);
        channel.set(6, 1);
        var mark = ModuleAnchor.create(heart, heart.getBlockPos().east(), Direction.EAST);
        h.assertTrue(channel.setOutputFace(0, mark), "Could not mark the receiving channel output");
        var output = mark.position(mark.body(heart)).relative(mark.face());

        var pos = h.absolutePos(new BlockPos(12, 6, 8));
        for (int i = 0; i <= 5; i++)
            level.setBlockAndUpdate(pos.west(i).below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.west(6), Blocks.REDSTONE_BLOCK.defaultBlockState());
        for (int i = 5; i >= 1; i--)
            level.setBlockAndUpdate(pos.west(i), Blocks.REDSTONE_WIRE.defaultBlockState());
        level.setBlockAndUpdate(pos, AllBlocks.REDSTONE_LINK.getDefaultState()
                .setValue(RedstoneLinkBlock.RECEIVER, false).setValue(RedstoneLinkBlock.FACING, Direction.UP));
        var transmitter = (RedstoneLinkBlockEntity) level.getBlockEntity(pos);
        transmitter.loadWithComponents(new CompoundTag(), level.registryAccess());
        transmitter.tick();
        var link = transmitter.getBehaviour(LinkBehaviour.TYPE);
        link.setFrequency(true, first);
        link.setFrequency(false, second);

        int[] expected = {0};
        h.runAfterDelay(8, () -> {
            expected[0] = link.getTransmittedStrength();
            var storage = heart.getBlockPos().getCenter();
            var world = SableBodyProbe.toWorld(level, storage);
            h.assertTrue(expected[0] > 0 && expected[0] < 15 && heart.health().state() == HeartState.DORMANT,
                    "The real transmitter did not settle at partial power before activation: " + expected[0]);
            h.assertTrue(world.distanceToSqr(pos.getCenter()) < 16 * 16
                            && storage.distanceToSqr(pos.getCenter()) > 1024 * 1024,
                    "The fixture does not distinguish projected world position from plot storage");
            player.setPos(world);
            heart.tryActivate(player);
        });
        h.runAfterDelay(12, () -> {
            assertHeldAnalog(h, heart, link, output, expected[0]);
            h.assertTrue(heart.resetForCreative(player) && heart.health().state() == HeartState.DORMANT
                            && heart.wireless().input(0) == 0 && link.getTransmittedStrength() == expected[0],
                    "Release did not clear only the receiving core");
        });
        h.runAfterDelay(15, () -> heart.tryActivate(player));
        h.runAfterDelay(19, () -> {
            assertHeldAnalog(h, heart, link, output, expected[0]);
            level.setBlockAndUpdate(pos.west(6), Blocks.STONE.defaultBlockState());
        });
        h.runAfterDelay(25, () -> {
            h.assertTrue(link.getTransmittedStrength() == 0 && heart.wireless().input(0) == 0
                            && ModuleSignals.signal(level, output, Direction.EAST) == 0,
                    "A real falling edge left stale input after reactivation");
            heart.resetForCreative(player);
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            h.succeed();
        });
    }

    private static void assertHeldAnalog(GameTestHelper h, HeartBlockEntity heart, LinkBehaviour link,
                                         BlockPos output, int expected) {
        var wireless = heart.wireless();
        h.assertTrue(heart.health().state() == HeartState.ALIVE && wireless.elapsed() > 0
                        && link.getTransmittedStrength() == expected && wireless.input(0) == expected
                        && wireless.output(0) == 0 && ModuleSignals.signal(h.getLevel(), output, Direction.EAST) == expected,
                "A newly registered receiver did not read and publish the already-held analog signal "
                        + expected + ", actual input " + wireless.input(0));
    }

    @GameTest(template = "combat", batch="audit_heartwirelessgametests_waveformboundariesandpersistence")
    public static void waveformBoundariesAndPersistence(GameTestHelper h) {
        var c = new WirelessChannel(); c.frequency(false, new ItemStack(Items.DIAMOND, 64));
        c.set(0, 1); c.set(1, 3); c.set(2, 2); c.set(3, 4); c.set(4, 7);
        h.assertTrue(c.powerAt(2) == 0 && c.powerAt(3) == 7 && c.powerAt(4) == 7
                && c.powerAt(5) == 0 && c.powerAt(8) == 0 && c.powerAt(9) == 7, "Loop boundaries wrong");
        c.set(5, 0);
        h.assertTrue(c.powerAt(3) == 7 && c.powerAt(5) == 0 && c.powerAt(9) == 0, "Single pulse repeated");
        c.set(5, 1); c.set(3, 0);
        h.assertTrue(c.powerAt(1000) == 7, "Zero off duration must remain powered");
        c.set(1, -1); c.set(2, 0); c.set(3, 99999); c.set(4, 99);
        var copy = WirelessChannel.load(c.save(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.assertTrue(copy.value(1) == 0 && copy.value(2) == 1 && copy.value(3) == 12000
                && copy.value(4) == 15 && copy.first().getCount() == 1, "Clamps or save roundtrip wrong");
        copy.first().setCount(64);
        h.assertTrue(copy.first().getCount() == 1, "Sample leaked mutable stack"); h.succeed();
    }

    @GameTest(template = "combat", batch="audit_heartwirelessgametests_independentmenucopiessamplesandrejectslockedorremoteedits")
    public static void independentMenuCopiesSamplesAndRejectsLockedOrRemoteEdits(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(4, 6, 4)); var level = h.getLevel();
        var player = FakePlayerFactory.getMinecraft(level); player.setGameMode(GameType.CREATIVE);
        player.setPos(SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter()));
        var menu = new HeartWirelessMenu(1, player.getInventory(), heart);
        menu.setCarried(new ItemStack(Items.EMERALD, 23)); menu.clicked(0, 1, ClickType.PICKUP, player);
        h.assertTrue(menu.getCarried().getCount() == 23 && heart.wireless().channel(0).first().getCount() == 1,
                "Frequency sampler consumed or duplicated inventory items");
        menu.clickMenuButton(player, 6 << 16 | 15);
        menu.clicked(1, 0, ClickType.PICKUP, player);
        menu.clickMenuButton(player, 15 << 24 | 1 << 16 | 80);
        h.assertTrue(menu.selected() == 15 && heart.wireless().channel(15).second().is(Items.EMERALD)
                && heart.wireless().channel(15).value(1) == 80, "Last channel editing failed");
        var restored = (HeartBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(heart.getBlockPos(),
                heart.getBlockState(), heart.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(restored.wireless().channel(15).value(1) == 80
                && restored.wireless().channel(15).second().is(Items.EMERALD), "Heart lost channel configuration");
        h.assertTrue(!menu.clickMenuButton(player, 6 << 16 | 16), "Invalid channel accepted");
        player.setPos(player.position().add(100, 0, 0));
        h.assertTrue(!menu.clickMenuButton(player, 1 << 16 | 5), "Remote settings edited");
        player.setPos(SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter())); heart.tryActivate(player);
        h.assertTrue(!menu.clickMenuButton(player, 1 << 16 | 5), "Active settings edited");
        menu.setCarried(ItemStack.EMPTY); menu.clicked(1, 0, ClickType.PICKUP, player);
        h.assertTrue(heart.wireless().channel(15).second().is(Items.EMERALD), "Locked sample cleared");
        player.setGameMode(GameType.SURVIVAL); var previous = player.containerMenu; heart.openWireless(player);
        h.assertTrue(!menu.stillValid(player) && previous == player.containerMenu, "Survival opened wireless UI"); h.succeed();
    }

    @GameTest(template = "combat", timeoutTicks = 100, batch="audit_heartwirelessgametests_realcreatereceiveracceptsmovingbodyheartandstopsondeath")
    public static void realCreateReceiverAcceptsMovingBodyHeartAndStopsOnDeath(GameTestHelper h) {
        var heart = fixture(h, new BlockPos(4, 6, 4)); var level = h.getLevel();
        var receiver = receiver(h, new BlockPos(4, 6, 7), Items.DIAMOND, Items.EMERALD);
        var channel = heart.wireless().channel(0);
        channel.frequency(false, new ItemStack(Items.DIAMOND)); channel.frequency(true, new ItemStack(Items.EMERALD));
        channel.set(0, 1);channel.set(6,2); channel.set(2, 100); channel.set(4, 9);
        heart.tryActivate(dev.sablelife.testing.TestActors.creative(level));
        h.runAfterDelay(5, () -> {
            h.assertTrue(receiver.getReceivedSignal() == 9 && heart.wireless().output(0) == 9,
                    "Create receiver did not match Heart's Sable plot frequencies/world range");
            var saved = heart.wireless().save(level.registryAccess()); long elapsed = heart.wireless().elapsed();
            heart.wireless().load(saved, level.registryAccess());
            h.assertTrue(heart.wireless().elapsed() == elapsed, "Reload lost running clock");
            h.assertTrue(receiver.getReceivedSignal() == 0, "Reload failed to remove previous transmitter");
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(receiver.getReceivedSignal() == 9, "Reload failed to register transmitter again");
            heart.damage(1000);
            h.assertTrue(receiver.getReceivedSignal() == 0 && heart.wireless().output(0) == 0, "Death left wireless output");
            h.succeed();
        });
    }

    @GameTest(template = "combat", timeoutTicks = 100, batch="audit_heartwirelessgametests_sharedfrequencypreservesotherheartandunloadclearsownoutput")
    public static void sharedFrequencyPreservesOtherHeartAndUnloadClearsOwnOutput(GameTestHelper h) {
        var a = fixture(h, new BlockPos(3, 6, 3)); var b = fixture(h, new BlockPos(7, 6, 3));
        var receiver = receiver(h, new BlockPos(5, 6, 7), Items.GOLD_INGOT, Items.IRON_INGOT);
        for (var heart : List.of(a, b)) {
            var c = heart.wireless().channel(0); c.frequency(false, new ItemStack(Items.GOLD_INGOT));
            c.frequency(true, new ItemStack(Items.IRON_INGOT)); c.set(0, 1);c.set(6,2); c.set(2, 100);
            c.set(4, heart == a ? 12 : 6); heart.tryActivate(dev.sablelife.testing.TestActors.creative(h.getLevel()));
        }
        // Seeing the maximum alone does not prove the weaker transmitter has joined the network.
        h.startSequence().thenWaitUntil(() -> {
            var link = receiver.getBehaviour(LinkBehaviour.TYPE);
            var network = com.simibubi.create.Create.REDSTONE_LINK_NETWORK_HANDLER.getNetworkOf(h.getLevel(), link);
            h.assertTrue(network.stream().anyMatch(tx -> tx.isAlive() && tx.getLocation().equals(b.getBlockPos())
                            && tx.getTransmittedStrength() == 6), "Second transmitter did not join the shared frequency");
            h.assertTrue(receiver.getReceivedSignal() == 12, "Same frequency maximum failed");
        }).thenExecute(() -> {
            var player = FakePlayerFactory.getMinecraft(h.getLevel()); player.setGameMode(GameType.CREATIVE);
            h.assertTrue(a.resetForCreative(player), "Failed to release the first Heart");
            try {
                h.assertTrue(receiver.getReceivedSignal() == 6, "Release changed the second signal to " + receiver.getReceivedSignal());
                b.onChunkUnloaded();
                h.assertTrue(receiver.getReceivedSignal() == 0, "Unload left stale signal");
            } finally {
                // The simulated unload leaves this assembly ticking. Prevent it from
                // joining the next test's frequency again after the unload assertion.
                b.resetForCreative(player);
            }
        }).thenSucceed();
    }

    private static RedstoneLinkBlockEntity receiver(GameTestHelper h, BlockPos relative,
            net.minecraft.world.item.Item first, net.minecraft.world.item.Item second) {
        var pos = h.absolutePos(relative); var level = h.getLevel();
        level.setBlockAndUpdate(pos.below(), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(pos, AllBlocks.REDSTONE_LINK.getDefaultState()
                .setValue(RedstoneLinkBlock.RECEIVER, true).setValue(RedstoneLinkBlock.FACING, Direction.UP));
        var be = (RedstoneLinkBlockEntity) level.getBlockEntity(pos);
        be.loadWithComponents(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
        be.tick();
        var link = be.getBehaviour(LinkBehaviour.TYPE);
        link.setFrequency(true, new ItemStack(first)); link.setFrequency(false, new ItemStack(second));
        return be;
    }
    private static HeartBlockEntity fixture(GameTestHelper h, BlockPos relative) {
        return fixture(h, relative, SableLife.HEART.get());
    }
    private static HeartBlockEntity fixture(GameTestHelper h, BlockPos relative, net.minecraft.world.level.block.Block block) {
        var level = h.getLevel(); var origin = h.absolutePos(relative);
        level.setBlockAndUpdate(origin, block.defaultBlockState());
        level.setBlockAndUpdate(origin.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, origin.east()),
                new BoundingBox3i(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 1, origin.getY(), origin.getZ()));
        var heart=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        for(int i=0;i<16;i++)heart.wireless().add();
        return heart;
    }
}
