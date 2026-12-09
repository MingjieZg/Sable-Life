package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.item.CommandWandItem;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder("sablelife_override_tests")
@PrefixGameTestTemplate(false)
public final class CoreOverrideAudioGameTests {
    @GameTest(template = "combat", batch = "core_override_audio_timed", timeoutTicks = 110)
    public static void OverrideWarningIsPrivateAndExpiryAtMovingCorePlaysOneRelease(GameTestHelper h) {
        var rig = core(h, 4);
        var core = rig.core();
        var operator = new Listener(h, "OverAudioOp", worldCore(core).add(0, 0, 3));
        var witness = new Listener(h, "OverAudioView", worldCore(core).add(2, 0, 3));
        var lockPoint = worldCore(core);

        h.assertTrue(CoreOverride.tryActivate(core, operator.player) && !CoreOverride.tryActivate(core, witness.player),
                "Fixture failed to start one override and reject the concurrent request");
        bothAt(h, operator, witness, SoundEvents.PISTON_EXTEND, lockPoint);
        h.assertTrue(operator.heard(SoundEvents.NOTE_BLOCK_BELL.value()).isEmpty(), "Warning played at activation");

        h.runAfterDelay(19, () -> h.assertTrue(operator.heard(SoundEvents.NOTE_BLOCK_BELL.value()).isEmpty(),
                "Warning played before three seconds remained"));
        h.runAfterDelay(22, () -> {
            var warnings = operator.heard(SoundEvents.NOTE_BLOCK_BELL.value());
            h.assertTrue(warnings.size() == 1 && witness.heard(SoundEvents.NOTE_BLOCK_BELL.value()).isEmpty(),
                    "Warning did not go exactly once to the lease's operator alone");
        });
        h.runAfterDelay(35, () -> {
            var body = rig.body();
            var pose = body.logicalPose();
            SubLevelPhysicsSystem.get(h.getLevel()).getPipeline().teleport(body,
                    new Vector3d(pose.position()).add(4, 0, 0), pose.orientation());
        });
        h.runAfterDelay(83, () -> {
            h.assertTrue(CoreOverride.active(core) == null && worldCore(core).distanceTo(lockPoint) > 3,
                    "Live lease did not elapse or its core did not move away from the lock sound");
            bothAt(h, operator, witness, SoundEvents.PISTON_CONTRACT, worldCore(core));
            h.assertTrue(operator.heard(SoundEvents.NOTE_BLOCK_BELL.value()).size() == 1 &&
                            witness.heard(SoundEvents.NOTE_BLOCK_BELL.value()).isEmpty() &&
                            operator.heard(SoundEvents.PISTON_EXTEND).size() == 1,
                    "Observed warning or lock replayed after expiry");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "core_override_audio_tool", timeoutTicks = 35)
    public static void CancelledChargeIsSilentAndDisablingOneLeaseReleasesAtCore(GameTestHelper h) {
        var rig = core(h, 6);
        var core = rig.core();
        var limb = core.getBlockPos().east();
        var operator = new Listener(h, "OverToolOp", worldCore(core).add(0, 0, 3));
        var witness = new Listener(h, "OverToolView", worldCore(core).add(2, 0, 3));
        h.runAfterDelay(4, () -> {
            var player = operator.player;
            var point = SableBodyProbe.toWorld(h.getLevel(), limb.getCenter());
            player.setPos(point.add(0, -player.getEyeHeight(), 3));
            player.setYRot(180);
            player.setYHeadRot(180);
            player.setXRot(0);
            var tool = SableLife.OVERRIDE_TOOL.get().getDefaultInstance();
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            var hit = CommandWandItem.pickBlock(player, player.blockInteractionRange());
            h.assertTrue(hit.getBlockPos().equals(limb), "Tool fixture ray did not strike the limb");
            h.assertTrue(player.gameMode.useItem(player, h.getLevel(), tool, InteractionHand.MAIN_HAND).consumesAction()
                            && player.isUsingItem(), "Could not begin charging before cancellation");
            player.releaseUsingItem();
            h.assertTrue(CoreOverride.active(core) == null && operator.heard(SoundEvents.PISTON_EXTEND).isEmpty()
                            && operator.heard(SoundEvents.PISTON_CONTRACT).isEmpty()
                            && operator.heard(SoundEvents.AMETHYST_BLOCK_CHIME).isEmpty(),
                    "An early release made an override success or lease ending sound");

            var hitWorld = SableBodyProbe.toWorld(h.getLevel(), hit.getLocation());
            h.assertTrue(CoreOverride.tryActivate(core, player, hitWorld), "Tool's validated strike-point activation failed");
            bothAt(h, operator, witness, SoundEvents.PISTON_EXTEND, hitWorld);
            var author = TestActors.creative(h.getLevel());
            author.setPos(worldCore(core).add(0, 0, 3));
            h.assertTrue(core.editCore(author, CoreOverrideSettings.ENABLED, 0, ""), "Could not disable the active override");
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(CoreOverride.active(core) == null, "Disabling left an active lease");
            bothAt(h, operator, witness, SoundEvents.PISTON_CONTRACT, worldCore(core));
            h.assertTrue(operator.heard(SoundEvents.NOTE_BLOCK_BELL.value()).isEmpty(),
                    "An early disabled lease falsely reported an expiry warning");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "core_override_audio_charge", timeoutTicks = 85)
    public static void HeldChargeTicksLayerAnAscendingNoteOnEachMetallicClick(GameTestHelper h) {
        var core = core(h, 6).core();
        var author = TestActors.creative(h.getLevel());
        author.setPos(worldCore(core).add(0, 0, 3));
        h.assertTrue(core.editCore(author, CoreOverrideSettings.CHARGE, 4, ""), "Could not configure a four-second charge");
        var operator = new Listener(h, "OverClickOp", worldCore(core).add(0, 0, 3));
        var witness = new Listener(h, "OverClickView", worldCore(core).add(2, 0, 3));
        var player = operator.player;
        h.onEachTick(player::doTick);
        h.runAfterDelay(4, () -> {
            var limb = core.getBlockPos().east();
            var point = SableBodyProbe.toWorld(h.getLevel(), limb.getCenter());
            player.setPos(point.add(0, -player.getEyeHeight(), 3));
            player.setYRot(180);
            player.setYHeadRot(180);
            player.setXRot(0);
            var tool = SableLife.OVERRIDE_TOOL.get().getDefaultInstance();
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            var hit = CommandWandItem.pickBlock(player, player.blockInteractionRange());
            h.assertTrue(hit.getBlockPos().equals(limb), "Charge clicks fixture did not hit the limb");
            var hitWorld = SableBodyProbe.toWorld(h.getLevel(), hit.getLocation());
            long started = h.getLevel().getGameTime();
            h.assertTrue(player.gameMode.useItem(player, h.getLevel(), tool, InteractionHand.MAIN_HAND).consumesAction()
                            && player.isUsingItem(), "Could not begin charging for the click test");
            h.runAfterDelay(19, () -> h.assertTrue(witness.heard(SoundEvents.IRON_TRAPDOOR_CLOSE).isEmpty()
                            && witness.heard(SoundEvents.NOTE_BLOCK_HARP.value()).isEmpty(),
                    "Charge audio played before one second"));
            h.runAfterDelay(61, () -> {
                h.assertTrue(player.isUsingItem() && CoreOverride.active(core) == null, "The four-second charge ended early");
                for (var listener : List.of(operator, witness)) {
                    var clicks = listener.packets(SoundEvents.IRON_TRAPDOOR_CLOSE);
                    h.assertTrue(clicks.stream().map(click -> click.gameTime() - started).toList().equals(List.of(20L, 40L, 60L)),
                            "Expected one charge click at ticks 20, 40 and 60, heard " + clicks);
                    var notes = listener.packets(SoundEvents.NOTE_BLOCK_HARP.value());
                    h.assertTrue(notes.size() == clicks.size(), "Expected one musical note for each charge click, heard " + notes);
                    float[] expectedVolumes = {.20F, .28F, .36F};
                    int[] expectedNotes = {6, 8, 10};
                    for (int index = 0; index < clicks.size(); index++) {
                        var click = clicks.get(index);
                        var packet = click.packet();
                        h.assertTrue(packet.getVolume() == .50F && packet.getPitch() == .75F && click.point().distanceTo(hitWorld) < .3,
                                "Charge click did not keep the configured pitch, volume, and strike origin");
                        var note = notes.get(index);
                        float expectedPitch = (float) Math.pow(2.0, (expectedNotes[index] - 12) / 12.0);
                        h.assertTrue(note.gameTime() == click.gameTime() && note.point().equals(click.point())
                                        && Math.abs(note.packet().getPitch() - expectedPitch) < .0001F
                                        && Math.abs(note.packet().getVolume() - expectedVolumes[index]) < .0001F,
                                "Charge note did not match the click's timing and origin or its expected pitch and gain at tick "
                                        + (click.gameTime() - started));
                    }
                    h.assertTrue(listener.heard(SoundEvents.NOTE_BLOCK_BIT.value()).isEmpty(), "Old charge notes still played");
                }
                player.releaseUsingItem();
                h.succeed();
            });
        });
    }

    private record Rig(HeartBlockEntity core, ServerSubLevel body) {}

    private static Rig core(GameTestHelper h, int seconds) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 22, 4));
        for (var floor : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(8, -1, 5))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var dormant = (HeartBlockEntity) level.getBlockEntity(pos);
        var author = TestActors.creative(level);
        author.setPos(pos.getCenter().add(0, 0, 3));
        h.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, "")
                        && dormant.editCore(author, CoreOverrideSettings.CHARGE, 1, "")
                        && dormant.editCore(author, CoreOverrideSettings.DURATION, seconds, ""), "Could not configure fixture core");
        var body = (ServerSubLevel) SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        h.assertTrue(core.activateForRespawn(), "Fixture core could not activate");
        LoadedCoreIndex.observe(core);
        return new Rig(core, body);
    }

    private static Vec3 worldCore(HeartBlockEntity core) {
        return SableBodyProbe.toWorld(core.getLevel(), core.getBlockPos().getCenter());
    }

    private static void bothAt(GameTestHelper h, Listener operator, Listener witness, SoundEvent sound, Vec3 point) {
        for (var listener : List.of(operator, witness)) {
            var heard = listener.heard(sound);
            h.assertTrue(heard.size() == 1 && heard.getFirst().distanceTo(point) < .3,
                    "Expected one " + sound.getLocation() + " at " + point + " but heard " + heard);
        }
    }

    private record HeardSound(long gameTime, ClientboundSoundPacket packet) {
        Vec3 point() { return new Vec3(packet.getX(), packet.getY(), packet.getZ()); }
    }

    private static final class Listener implements GameTestListener, AutoCloseable {
        final ServerPlayer player;
        private final EmbeddedChannel transport;
        private final List<HeardSound> sounds = new ArrayList<>();
        private boolean closed;

        Listener(GameTestHelper h, String name, Vec3 position) {
            var level = h.getLevel();
            var server = level.getServer();
            var profile = new GameProfile(UUID.randomUUID(), name);
            player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            var cookie = CommonListenerCookie.createInitial(profile, false);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.connection = new ServerGamePacketListenerImpl(server, connection, player, cookie) {
                @Override public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundSoundPacket sound) sounds.add(new HeardSound(level.getGameTime(), sound));
                }
            };
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setPos(position);
            h.testInfo.addListener(this);
        }

        List<Vec3> heard(SoundEvent event) {
            return packets(event).stream().map(HeardSound::point).toList();
        }

        List<HeardSound> packets(SoundEvent event) {
            return sounds.stream().filter(sound -> sound.packet().getSound().value().equals(event)).toList();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo retry, GameTestRunner runner) { close(); }
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }

        @Override public void close() {
            if (closed) return;
            closed = true;
            player.server.getPlayerList().remove(player);
            transport.finishAndReleaseAll();
        }
    }
}
