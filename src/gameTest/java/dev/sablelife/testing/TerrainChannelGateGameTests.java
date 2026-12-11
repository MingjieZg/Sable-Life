package dev.sablelife.testing;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.heart.HeartWireless;
import dev.sablelife.module.LinearMovementGeometry;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.ModuleNetworking;
import io.netty.buffer.Unpooled;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@GameTestHolder("sablelife_terrain_tests")
@PrefixGameTestTemplate(false)
public final class TerrainChannelGateGameTests {
    private static final String KEY = "crushDisableChannel";
    private static final String SOURCE = "terrain_gate_test";
    private static final Vec3 EAST = new Vec3(.2, 0, 0);

    @GameTest(template = "combat", batch = "terrain_channel_gate", timeoutTicks = 45)
    public static void InternalSignalStopsCollisionAndRestartsDelayedContact(GameTestHelper test) {
        var rig = fixture(test);
        var level = test.getLevel();
        var wireless = rig.core.wireless();
        int selected = internal(wireless);
        test.assertTrue(edit(test, rig.menu, rig.author, selected + 1, "")
                && rig.menu.action(rig.author, "crushDelay", .2, ""), "Collision gate or delay could not be authored");
        level.setBlockAndUpdate(rig.wall, Blocks.STONE.defaultBlockState());
        test.assertTrue(advance(rig) && level.getBlockState(rig.wall).is(Blocks.STONE), "No delayed contact was pending");
        wireless.programOutputs(SOURCE, Map.of(selected, 9));
        test.assertTrue(wireless.resetStrength(selected) == 9 && !advance(rig), "Powered internal signal did not stop delayed contact");
        test.runAfterDelay(5, () -> {
            test.assertTrue(level.getBlockState(rig.wall).is(Blocks.STONE) && !advance(rig), "Tick or travel broke terrain while paused");
            wireless.programOutputs(SOURCE, Map.of());
            test.assertTrue(advance(rig) && level.getBlockState(rig.wall).is(Blocks.STONE), "Old delay carried through the pause");
            test.runAfterDelay(5, () -> {
                advance(rig);
                test.assertTrue(level.getBlockState(rig.wall).isAir(), "Collision breaking did not resume after the new delay");
                test.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "terrain_channel_gate")
    public static void CreateReceiverPausesUntilSignalClearsAndFollowsChannelDeletion(GameTestHelper test) {
        var rig = fixture(test);
        var level = test.getLevel();
        var wireless = rig.core.wireless();
        int earlier = internal(wireless);
        int selected = wireless.add();
        var receiver = wireless.channel(selected);
        receiver.set(6, 1);
        receiver.frequency(false, new ItemStack(Items.RECOVERY_COMPASS));
        receiver.frequency(true, new ItemStack(Items.SEA_PICKLE));
        test.assertTrue(edit(test, rig.menu, rig.author, selected + 1, "") && wireless.remove(earlier)
                && rig.core.terrainSettings().disableChannel() == selected, "Gate did not follow the same receiving channel after row deletion");
        int shifted = selected - 1;
        var sender = new Sender(rig.wall.south(2), Couple.create(Frequency.of(receiver.first()), Frequency.of(receiver.second())));
        var network = Create.REDSTONE_LINK_NETWORK_HANDLER;
        network.addToNetwork(level, sender);
        try {
            wireless.tick(level);
            test.assertTrue(wireless.input(shifted) == 11, "Create receiver did not receive external power");
            level.setBlockAndUpdate(rig.wall, Blocks.STONE.defaultBlockState());
            advance(rig);
            test.assertTrue(level.getBlockState(rig.wall).is(Blocks.STONE), "Powered Create RX did not pause the terrain breaker");
            sender.power = 0;
            network.updateNetworkOf(level, sender);
            test.assertTrue(wireless.input(shifted) == 0, "Create receiver did not clear external power");
            advance(rig);
            test.assertTrue(level.getBlockState(rig.wall).isAir(), "Terrain breaker did not resume after RX power cleared");
            test.assertTrue(wireless.remove(shifted) && rig.core.terrainSettings().disableChannel() == 0,
                    "Removing the selected channel did not clear the gate");
        } finally {
            network.removeFromNetwork(level, sender);
        }
        test.succeed();
    }

    @GameTest(template = "combat", batch = "terrain_channel_gate")
    public static void GateMenuValidatesLimitsAndSaveReloadLeavesMissingChannelInactive(GameTestHelper test) {
        var rig = fixture(test);
        var level = test.getLevel();
        var core = rig.core;
        var original = core.saveWithoutMetadata(level.registryAccess());
        test.assertTrue(core.terrainSettings().disableChannel() == 0 && rig.menu.snapshot().getInt(KEY) == 0
                && !original.getCompound("TerrainBreaking").contains("DisableChannel"), "Legacy/default state was not off");
        var outsider = TestActors.creative(level);
        outsider.setGameMode(GameType.SPECTATOR);
        outsider.setPos(rig.author.position());
        test.assertTrue(!edit(test, new HeartSettingsMenu(2, outsider.getInventory(), core, 5), outsider, 1, ""),
                "Spectator changed the collision signal gate");
        for (double value : new double[]{-1, .5, HeartWireless.CHANNELS + 1., Double.POSITIVE_INFINITY}) {
            test.assertTrue(!edit(test, rig.menu, rig.author, value, ""), "Invalid channel number accepted: " + value);
        }
        test.assertTrue(!edit(test, rig.menu, rig.author, 1, "unexpected"), "Unexpected channel text accepted");
        int maximum = HeartWireless.CHANNELS;
        test.assertTrue(edit(test, rig.menu, rig.author, maximum, "") && rig.menu.snapshot().getInt(KEY) == maximum,
                "Valid maximum channel number did not reach the normal menu snapshot");
        var saved = core.saveWithoutMetadata(level.registryAccess());
        core.loadWithComponents(saved, level.registryAccess());
        test.assertTrue(core.terrainSettings().disableChannel() == maximum, "Channel gate was lost on world save/load");
        level.setBlockAndUpdate(rig.wall, Blocks.STONE.defaultBlockState());
        advance(rig);
        test.assertTrue(level.getBlockState(rig.wall).isAir(), "Missing channel blocked ordinary collisions");
        core.loadWithComponents(original, level.registryAccess());
        test.assertTrue(core.terrainSettings().disableChannel() == 0 && core.terrainSettings().enabled(), "Legacy reload changed collision permissions");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "terrain_channel_gate")
    public static void PoweredGateLeavesMeleeTerrainBreakingIndependent(GameTestHelper test) {
        var rig = TerrainMeleeGameTests.fixture(test, false);
        var terrain = rig.core().terrainSettings();
        terrain.edit("crushEnabled", 1, "");
        var wireless = rig.core().wireless();
        int channel = internal(wireless);
        terrain.edit(KEY, channel + 1, "");
        wireless.programOutputs(SOURCE, Map.of(channel, 15));
        TerrainMeleeGameTests.on(rig);
        var target = rig.target();
        TerrainMeleeGameTests.stone(test, target);
        rig.tick();
        test.assertTrue(wireless.resetStrength(channel) == 15 && test.getLevel().getBlockState(target).isAir(),
                "The active collision gate blocked an independent melee release");
        TerrainMeleeGameTests.done(test, rig);
    }

    private record Rig(HeartBlockEntity core, Player author, HeartSettingsMenu menu, BlockPos wall) {}

    private static Rig fixture(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 8, 4));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(
                pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()));
        level.setBlockAndUpdate(pos.below(), Blocks.BEDROCK.defaultBlockState());
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var author = TestActors.creative(level);
        author.setPos(ModuleArena.corePosition(core));
        core.tryActivate(author);
        core.terrainSettings().edit("crushEnabled", 1, "");
        return new Rig(core, author, new HeartSettingsMenu(1, author.getInventory(), core, 5), pos.east());
    }

    private static int internal(HeartWireless wireless) {
        int index = wireless.add();
        wireless.channel(index).set(6, 3);
        return index;
    }

    private static boolean advance(Rig rig) {
        return rig.core.terrainBreaker().advance(rig.core, LinearMovementGeometry.capture(rig.core), EAST);
    }

    private static boolean edit(GameTestHelper test, HeartSettingsMenu menu, Player actor, double value, String text) {
        var action = new ModuleNetworking.Action(menu.containerId, 0, new UUID(0, 0), "core", KEY, value, text);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(bytes, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(bytes);
            test.assertTrue(action.equals(decoded), "Collision channel menu packet lost a field");
            return menu.action(actor, decoded.key(), decoded.value(), decoded.text());
        } finally {
            bytes.release();
        }
    }

    private static final class Sender implements IRedstoneLinkable {
        private final BlockPos position;
        private final Couple<Frequency> key;
        private int power = 11;

        private Sender(BlockPos position, Couple<Frequency> key) { this.position = position; this.key = key; }
        @Override public int getTransmittedStrength() { return power; }
        @Override public void setReceivedStrength(int value) {}
        @Override public boolean isListening() { return false; }
        @Override public boolean isAlive() { return true; }
        @Override public Couple<Frequency> getNetworkKey() { return key; }
        @Override public BlockPos getLocation() { return position; }
    }
}
