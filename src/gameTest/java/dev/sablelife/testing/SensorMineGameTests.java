package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.SurvivalLifeCorePolicy;
import dev.sablelife.heart.SurvivalTokens;
import dev.sablelife.module.EffectSelectionMenu;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.MarkOutline;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.MineItemPreviewPacket;
import dev.sablelife.module.MineSpread;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleAvailability;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.ParticleTravelPacket;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.sound.SoundTimeline;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("sablelife_surface_tests")
@PrefixGameTestTemplate(false)
public final class SensorMineGameTests {
    private static final String TRIGGER_CLICK = "minecraft:block.stone_pressure_plate.click_on";
    private static final String TRIGGER_EXPLOSION = "minecraft:entity.generic.explode";

    @GameTest(template = "combat", batch = "sensor_mine_trigger_defaults")
    public static void NewMineTriggerMixAndLegacySoundsSurviveRoundTrip(GameTestHelper h) {
        var fresh = new VirtualModule(VirtualModule.SENSOR_MINE);
        var trigger = ModuleFields.MINE_TRIGGER_SOUND;
        for (var module : List.of(fresh, VirtualModule.load(fresh.save()), ModulePreset.create(fresh.save()))) {
            var mix = module.soundTimeline(trigger);
            h.assertTrue(module.hasSoundTimeline(trigger) && mix.authored()
                            && mix.rows().stream().map(SoundTimeline.Row::sound).toList()
                            .equals(List.of(TRIGGER_CLICK, TRIGGER_EXPLOSION))
                            && mix.rows().stream().allMatch(row -> row.start() == 0 && row.enabled() && row.volume() > 0),
                    "The authored default mix did not retain both simultaneous trigger sounds");
        }

        var legacy = fresh.save();
        legacy.getCompound("SoundTimelines").remove(trigger);
        var earlier = VirtualModule.load(legacy);
        h.assertTrue(!earlier.hasSoundTimeline(trigger) && earlier.soundTimeline(trigger).rows().stream()
                        .map(SoundTimeline.Row::sound).toList().equals(List.of(TRIGGER_CLICK)),
                "An earlier mine with a single trigger click acquired a new sound");
        var legacySettings = legacy.getCompound("Settings");
        var customBell = "minecraft:block.note_block.bell";
        legacySettings.putString(trigger, customBell);
        h.assertTrue(VirtualModule.load(legacy).soundTimeline(trigger).rows().stream().map(SoundTimeline.Row::sound)
                        .toList().equals(List.of(customBell)),
                "An older mine lost its single custom sound");
        legacySettings.remove(trigger);
        h.assertTrue(!VirtualModule.load(legacy).hasSound(trigger) && !ModulePreset.create(legacy).hasSound(trigger),
                "An older mine without a saved trigger sound acquired a new mix");

        var custom = fresh.soundTimeline(trigger);
        custom.edit("clear", null, 0, "");
        fresh.soundTimeline(trigger, custom);
        for (var module : List.of(VirtualModule.load(fresh.save()), ModulePreset.create(fresh.save()))) {
            h.assertTrue(module.hasSoundTimeline(trigger) && !module.hasSound(trigger),
                    "An explicitly muted mine reacquired default audio");
        }
        h.assertTrue(custom.edit("add", null, 0, customBell)
                        && custom.edit("start", custom.rows().getFirst().id(), .25, ""),
                "Could not configure the custom sound");
        fresh.soundTimeline(trigger, custom);
        for (var module : List.of(VirtualModule.load(fresh.save()), ModulePreset.create(fresh.save()))) {
            h.assertTrue(module.soundTimeline(trigger).rows().equals(custom.rows()),
                    "The custom trigger mix was changed by saving or applying a preset");
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_mine_release_defaults")
    public static void NewMineDefaultsAndLegacyMissingFieldsSurviveRoundTrip(GameTestHelper h) {
        var fresh = new VirtualModule(VirtualModule.SENSOR_MINE);
        var release = ModuleFields.MINE_RELEASE_SOUND;
        var click = "minecraft:block.dispenser.fail";
        for (var module : List.of(fresh, VirtualModule.load(fresh.save()), ModulePreset.create(fresh.save()))) {
            h.assertTrue(module.value("mineDetectRadius") == .75 && module.value(ModuleFields.MINE_DEPLOY_MODE) == 1
                            && module.soundTimeline(release).rows().size() == 1
                            && module.soundTimeline(release).rows().getFirst().sound().equals(click),
                    "A new mine lost its smaller radius, arc deployment or dispenser sound");
        }
        h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(net.minecraft.resources.ResourceLocation.parse(click)),
                "Default release sound is absent from the game registry");

        var legacy = fresh.save();
        var settings = legacy.getCompound("Settings");
        settings.remove("mineDetectRadius");
        settings.remove(ModuleFields.MINE_DEPLOY_MODE);
        settings.remove(release);
        for (var module : List.of(VirtualModule.load(legacy), ModulePreset.create(legacy))) {
            h.assertTrue(module.value("mineDetectRadius") == 1.5 && module.value(ModuleFields.MINE_DEPLOY_MODE) == 0
                            && !module.hasSound(release), "Missing fields from an old mine changed its deployment");
        }

        configure(h, fresh, Map.of("mineDetectRadius", 2.25, ModuleFields.MINE_DEPLOY_MODE, 2));
        var timeline = fresh.soundTimeline(release);
        timeline.edit("clear", null, 0, "");
        fresh.soundTimeline(release, timeline);
        var restored = VirtualModule.load(fresh.save());
        h.assertTrue(restored.value("mineDetectRadius") == 2.25 && restored.value(ModuleFields.MINE_DEPLOY_MODE) == 2
                        && !restored.hasSound(release), "Explicit radius, deployment mode or mute did not persist");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_mine_release_audio")
    public static void DelayedDeploymentSendsOneReleaseSoundForTheWholeBatch(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorNewMine(h, f);
            var release = ModuleFields.MINE_RELEASE_SOUND;
            configure(h, mine, Map.of("mineSpread", 1, "mineLength", 5, "mineSpacing", 2, "mineArmDelay", 40));
            var level = h.getLevel();
            var listener = f.author();
            var packets = new ArrayList<ModuleNetworking.ModuleSound>();
            captureAudio(h, listener, packets::add);
            var runtime = f.core().modules().sensorMine();
            try {
                activate(h, f);
                for (int mode : new int[]{1, 2, 0}) {
                    configure(h, mine, Map.of(ModuleFields.MINE_DEPLOY_MODE, mode));
                    runtime.clear();
                    packets.clear();
                    f.power(true);
                    runtime.tick(f.core());
                    var sites = positions(f, mine);
                    h.assertTrue(sites.size() > 1, "Audio fixture did not deploy a batch");
                    if (mode == 0) {
                        h.assertTrue(packets.isEmpty() && !visuals(level, sites.getFirst()).isEmpty(),
                                "Direct deployment did not stay immediate and silent");
                        continue;
                    }
                    var origin = mode == 1 ? MineSpread.launchPoint(f.core(), mine) : sites.getFirst();
                    h.assertTrue(packets.size() == 1 && packets.getFirst().sound().equals(mine.text(release))
                                    && packets.getFirst().position().distanceToSqr(origin) < 1e-9,
                            "Delayed deployment did not emit one release sound at the correct origin");
                    h.assertTrue(visuals(level, sites.getFirst()).isEmpty(), "Release sound waited until the mine appeared");
                }
                h.succeed();
            } finally {
                f.power(false);
                runtime.clear();
                level.players().remove(listener);
            }
        });
    }

    private static void captureAudio(GameTestHelper h, ServerPlayer listener, Consumer<ModuleNetworking.ModuleSound> receive) {
        var level = h.getLevel();
        listener.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), listener,
                CommonListenerCookie.createInitial(listener.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {
                if (packet instanceof ClientboundCustomPayloadPacket data && data.payload() instanceof ModuleNetworking.ModuleSound sound
                        && !sound.stop()) receive.accept(sound);
            }
        };
        level.players().add(listener);
        h.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo retry, GameTestRunner runner) {
                level.players().remove(listener);
            }
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { level.players().remove(listener); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { level.players().remove(listener); }
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_blast_preview")
    public static void PreviewDrawsGameplayBlastRadiusAndLimitsRingsToTheAim(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineDetectRadius", 1.25, "blastRadius", 4.5,
                    "impactVisual", 1, "impactSpreadMode", 1, "impactSpreadRadius", 12,
                    ModuleFields.MINE_BLAST_PATTERN, 2));
            var player = f.author();
            var packets = new ArrayList<Packet<?>>();
            var transport = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(transport);
            player.connection = new ServerGamePacketListenerImpl(h.getLevel().getServer(), transport, player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) { packets.add(packet); }
            };
            try {
                negotiateMinePreview(player, transport, false);
                MarkingSessions.showPreview(player, f.core(), mine);
                var yellow = previewLayer(h, packets, MarkOutline.Kind.MARK);
                var markers = previewLayer(h, packets, MarkOutline.Kind.DETAIL);
                var red = previewLayer(h, packets, MarkOutline.Kind.VOLUME);
                h.assertTrue(yellow.color() == MarkOutline.MARK_COLOR && markers.endpoints().size() == 2,
                        "Point preview lost its yellow detection circle or landing marker");
                var landing = markers.endpoints().getFirst();
                assertRing(h, yellow.endpoints(), landing, 1.25, 24);
                h.assertTrue(red.color() == 0xFF3D46, "Gameplay blast radius must be red");
                assertRing(h, red.endpoints(), landing, 4.5, 16);
                h.assertTrue(previewItems(packets).isEmpty()
                                && packets.stream().noneMatch(packet -> packet instanceof ClientboundLevelParticlesPacket
                                || packet instanceof ClientboundCustomPayloadPacket payload
                                && (payload.payload() instanceof ModuleNetworking.ParticleVisual
                                || payload.payload() instanceof ParticleTravelPacket)),
                        "A client without the optional item channel should receive only the original visual outlines");

                negotiateMinePreview(player, transport, true);
                packets.clear();
                MarkingSessions.showPreview(player, f.core(), mine);
                var model = previewItem(h, packets);
                h.assertTrue(model.item() != null
                                && ItemStack.parseOptional(h.getLevel().registryAccess(), model.item()).is(Items.HEAVY_WEIGHTED_PRESSURE_PLATE)
                                && model.positions().size() == 1 && Math.abs(model.scale() - .7F) < 1e-6,
                        "New mines should preview a roughly 0.3-block-wide iron pressure plate");
                h.assertTrue(model.positions().getFirst().distanceToSqr(landing.add(0, .1675, 0)) < 1e-9,
                        "The increased-scale iron pressure plate did not retain its floor clearance");

                var legacy = mine.save();
                legacy.getCompound("Settings").remove("displaySize");
                h.assertTrue(VirtualModule.load(legacy).value("displaySize") == .35,
                        "A missing display size in an earlier mine should retain the former scale");
                legacy.getCompound("Settings").putDouble("displaySize", .35);
                h.assertTrue(VirtualModule.load(legacy).value("displaySize") == .35,
                        "An explicitly saved mine scale should be preserved");

                assertDensePreview(h, f, mine, packets);
            } finally {
                channel.finishAndReleaseAll();
            }
            h.succeed();
        });
    }

    private static void assertDensePreview(GameTestHelper h, Fixture f, VirtualModule mine, List<Packet<?>> packets) {
        configure(h, mine, Map.ofEntries(Map.entry("mineSpread", 2), Map.entry("mineLength", 8),
                Map.entry("mineWidth", 4), Map.entry("mineSpacing", 1), Map.entry("displaySize", .9),
                Map.entry("displayX", .25), Map.entry("displayY", .3), Map.entry("displayZ", -.125),
                Map.entry("displayRotX", 30), Map.entry("displayRotY", 45), Map.entry("displayRotZ", -20)));
        mine.projectileItem(new ItemStack(Items.GOLD_BLOCK), h.getLevel().registryAccess());
        var expectedRotation = new Quaternionf().rotationXYZ((float) Math.toRadians(30),
                (float) Math.toRadians(45), (float) Math.toRadians(-20));
        var sites = MineSpread.positions(h.getLevel(), f.core(), mine, mine.id().getLeastSignificantBits(), 32);
        h.assertTrue(sites.size() == 32, "Dense preview fixture lost ground sites");
        var eye = sites.getFirst().add(-2, 6, 2);
        for (var aimed : List.of(sites.getLast(), sites.getFirst())) {
            aimPreview(f.author(), eye, aimed);
            packets.clear();
            MarkingSessions.showPreview(f.author(), f.core(), mine);
            var yellow = previewLayer(h, packets, MarkOutline.Kind.MARK);
            var markers = previewLayer(h, packets, MarkOutline.Kind.DETAIL);
            var red = previewLayer(h, packets, MarkOutline.Kind.VOLUME);
            h.assertTrue(yellow.endpoints().size() == 8 && markers.endpoints().size() == 64,
                    "Dense preview lost its layout boundary or some landing markers");
            h.assertTrue(red.endpoints().size() == 96, "Dense preview needs three bounded 16-segment blast circles");
            var model = previewItem(h, packets);
            h.assertTrue(model.item() != null && model.module().equals(mine.id())
                            && model.dimension().equals(h.getLevel().dimension().location())
                            && ItemStack.parseOptional(h.getLevel().registryAccess(), model.item()).is(Items.GOLD_BLOCK)
                            && Math.abs(model.scale() - .9F) < 1e-6 && model.rotation().equals(expectedRotation, 1e-6F)
                            && model.positions().size() == 3,
                    "Dense preview did not retain the custom item, its transform, or the model cap");
            var found = new ArrayList<Vec3>();
            for (int start = 0; start < red.endpoints().size(); start += 32) {
                var ring = red.endpoints().subList(start, start + 32);
                var center = ring.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / ring.size());
                var site = sites.stream().min(Comparator.comparingDouble(center::distanceToSqr)).orElseThrow();
                h.assertTrue(center.subtract(site).horizontalDistanceSqr() < 1e-9 && !found.contains(site),
                        "A displayed circle did not correspond to a distinct landing site");
                h.assertTrue(model.positions().get(found.size()).distanceToSqr(site.add(.25, .38, -.125)) < 1e-9,
                        "An item preview did not correspond to its blast circle and configured offsets");
                assertRing(h, ring, site, 4.5, 16);
                found.add(site);
            }
            h.assertTrue(found.contains(aimed), "Moving the crosshair did not select the outlined landing site");
            assertPreviewCodecs(h, red, model);
        }
    }

    private static void assertPreviewCodecs(GameTestHelper h, MarkOutline red, MineItemPreviewPacket model) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            MarkOutline.CODEC.encode(buffer, red);
            h.assertTrue(MarkOutline.CODEC.decode(buffer).equals(red) && !buffer.isReadable(),
                    "Dense blast outline did not round trip within the existing packet limits");
            buffer.clear();
            var codec = ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC;
            codec.encode(buffer, new ClientboundCustomPayloadPacket(model));
            h.assertTrue(codec.decode(buffer).payload().equals(model) && !buffer.isReadable(),
                    "Dense item preview did not round trip through the registered gameplay codec");
            buffer.clear();
            var renewal = new MineItemPreviewPacket(model.dimension(), model.module(), null, model.scale(), model.rotation(), model.positions());
            MineItemPreviewPacket.CODEC.encode(buffer, renewal);
            h.assertTrue(MineItemPreviewPacket.CODEC.decode(buffer).equals(renewal) && !buffer.isReadable(),
                    "A model-free position renewal did not round trip");
            buffer.readerIndex(0);
            buffer.readResourceLocation();
            buffer.readUUID();
            buffer.skipBytes(5 * Float.BYTES);
            buffer.setByte(buffer.readerIndex(), MineItemPreviewPacket.MAX_POSITIONS + 1);
            buffer.readerIndex(0);
            try {
                MineItemPreviewPacket.CODEC.decode(buffer);
                h.fail("Mine item preview decoder accepted four positions");
            } catch (DecoderException expected) {
                h.assertTrue(expected.getMessage().contains("point count"), "Wrong rejection for too many preview items");
            }
        } finally {
            buffer.release();
        }
    }

    private static void negotiateMinePreview(ServerPlayer player, Connection transport, boolean modern) {
        var outline = MarkOutline.TYPE.id();
        var model = MineItemPreviewPacket.TYPE.id();
        var channels = new HashMap<>(Map.of(outline, new NetworkChannel(outline, "50")));
        if (modern) channels.put(model, new NetworkChannel(model, "50"));
        ChannelAttributes.setPayloadSetup(transport, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
        if (NetworkRegistry.hasChannel(player.connection, model) != modern) {
            throw new IllegalStateException("Fixture did not negotiate the intended optional mine preview payload");
        }
    }

    private static List<MineItemPreviewPacket> previewItems(List<Packet<?>> packets) {
        return packets.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                .map(ClientboundCustomPayloadPacket.class::cast).map(ClientboundCustomPayloadPacket::payload)
                .filter(MineItemPreviewPacket.class::isInstance).map(MineItemPreviewPacket.class::cast).toList();
    }

    private static MineItemPreviewPacket previewItem(GameTestHelper h, List<Packet<?>> packets) {
        var items = previewItems(packets);
        h.assertTrue(items.size() == 1, "Expected one item model packet alongside the mine outlines");
        return items.getFirst();
    }

    private static MarkOutline previewLayer(GameTestHelper h, List<Packet<?>> packets, MarkOutline.Kind kind) {
        var outlines = packets.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                .map(ClientboundCustomPayloadPacket.class::cast).map(ClientboundCustomPayloadPacket::payload)
                .filter(MarkOutline.class::isInstance).map(MarkOutline.class::cast)
                .filter(outline -> outline.kind() == kind).toList();
        h.assertTrue(outlines.size() == 1, "Expected one outline packet for " + kind);
        return outlines.getFirst();
    }

    private static void assertRing(GameTestHelper h, List<Vec3> endpoints, Vec3 center, double radius, int segments) {
        h.assertTrue(endpoints.size() == segments * 2 && endpoints.stream().allMatch(endpoint ->
                        Math.abs(endpoint.subtract(center).horizontalDistance() - radius) < 1e-5),
                "Wrong preview circle radius or segment count for " + center);
    }

    private static void aimPreview(ServerPlayer player, Vec3 eye, Vec3 target) {
        var look = target.subtract(eye);
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        player.setXRot((float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
    }

    @GameTest(template = "combat", batch = "sensor_mine_point_native", timeoutTicks = 100)
    public static void PointDeploymentArmsFiltersHitsOnceAndPulses(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineArmDelay", 12, "mineDetectRadius", 1, "mineLifetime", 80,
                    "target", 1, "blastRadius", 2, "blastDamage", 4, "minePulse", 8, "sensorPower", 7));
            h.assertTrue(f.core().relations().excludeMob("minecraft:pig"), "Could not set fixture's real mob whitelist");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var point = positions(f, mine).getFirst();
                var protectedMob = mob(h, EntityType.PIG, point);
                var target = mob(h, EntityType.COW, point);
                float targetStart = target.getHealth();
                float protectedStart = protectedMob.getHealth();
                h.runAfterDelay(5, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(target.getHealth() == targetStart && f.pulse() == 0,
                            "The sensor fired before arming or on the deployment pulse");
                    target.setPos(point.add(0, 0, 8));
                });
                h.runAfterDelay(16, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(protectedMob.getHealth() == protectedStart && f.pulse() == 0,
                            "An excluded mob triggered the armed mine or received damage");
                    target.setPos(point);
                    h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                        h.assertTrue(target.getHealth() == targetStart - 4 && protectedMob.getHealth() == protectedStart,
                                "Real trigger did not affect the eligible mob exactly once while preserving the whitelist");
                        h.assertTrue(f.pulse() == 7, "Detonation did not publish the configured pulse strength");
                        h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(point.add(0, -.2, 0))).is(Blocks.STONE),
                                "Default deployment damaged the supporting terrain");
                    }).thenIdle(10).thenExecute(() -> {
                        expectCount(h, f, 0);
                        h.assertTrue(target.getHealth() == targetStart - 4 && f.pulse() == 0,
                                "The spent mine damaged again or left its output latched");
                        target.discard();
                        protectedMob.discard();
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_rectangle_native", timeoutTicks = 80)
    public static void SixByFourGridPlacesSixStableWorldPoints(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 2, "mineLength", 6, "mineWidth", 4,
                    "mineSpacing", 2, "mineArmDelay", 80, "mineLifetime", 100));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 6)).thenExecute(() -> {
                f.power(false);
                var cast = positions(f, mine);
                h.assertTrue(cast.stream().distinct().count() == 6, "Grid generated duplicate positions");
                for (var p : cast) {
                    var nearest = cast.stream().filter(other -> !other.equals(p)).mapToDouble(p::distanceTo).min().orElseThrow();
                    h.assertTrue(Math.abs(nearest - 2) < .06 && Math.abs(p.y - f.floorHeight()) < .2,
                            "Spacing or world terrain projection changed at " + p + ": nearest=" + nearest);
                    var visuals = visuals(h.getLevel(), p);
                    h.assertTrue(visuals.size() == 1 && !visuals.getFirst().shouldBeSaved()
                                    && visuals.getFirst().getSlot(0).get().is(Items.HEAVY_WEIGHTED_PRESSURE_PLATE),
                            "One unsaved native pressure-plate visual did not accompany each deployed mine");
                }
                var pose = f.body().logicalPose();
                RigidBodyHandle.of(f.body()).teleport(new Vector3d(pose.position()).add(0, 4, 0), new Quaterniond().rotationY(.8));
                h.runAfterDelay(6, () -> {
                    h.assertTrue(positions(f, mine).equals(cast), "An already-deployed grid followed the rotated core or vanished on signal loss");
                    var world = f.core().saveWithoutMetadata(h.getLevel().registryAccess());
                    var copiedCore = new HeartBlockEntity(f.core().getBlockPos(), f.core().getBlockState());
                    copiedCore.loadWithComponents(world, h.getLevel().registryAccess());
                    var storedMine = copiedCore.modules().find(mine.id());
                    h.assertTrue(storedMine != null && storedMine.value("mineSpread") == 2 && storedMine.value("mineSpacing") == 2
                                    && storedMine.anchors().equals(mine.anchors()) && copiedCore.modules().sensorMine().count() == 0,
                            "World saved live mines or lost the selected spread and honest mark");
                    f.core().wireless().master(false);
                    h.runAfterDelay(3, () -> {
                        expectCount(h, f, 0);
                        h.assertTrue(f.pulse() == 0 && cast.stream().allMatch(point -> visuals(h.getLevel(), point).isEmpty()),
                                "Core master stop retained a detonation pulse or native visual entity");
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_line_rotation", timeoutTicks = 80)
    public static void LineAngleRotatesAroundCenterAndSurvivesSave(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 1, "mineLength", 6, "mineSpacing", 2, "mineArmDelay", 60));
            var legacyTag = mine.save();
            legacyTag.getCompound("Settings").remove(ModuleFields.MINE_LINE_ANGLE);
            var legacy = VirtualModule.load(legacyTag);
            h.assertTrue(legacy.value(ModuleFields.MINE_LINE_ANGLE) == 0, "Old Sensor Mine without rotation did not load as 0 degrees");

            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            setLineAngle(h, f, menu, mine, -180);
            h.assertTrue(mine.value(ModuleFields.MINE_LINE_ANGLE) == -180, "Minimum angle did not reach the module");
            setLineAngle(h, f, menu, mine, 180.5);
            h.assertTrue(mine.value(ModuleFields.MINE_LINE_ANGLE) == 180, "Out-of-range angle was not bounded");
            setLineAngle(h, f, menu, mine, 90);
            var reloaded = VirtualModule.load(mine.save());
            h.assertTrue(reloaded.value(ModuleFields.MINE_LINE_ANGLE) == 90 && reloaded.anchors().equals(mine.anchors()),
                    "Line rotation or its marked face was lost on reload");

            activate(h, f);
            var baseline = MineSpread.positions(h.getLevel(), f.core(), legacy, 0L, MineSpread.MAX_BATCH);
            h.assertTrue(baseline.size() == 3, "Legacy line did not produce three evenly spaced positions");
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 3)).thenExecute(() -> {
                var rotated = positions(f, mine);
                var before = baseline.getLast().subtract(baseline.getFirst());
                var after = rotated.getLast().subtract(rotated.getFirst());
                h.assertTrue(Math.abs(before.normalize().dot(after.normalize())) < .05
                                && Math.abs(before.length() - after.length()) < .05,
                        "The 90-degree line did not rotate perpendicular while preserving spacing");
                h.assertTrue(baseline.get(1).distanceTo(rotated.get(1)) < .3, "Line rotation moved the deployment center");
                f.power(false);
                h.succeed();
            });
        });
    }

    private static void setLineAngle(GameTestHelper h, Fixture f, HeartDashboardMenu menu, VirtualModule mine, double angle) {
        var request = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", ModuleFields.MINE_LINE_ANGLE, angle, "");
        h.assertTrue(action(menu, f.author(), request), "Line rotation could not be saved through the dashboard");
    }

    @GameTest(template = "combat", batch = "sensor_mine_target_feet", timeoutTicks = 90)
    public static void ArcTossCommitsNearestEligibleTargetsFeet(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("target", 1, "mineArmDelay", 50, "startDistance", 32,
                    ModuleFields.MINE_DEPLOY_MODE, 1, ModuleFields.MINE_DEPLOY_TIME, 16));
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            var release = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", "releasePosition", 1, "");
            h.assertTrue(action(menu, f.author(), release), "Dashboard could not select Target feet release");
            var range = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", "castTargetRange", 16, "");
            h.assertTrue(action(menu, f.author(), range), "Dashboard could not set the Target feet search range");
            var saved = mine.save();
            var restored = VirtualModule.load(saved);
            h.assertTrue(restored.value("releasePosition") == 1 && restored.value("castTargetRange") == 16
                            && restored.anchors().equals(mine.anchors()),
                    "Saving Target feet release lost the release mode, search range, or launch mark");
            var settings = saved.getCompound("Settings");
            settings.remove("releasePosition");
            settings.remove("castTargetRange");
            h.assertTrue(VirtualModule.load(saved).value("releasePosition") == 0,
                    "Old Sensor Mine without release settings changed its origin");

            h.assertTrue(f.core().relations().excludeMob("minecraft:pig"), "Could not configure a closer excluded target");
            var mark = mine.anchors().getFirst().world(f.core(), false);
            var ground = new Vec3(mark.x, f.floorHeight(), mark.z);
            var picked = mob(h, EntityType.COW, ground.add(4.25, 1.25, 2));
            var farther = mob(h, EntityType.COW, ground.add(8, 0, -2));
            var excluded = mob(h, EntityType.PIG, ground.add(2.5, 0, -.75));
            var selectedFeet = picked.position();
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var landing = positions(f, mine).getFirst();
                h.assertTrue(landing.subtract(selectedFeet).horizontalDistance() < .01
                                && Math.abs(landing.y - f.floorHeight()) < .1 && visuals(h.getLevel(), landing).isEmpty(),
                        "Arc did not reserve loaded ground below the nearest eligible target");
                picked.setPos(ground.add(1.5, 0, 5));
                h.runAfterDelay(20, () -> {
                    h.assertTrue(positions(f, mine).equals(List.of(landing)) && visuals(h.getLevel(), landing).size() == 1,
                            "Arc followed a moving target or never landed at the chosen site");
                    picked.discard();
                    farther.discard();
                    excluded.discard();
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_target_ground", timeoutTicks = 90)
    public static void TargetFeetSkipsOutOfRangeAndBlockedGround(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            h.assertTrue(MineSpread.positions(h.getLevel(), f.core(), mine, 0, 1).size() == 1,
                    "Fixture needs a usable marked point to detect an unwanted fallback");
            configure(h, mine, Map.of("releasePosition", 1, "castTargetRange", 6, "target", 1, "mineArmDelay", 60));
            var mark = mine.anchors().getFirst().world(f.core(), false);
            var ground = new Vec3(mark.x, f.floorHeight(), mark.z);
            var target = mob(h, EntityType.COW, ground.add(10, 0, 0));
            var blockedFeet = ground.add(3.25, .25, 2);
            var obstruction = BlockPos.containing(blockedFeet);
            activate(h, f);
            f.power(true);
            h.runAfterDelay(5, () -> {
                expectCount(h, f, 0);
                h.assertTrue(f.pulse() == 0, "Out-of-range target pulsed the mine");
                f.power(false);
                target.setPos(blockedFeet);
                h.getLevel().setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
            });
            h.runAfterDelay(9, () -> f.power(true));
            h.runAfterDelay(14, () -> {
                expectCount(h, f, 0);
                h.assertTrue(f.pulse() == 0, "Blocked ground pulsed the mine");
                f.power(false);
                h.getLevel().removeBlock(obstruction, false);
            });
            h.runAfterDelay(18, () -> {
                expectCount(h, f, 0);
                f.power(true);
            });
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                h.assertTrue(positions(f, mine).getFirst().subtract(blockedFeet).horizontalDistance() < .01,
                        "Valid target feet did not become a landing point on the next trigger");
                target.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_move_target", timeoutTicks = 70)
    public static void TargetFeetReleaseInheritsMoveSetSelection(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("releasePosition", 1, "castTargetRange", 16, "target", 1, "mineArmDelay", 60));
            var mark = mine.anchors().getFirst().world(f.core(), false);
            var ground = new Vec3(mark.x, f.floorHeight(), mark.z);
            var selected = mob(h, EntityType.COW, ground.add(7, 0, 0));
            var closer = mob(h, EntityType.COW, ground.add(-3.25, 0, 0));
            var table = f.core().modules().add("move_set");
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            move(h, f, menu, table, "add", 0, "");
            move(h, f, menu, table, "action_add", 0, "0|" + mine.id());
            move(h, f, menu, table, "dispatchFront", 3, "0");
            move(h, f, menu, table, "dispatchCone", 60, "0");
            move(h, f, menu, table, "target", 1, "0");
            move(h, f, menu, table, "inheritMoveTarget", 1, "0");
            activate(h, f);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                h.assertTrue(selected.getUUID().equals(f.core().modules().moveTarget(mine.id()))
                                && positions(f, mine).getFirst().subtract(selected.position()).horizontalDistance() < .01,
                        "Mine did not take the farther target selected by its Move Set");
                selected.discard();
                closer.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_survival_origin", timeoutTicks = 70)
    public static void SurvivalMineDashboardRejectsTargetFeetAndMaintainsMarkedRelease(GameTestHelper h) {
        var f = fixture(h, true);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            var release = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", "releasePosition", 1, "");
            h.assertTrue(!action(menu, f.author(), release) && mine.value("releasePosition") == 0,
                    "Survival Heart Core accepted Target feet release by editing the dashboard");
            h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND)), "Could not fuel the Survival core");
            var ground = MineSpread.positions(h.getLevel(), f.core(), mine, 0, 1).getFirst();
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                h.assertTrue(positions(f, mine).getFirst().distanceTo(ground) < .3,
                        "Survival Sensor Mine did not place at its marked origin");
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_ring_fill", timeoutTicks = 80)
    public static void FilledRingCastsInsideWithDensityAndLegacyRingKeepsItsEdge(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            double radius = 3;
            int requestedMines = 10;
            configure(h, mine, Map.of("mineSpread", 3, "mineRingRadius", radius, "mineSpacing", 2, "mineArmDelay", 60));
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            var fill = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", ModuleFields.MINE_RING_FILL, 1, "");
            h.assertTrue(action(menu, f.author(), fill), "Dashboard could not select filled Ring mode");
            var density = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", ModuleFields.MINE_DENSITY, requestedMines, "");
            h.assertTrue(action(menu, f.author(), density), "Dashboard could not set the ring density");

            var saved = mine.save();
            var reloaded = VirtualModule.load(saved);
            h.assertTrue(reloaded.value(ModuleFields.MINE_RING_FILL) == 1 && reloaded.value(ModuleFields.MINE_DENSITY) == requestedMines,
                    "Saved Ring settings lost filled mode or density");
            var legacyTag = saved.copy();
            legacyTag.getCompound("Settings").remove(ModuleFields.MINE_RING_FILL);
            legacyTag.getCompound("Settings").remove(ModuleFields.MINE_DENSITY);
            var legacy = VirtualModule.load(legacyTag);
            h.assertTrue(legacy.value(ModuleFields.MINE_RING_FILL) == 0, "Old Ring settings must stay on the edge");

            var level = h.getLevel();
            activate(h, f);
            configure(h, reloaded, Map.of(ModuleFields.MINE_DENSITY, 1));
            var center = MineSpread.positions(level, f.core(), reloaded, 1, MineSpread.MAX_BATCH).getFirst();
            var edge = MineSpread.positions(level, f.core(), legacy, 1, MineSpread.MAX_BATCH);
            h.assertTrue(edge.size() == 9 && edge.stream().allMatch(point -> Math.abs(point.subtract(center).horizontalDistance() - radius) < .01),
                    "An old edge-only Ring changed spacing, position or count");

            var filled = MineSpread.positions(level, f.core(), mine, 1, MineSpread.MAX_BATCH);
            h.assertTrue(filled.size() == requestedMines && filled.stream().distinct().count() == requestedMines
                            && filled.equals(MineSpread.positions(level, f.core(), mine, 2, MineSpread.MAX_BATCH)),
                    "Uniform filled Ring must generate one stable, distinct site per requested mine");
            h.assertTrue(filled.stream().allMatch(point -> point.subtract(center).horizontalDistance() < radius)
                            && filled.stream().anyMatch(point -> point.subtract(center).horizontalDistance() < radius / 2),
                    "Uniform Ring placed mines on the edge or outside, or left its center empty");
            h.assertTrue(MineSpread.positions(level, f.core(), mine, 1, 4).size() == 4,
                    "Density must obey the available core slots");

            configure(h, reloaded, Map.of(ModuleFields.MINE_DENSITY, requestedMines, "mineDistribution", 1));
            var random = MineSpread.positions(level, f.core(), reloaded, 3, MineSpread.MAX_BATCH);
            h.assertTrue(random.size() == requestedMines && random.stream().allMatch(point -> point.subtract(center).horizontalDistance() < radius)
                            && !random.equals(MineSpread.positions(level, f.core(), reloaded, 4, MineSpread.MAX_BATCH)),
                    "Random filled Ring must honor density and stay inside the radius while varying by seed");

            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, requestedMines)).thenExecute(() -> {
                var deployed = positions(f, mine);
                for (int i = 0; i < filled.size(); i++) {
                    h.assertTrue(deployed.get(i).distanceTo(filled.get(i)) < .3,
                            "Actual Ring deployment diverged from its uniform planned sites");
                }
                f.power(false);
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_timer", timeoutTicks = 105)
    public static void TimedMineCountsFromLandingAndUsesDeployedSettings(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            String key = ModuleFields.MINE_DETONATE_ON_EXPIRY;
            var legacy = mine.save();
            legacy.getCompound("Settings").remove(key);
            h.assertTrue(mine.value(key) == 0 && VirtualModule.load(legacy).value(key) == 0, "Unexpected timer default");
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            var edit = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", key, 1, "");
            h.assertTrue(action(menu, f.author(), edit) && VirtualModule.load(mine.save()).value(key) == 1,
                    "Timer did not survive editor packet and save");
            configure(h, mine, Map.of("mineDeployMode", 1, "mineDeployTime", 16, "mineLifetime", 20,
                    "mineArmDelay", 35, "minePulse", 6, "blastDamage", 0));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                mine.edit(key, 0, "");
                h.runAfterDelay(32, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(f.pulse() == 0, "Flight counted toward mine lifetime");
                });
                h.runAfterDelay(37, () -> {
                    expectCount(h, f, 0);
                    h.assertTrue(f.pulse() > 0, "Expiry did not trigger without a target during arming");
                });
                h.runAfterDelay(45, () -> {
                    expectCount(h, f, 0);
                    h.assertTrue(f.pulse() == 0, "Expired mine repeated its pulse");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_timer_early", timeoutTicks = 85)
    public static void EarlyTriggerConsumesTimedMine(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of(ModuleFields.MINE_DETONATE_ON_EXPIRY, 1, "mineLifetime", 20,
                    "mineArmDelay", 2, "minePulse", 5, "blastDamage", 0));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                var target = mob(h, EntityType.COW, positions(f, mine).getFirst());
                h.runAfterDelay(5, () -> {
                    expectCount(h, f, 0);
                    h.assertTrue(f.pulse() > 0, "Proximity trigger blocked by timer");
                    target.discard();
                });
                h.runAfterDelay(21, () -> {
                    h.assertTrue(f.pulse() == 0, "Proximity trigger was repeated at expiry");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_expiry_cleanup", timeoutTicks = 100)
    public static void ExpiryDoesNotDetonateOrRecirculateHeldTrigger(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineArmDelay", 35, "mineLifetime", 20, "blastDamage", 5));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                var target = mob(h, EntityType.COW, positions(f, mine).getFirst());
                float health = target.getHealth();
                h.runAfterDelay(27, () -> {
                    expectCount(h, f, 0);
                    h.assertTrue(target.getHealth() == health && f.pulse() == 0,
                            "An unarmed expired mine detonated or repeated with the original held signal");
                    target.discard();
                    f.power(false);
                    h.runAfterDelay(3, () -> {
                        f.power(true);
                        h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                            h.assertTrue(f.core().resetForCreative(f.author()), "Could not manually release the real core");
                            expectCount(h, f, 0);
                            h.assertTrue(f.pulse() == 0, "Releasing life retained the pulse");
                            h.succeed();
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_move_set", timeoutTicks = 70)
    public static void OverlappingScriptActionsDeployOnceEach(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineArmDelay", 80, "mineLifetime", 100));
            var table = f.core().modules().add("move_set");
            configure(h, table, Map.of("ignoreConditions", 1));
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            move(h, f, menu, table, "add", 0, "");
            move(h, f, menu, table, "action_add", 0, "0|" + mine.id());
            move(h, f, menu, table, "action_start", .2, "0|0");
            move(h, f, menu, table, "action_duration", .4, "0|0");
            move(h, f, menu, table, "action_add", 0, "0|" + mine.id());
            move(h, f, menu, table, "action_start", .4, "0|1");
            move(h, f, menu, table, "action_duration", .4, "0|1");
            move(h, f, menu, table, "dispatchCooldown", 1000, "0");
            h.assertTrue(mine.value("trigger") == 4, "Move Set did not take control of the author-selected Sensor Mine");
            activate(h, f);
            h.runAfterDelay(2, () -> expectCount(h, f, 0));
            h.runAfterDelay(6, () -> expectCount(h, f, 1));
            h.runAfterDelay(11, () -> expectCount(h, f, 2));
            h.runAfterDelay(20, () -> {
                expectCount(h, f, 2);
                h.assertTrue(f.pulse() == 0, "Arming the script announced a detonation before any target");
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_surface_overlap", timeoutTicks = 100)
    public static void LinkedSurfaceImpactSharesDamageClockAcrossSimultaneousMines(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 1, "mineLength", 4, "mineSpacing", 2,
                    "mineArmDelay", 0, "mineDetectRadius", .35, "blastDamage", 0, "mineLifetime", 80));
            var field = f.core().modules().add("surface_field");
            configure(h, field, Map.of("fieldRadius", 3, "damage", 1, "hitInterval", 5,
                    "fieldDuration", 40, "density", 0));
            var link = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", "impactArea", 2, "");
            h.assertTrue(action(new HeartDashboardMenu(1, f.author().getInventory(), f.core()), f.author(), link)
                            && field.id().equals(VirtualModule.load(mine.save()).impactFieldId())
                            && ModulePreset.create(mine.save()).impactFieldId() == null,
                    "Sensor Mine's Surface Field reference could not be selected, saved or safely removed from a preset");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 2)).thenExecute(() -> {
                f.power(false);
                var points = positions(f, mine);
                var first = mob(h, EntityType.COW, points.getFirst());
                var second = mob(h, EntityType.COW, points.getLast());
                var shared = mob(h, EntityType.COW, points.getFirst().lerp(points.getLast(), .5));
                float health = shared.getHealth();
                h.startSequence().thenWaitUntil(() -> {
                    expectCount(h, f, 0);
                    h.assertTrue(f.core().modules().surfaceFields.count() == 2 && shared.getHealth() < health,
                            "Both real mine impacts did not leave two overlapping fields on the ground");
                }).thenExecute(() -> h.assertTrue(shared.getHealth() == health - 1,
                        "Overlapping fields damaged the same target twice in one shared hit interval"))
                        .thenWaitUntil(() -> h.assertTrue(shared.getHealth() < health - 1, "Periodic field damage did not resume"))
                        .thenExecute(() -> {
                            h.assertTrue(shared.getHealth() == health - 2, "Overlapping fields did not reuse the same clock on the next hit");
                            first.discard();
                            second.discard();
                            shared.discard();
                            h.succeed();
                        });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_survival_budget", timeoutTicks = 90)
    public static void SurvivalChargesAcceptedBatchOnceAndUnaffordableEdgeCreatesNothing(GameTestHelper h) {
        var f = fixture(h, true);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 2, "mineLength", 6, "mineWidth", 4, "mineSpacing", 2,
                    "mineLifetime", 200, "mineArmDelay", 20, "mineDetectRadius", 1, "blastRadius", 2, "blastDamage", 3));
            h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND, 2)),
                    "Survival fixture could not deposit actual Energy fuel");
            activate(h, f);
            var estimate = new CompoundTag();
            SurvivalTokens.writeEstimate(f.core(), mine, estimate);
            long cost = estimate.getLong("TokenEstimate") * 6;
            h.assertTrue(cost > 0 && f.core().survivalTokenBalance() > cost
                            && f.core().spendAttackTokens(f.core().survivalTokenBalance() - (cost - 1)),
                    "Fixture could not establish a balance one Energy short of the whole batch");
            f.power(true);
            h.runAfterDelay(4, () -> {
                expectCount(h, f, 0);
                h.assertTrue(f.core().survivalTokenBalance() == cost - 1, "An unaffordable deployment charged a partial batch");
                f.power(false);
                h.runAfterDelay(3, () -> {
                    h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND)), "Refuel of active Survival core failed");
                    long balance = f.core().survivalTokenBalance();
                    f.power(true);
                    h.startSequence().thenWaitUntil(() -> expectCount(h, f, 6)).thenExecute(() -> {
                        h.assertTrue(f.core().survivalTokenBalance() == balance - cost,
                                "Successful six-point deployment did not charge exactly the accepted batch");
                        h.runAfterDelay(6, () -> {
                            expectCount(h, f, 6);
                            h.assertTrue(f.core().survivalTokenBalance() == balance - cost,
                                    "Steady trigger charged or deployed the same Survival batch again");
                            assertPaidMineSnapshot(h, f, mine);
                        });
                    });
                });
            });
        });
    }

    private static void assertPaidMineSnapshot(GameTestHelper h, Fixture f, VirtualModule mine) {
        var exposed = positions(f, mine).stream().max(Comparator.comparingDouble(point -> point.x)).orElseThrow();
        var probe = mob(h, EntityType.COW, exposed.add(3, 0, 0));
        float health = probe.getHealth();
        // Emulate an authoritative config change while the already-paid batch remains active.
        configure(h, mine, Map.of("mineDetectRadius", 4, "blastDamage", 9));
        h.runAfterDelay(20, () -> {
            expectCount(h, f, 6);
            h.assertTrue(probe.getHealth() == health && f.pulse() == 0, "Live settings enlarged the paid batch's detection range");
            probe.setPos(exposed);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 5)).thenExecute(() -> {
                h.assertTrue(probe.getHealth() == health - 3, "Live settings increased an already-paid mine's damage");
                probe.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_survival_config", timeoutTicks = 55)
    public static void SurvivalMineServerSwitchesAndEnergyMultiplier(GameTestHelper h) {
        var f = fixture(h, true);
        h.runAfterDelay(4, () -> {
            var spec = SableLifeServerConfig.SPEC.getValues();
            var availability = (ModConfigSpec.BooleanValue) spec.get(List.of("modules", "survivalHeartCore", VirtualModule.SENSOR_MINE));
            var multiplier = (ModConfigSpec.IntValue) spec.get(List.of("survivalTokens", "moduleMultipliers", VirtualModule.SENSOR_MINE));
            var terrain = (ModConfigSpec.BooleanValue) spec.get("allowSurvivalHeartCoreTerrainBreaking");
            boolean wasAvailable = availability.get(), couldBreakTerrain = terrain.get();
            int previousMultiplier = multiplier.get();
            try {
                availability.set(true);
                multiplier.set(1);
                var mine = authorNewMine(h, f);
                var estimate = new CompoundTag();
                SurvivalTokens.writeEstimate(f.core(), mine, estimate);
                h.assertTrue(estimate.getLong("TokenEstimate") == 21, "Default mine did not estimate 21 Energy per mine");

                availability.set(false);
                var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
                var add = new ModuleNetworking.Action(1, f.core().modules().revision(), new UUID(0, 0),
                        "add", VirtualModule.SENSOR_MINE, 0, "");
                h.assertTrue(!ModuleAvailability.enabled(f.core(), mine) && !action(menu, f.author(), add),
                        "Survival module switch still permitted mine authoring");
                availability.set(true);
                terrain.set(false);
                multiplier.set(2);
                h.assertTrue(!SurvivalLifeCorePolicy.allowsTerrainBreaking(f.core()) && ModuleAvailability.enabled(f.core(), mine),
                        "Terrain switch disabled the mine instead of its terrain damage");

                h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND)), "Could not refuel the test core");
                activate(h, f);
                long balance = f.core().survivalTokenBalance();
                f.power(true);
                f.core().modules().tick(f.core());
                expectCount(h, f, 1);
                h.assertTrue(f.core().survivalTokenBalance() == balance - 41, "Live deployment did not use the doubled Energy multiplier");
                f.core().forceDeath();
                h.succeed();
            } finally {
                availability.set(wasAvailable);
                multiplier.set(previousMultiplier);
                terrain.set(couldBreakTerrain);
            }
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_arc_deployment", timeoutTicks = 105)
    public static void ArcLandsBeforeArmingAndPushesWithoutDamage(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineDeployMode", 1, "mineDeployTime", 24, "mineArmDelay", 8,
                    "mineLifetime", 20, "mineDetectRadius", 2, "mineKnockback", 1.25, "blastDamage", 0));
            var stage = VirtualModule.particleStage(ModuleFields.MINE_ARC_TRAIL_PARTICLES);
            var trail = EffectSelectionMenu.movement(2, f.author().getInventory(), f.core(), mine, stage);
            h.assertTrue(trail.action(f.author(), mine.movementParticles(stage).id(), "add", 0, "minecraft:smoke")
                            && VirtualModule.load(mine.save()).movementParticles(stage).particles().contains("minecraft:smoke"),
                    "Arc trail selection could not be saved through the particle editor");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                var point = positions(f, mine).getFirst();
                var launch = MineSpread.launchPoint(f.core(), mine);
                h.assertTrue(launch != null && !visuals(h.getLevel(), launch).isEmpty(), "Arc did not launch the mine model from the mark");
                h.assertTrue(visuals(h.getLevel(), point).isEmpty(), "Arc placed a mine model at the destination before flight");
                f.power(false);
                var pose = f.body().logicalPose();
                RigidBodyHandle.of(f.body()).teleport(new Vector3d(pose.position()).add(0, 1, 0), new Quaterniond().rotationY(.5));
                var target = mob(h, EntityType.COW, point.add(.8, 0, 0));
                float health = target.getHealth();
                h.runAfterDelay(13, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(visuals(h.getLevel(), point).isEmpty() && f.pulse() == 0
                                    && target.getDeltaMovement().horizontalDistanceSqr() < .01,
                            "A mine in flight appeared, pushed a target, or pulsed before landing");
                });
                h.runAfterDelay(25, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(positions(f, mine).equals(List.of(point)) && visuals(h.getLevel(), point).size() == 1 && f.pulse() == 0,
                            "Arc did not land, or used deployment time as part of arming or lifetime");
                    h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                        h.assertTrue(target.getHealth() == health && target.getDeltaMovement().x > .2 && f.pulse() > 0,
                                "Armed mine did not push the eligible target away at zero damage");
                        target.discard();
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_effect_deployment", timeoutTicks = 100)
    public static void EffectDefersPlacementRechecksSupportAndPreservesSettings(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("mineSpread", 1, "mineLength", 4, "mineSpacing", 2,
                    "mineArmDelay", 60, "mineLifetime", 50));
            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            for (var entry : Map.of(ModuleFields.MINE_DEPLOY_MODE, 2, ModuleFields.MINE_DEPLOY_TIME, 12).entrySet()) {
                var edit = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", entry.getKey(), entry.getValue(), "");
                h.assertTrue(action(menu, f.author(), edit), "Could not configure mine effect deployment through the dashboard");
            }
            var stage = VirtualModule.particleStage(ModuleFields.MINE_DEPLOY_PARTICLES);
            var particles = EffectSelectionMenu.movement(2, f.author().getInventory(), f.core(), mine, stage);
            var selection = mine.movementParticles(stage);
            h.assertTrue(particles.action(f.author(), selection.id(), "add", 0, "minecraft:flame"),
                    "Could not edit the deployment particle selection");
            var saved = VirtualModule.load(mine.save());
            h.assertTrue(saved.value(ModuleFields.MINE_DEPLOY_MODE) == 2 && saved.value(ModuleFields.MINE_DEPLOY_TIME) == 12
                            && saved.movementParticles(stage).particles().contains("minecraft:flame"),
                    "Effect configuration did not survive save and load");

            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 2)).thenExecute(() -> {
                var planned = positions(f, mine);
                var cancelled = planned.getFirst();
                var valid = planned.getLast();
                h.getLevel().setBlockAndUpdate(BlockPos.containing(cancelled.add(0, -.2, 0)), Blocks.AIR.defaultBlockState());
                h.runAfterDelay(5, () -> {
                    expectCount(h, f, 2);
                    h.assertTrue(visuals(h.getLevel(), valid).isEmpty() && f.pulse() == 0,
                            "Effect mode placed a mine or pulsed before its deployment timer");
                });
                h.runAfterDelay(15, () -> {
                    expectCount(h, f, 1);
                    h.assertTrue(positions(f, mine).equals(List.of(valid)) && visuals(h.getLevel(), valid).size() == 1
                                    && visuals(h.getLevel(), cancelled).isEmpty() && f.pulse() == 0,
                            "Effect deployment did not preserve the supported site and drop the unsupported one");
                    f.core().wireless().master(false);
                    h.runAfterDelay(3, () -> {
                        expectCount(h, f, 0);
                        h.assertTrue(visuals(h.getLevel(), valid).isEmpty(), "Core stop left the deployed mine model behind");
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_vertical_launch", timeoutTicks = 80)
    public static void VerticalLaunchWorksWithoutDamageOrOutwardPush(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("target", 1, "blastDamage", 0, "mineKnockback", 0, "mineArmDelay", 6));
            var field = ModuleFields.MINE_VERTICAL_LAUNCH;
            var legacy = mine.save();
            legacy.getCompound("Settings").remove(field);
            h.assertTrue(VirtualModule.load(legacy).value(field) == 0, "Old mine configuration added an upward impulse");

            var menu = new HeartDashboardMenu(1, f.author().getInventory(), f.core());
            var upperBound = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", field, 33, "");
            h.assertTrue(action(menu, f.author(), upperBound) && VirtualModule.load(mine.save()).value(field) == 32,
                    "Launch height did not clamp and persist at 32 blocks");
            var edit = new ModuleNetworking.Action(1, f.core().modules().revision(), mine.id(), "edit", field, 3.25, "");
            h.assertTrue(action(menu, f.author(), edit) && VirtualModule.load(mine.save()).value(field) == 3.25,
                    "Fractional launch height did not round trip through the dashboard and persistence");
            h.assertTrue(f.core().relations().excludeMob("minecraft:pig"), "Could not configure the target filter");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var point = positions(f, mine).getFirst();
                var target = mob(h, EntityType.COW, point.add(.4, 0, 0));
                var excluded = mob(h, EntityType.PIG, point.add(-.9, 0, 0));
                float health = target.getHealth();
                h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                    h.assertTrue(target.getDeltaMovement().y > .55 && target.getDeltaMovement().horizontalDistanceSqr() < 1e-6
                                    && target.getHealth() == health && f.pulse() > 0,
                            "Zero-damage detonation did not apply only its configured vertical launch");
                    h.assertTrue(excluded.getDeltaMovement().lengthSqr() < 1e-6, "The launch ignored the target filter");
                    target.discard();
                    excluded.discard();
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_maximum_vertical_launch", timeoutTicks = 100)
    public static void MaximumVerticalLaunchRaisesAnOrdinaryMobAbout32Blocks(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("target", 1, "blastDamage", 0, "mineKnockback", 0,
                    "mineArmDelay", 6, ModuleFields.MINE_VERTICAL_LAUNCH, 32));
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var point = positions(f, mine).getFirst();
                var target = mob(h, EntityType.COW, point.add(.4, 0, 0));
                target.removeAllGoals(goal -> true);
                target.setNoAi(false);
                target.setNoGravity(false);
                target.noPhysics = false;
                double startY = target.getY();
                double[] highestY = {startY};
                h.onEachTick(() -> highestY[0] = Math.max(highestY[0], target.getY()));
                h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                    h.assertTrue(target.getDeltaMovement().y > 2, "The full-height mine did not give the cow an upward impulse");
                    h.runAfterDelay(40, () -> {
                        double rise = highestY[0] - startY;
                        h.assertTrue(Math.abs(rise - 32) < 1, "Maximum mine launch rose " + rise + " blocks instead of about 32");
                        target.discard();
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_hit_effects", timeoutTicks = 80)
    public static void DetonationAppliesSelectedEffectsOnceAtZeroDamage(GameTestHelper h) {
        var f = fixture(h);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("target", 1, "blastDamage", 0, "mineArmDelay", 12));
            var sound = ModuleFields.MINE_TRIGGER_SOUND;
            var legacy = mine.save();
            legacy.getCompound("SoundTimelines").remove(sound);
            var oldSettings = legacy.getCompound("Settings");
            for (String key : List.of(sound, "impactVisual", ModuleFields.MINE_BLAST_PATTERN, "impactSpreadMode",
                    "impactSpreadRadius", "impactCount")) oldSettings.remove(key);
            legacy.getCompound("MovementParticles").remove("Impact");
            legacy.remove("Effects");
            var oldMine = VirtualModule.load(legacy);
            h.assertTrue(!oldMine.hasSound(sound) && oldMine.value("impactVisual") == 0 && oldMine.effects().isEmpty(),
                    "An old mine acquired a trigger sound, custom explosion or hit effects");
            configure(h, mine, Map.of("impactVisual", 1, "blastBlocks", 1));

            var editor = new EffectSelectionMenu(2, f.author().getInventory(), f.core(), mine, false);
            String speed = "minecraft:speed";
            h.assertTrue(editor.action(f.author(), mine.id(), "add", 0, speed)
                            && editor.action(f.author(), mine.id(), "duration", 2.5, speed)
                            && editor.action(f.author(), mine.id(), "level", 2, speed)
                            && VirtualModule.load(mine.save()).effects().equals(mine.effects()),
                    "Selected status effect did not round trip through the editor and save");
            h.assertTrue(f.core().relations().excludeMob("minecraft:pig"), "Could not set target filtering");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var point = positions(f, mine).getFirst();
                var glass = BlockPos.containing(point.add(1, 0, 0));
                h.getLevel().setBlockAndUpdate(glass, Blocks.GLASS.defaultBlockState());
                var eligible = mob(h, EntityType.COW, point);
                var excluded = mob(h, EntityType.PIG, point.add(.7, 0, 0));
                var outside = mob(h, EntityType.COW, point.add(5, 0, 0));
                float health = eligible.getHealth();
                h.assertTrue(mine.editEffect("remove", speed, 0), "Could not change the source after deployment");
                h.assertTrue(!eligible.hasEffect(MobEffects.MOVEMENT_SPEED), "Effect applied before detonation");
                var packets = new ArrayList<ModuleNetworking.ModuleSound>();
                var soundTicks = new ArrayList<Long>();
                captureAudio(h, f.author(), packet -> {
                    packets.add(packet);
                    soundTicks.add(h.getLevel().getGameTime());
                });
                h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                    h.assertTrue(packets.stream().map(ModuleNetworking.ModuleSound::sound).toList()
                                    .equals(List.of(TRIGGER_CLICK, TRIGGER_EXPLOSION))
                                    && packets.stream().allMatch(packet -> packet.start() == 0
                                            && packet.position().distanceToSqr(point) < 1e-9
                                            && packet.module().equals(packets.getFirst().module()))
                                    && soundTicks.getFirst().equals(soundTicks.getLast()),
                            "The real detonation did not emit both trigger sounds at once from the mine");
                    var effect = eligible.getEffect(MobEffects.MOVEMENT_SPEED);
                    h.assertTrue(effect != null && effect.getAmplifier() == 1 && effect.getDuration() >= 48
                                    && eligible.getHealth() == health && f.pulse() > 0,
                            "Detonation did not apply the stored effect without damage");
                    h.assertTrue(!excluded.hasEffect(MobEffects.MOVEMENT_SPEED) && !outside.hasEffect(MobEffects.MOVEMENT_SPEED),
                            "Mine applied effects outside its target filter or blast radius");
                    h.assertTrue(h.getLevel().getBlockState(glass).isAir(), "Custom particles suppressed terrain destruction");
                    int ticksLeft = effect.getDuration();
                    h.runAfterDelay(5, () -> {
                        h.assertTrue(eligible.getEffect(MobEffects.MOVEMENT_SPEED).getDuration() < ticksLeft,
                                "A spent mine refreshed its effect");
                        eligible.discard();
                        excluded.discard();
                        outside.discard();
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "sensor_mine_survival_hit_effects", timeoutTicks = 65)
    public static void SurvivalMineDoesNotApplyImportedHitEffects(GameTestHelper h) {
        var f = fixture(h, true);
        h.runAfterDelay(4, () -> {
            var mine = authorMine(h, f);
            configure(h, mine, Map.of("target", 1, "blastDamage", 0, "mineArmDelay", 8));
            String effect = "minecraft:speed";
            var editor = new EffectSelectionMenu(2, f.author().getInventory(), f.core(), mine, false);
            h.assertTrue(!editor.action(f.author(), mine.id(), "add", 0, effect) && mine.editEffect("add", effect, 0),
                    "Survival effect editor did not reject an effect or the imported data could not be prepared");
            h.assertTrue(f.core().depositSurvivalTokens(f.author(), new ItemStack(Items.DIAMOND)), "Could not fuel the Survival core");
            activate(h, f);
            f.power(true);
            h.startSequence().thenWaitUntil(() -> expectCount(h, f, 1)).thenExecute(() -> {
                f.power(false);
                var target = mob(h, EntityType.COW, positions(f, mine).getFirst());
                h.startSequence().thenWaitUntil(() -> expectCount(h, f, 0)).thenExecute(() -> {
                    h.assertTrue(!target.hasEffect(MobEffects.MOVEMENT_SPEED) && f.pulse() > 0,
                            "The spent Survival mine applied an imported status effect");
                    target.discard();
                    h.succeed();
                });
            });
        });
    }

    private static Fixture fixture(GameTestHelper h) {
        return fixture(h, false);
    }

    private static Fixture fixture(GameTestHelper h, boolean survival) {
        var level = h.getLevel();
        var root = h.absolutePos(new BlockPos(4, 16, 5));
        var mount = root.east();
        int floorY = root.getY() - 2;
        for (int x = -3; x <= 14; x++)
            for (int z = -7; z <= 7; z++) level.setBlockAndUpdate(new BlockPos(root.getX() + x, floorY, root.getZ() + z), Blocks.STONE.defaultBlockState());
        var block = survival ? SableLife.SURVIVAL_LIFE_CORE.get() : SableLife.HEART.get();
        level.setBlockAndUpdate(root, block.defaultBlockState());
        level.setBlockAndUpdate(mount, Blocks.IRON_BLOCK.defaultBlockState());
        var body = (ServerSubLevel) SubLevelAssemblyHelper.assembleBlocks(level, root, List.of(root, mount),
                new BoundingBox3i(root.getX(), root.getY(), root.getZ(), mount.getX(), mount.getY(), mount.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        core.configure(survival ? 100 : 1000, 60);
        for (int i = 0; i < 2; i++) {
            var channel = core.wireless().channel(core.wireless().add());
            channel.set(0, 1);
            channel.set(6, 3);
        }
        return new Fixture(core, body, TestActors.creative(level), floorY + 1);
    }

    private static VirtualModule authorMine(GameTestHelper h, Fixture f) {
        var mine = authorNewMine(h, f);
        configure(h, mine, Map.of(ModuleFields.MINE_DEPLOY_MODE, 0, "mineDetectRadius", 1.5));
        return mine;
    }

    private static VirtualModule authorNewMine(GameTestHelper h, Fixture f) {
        var block = f.core().getBlockPos().east();
        var face = Direction.EAST;
        var localPoint = block.getCenter().add(.5, 0, 0);
        var aim = f.body().logicalPose().transformPosition(localPoint);
        var eye = aim.add(f.body().logicalPose().transformNormal(new Vec3(1, 0, 0)).scale(2));
        var look = aim.subtract(eye);
        var player = f.author();
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        player.setXRot((float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
        var menu = new HeartDashboardMenu(1, player.getInventory(), f.core());
        var add = new ModuleNetworking.Action(1, f.core().modules().revision(), new UUID(0, 0), "add", VirtualModule.SENSOR_MINE, 0, "");
        h.assertTrue(action(menu, player, add), "Sensor Mine could not be added through the world dashboard");
        var mine = f.core().modules().all().getLast();
        h.assertTrue(mine.value("mineSpread") == 0, "A new Sensor Mine must start with a single point");
        h.assertTrue(mine.edit("trigger", 2, "") && mine.edit("channel", 1, ""), "Could not connect the trigger to wireless output");
        configure(h, mine, Map.of("sensorChannel", 2, "startDistance", 5));
        var mark = ModuleNetworking.Action.mark(1, f.core().modules().revision(), mine.id(), false);
        h.assertTrue(action(menu, player, mark) && MarkingSessions.isMarking(player), "Dashboard could not start Sensor Mine marking");
        try {
            ServerLevel level = h.getLevel();
            var ray = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(player.blockInteractionRange() + 1)),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            h.assertTrue(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(block) && ray.getDirection() == face,
                    "Server marking fixture did not actually reach its east emitter face");
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(localPoint, face, block, false));
            h.assertTrue(!MarkingSessions.isMarking(player) && mine.anchors().equals(List.of(ModuleAnchor.create(f.core(), block, face))),
                    "Real Sensor Mine marking did not preserve the selected launch point");
        } finally {
            MarkingSessions.cancel(player);
        }
        return mine;
    }

    private static boolean action(HeartDashboardMenu menu, ServerPlayer player, ModuleNetworking.Action action) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            return menu.action(player, decoded.revision(), decoded.module(), decoded.operation(), decoded.key(), decoded.value(), decoded.text());
        } finally {
            buffer.release();
        }
    }

    private static void move(GameTestHelper h, Fixture f, HeartDashboardMenu menu, VirtualModule table,
                             String key, double value, String text) {
        var request = new ModuleNetworking.Action(1, f.core().modules().revision(), table.id(), "move_set", key, value, text);
        h.assertTrue(action(menu, f.author(), request), "Could not configure real Move Set action " + key);
    }

    private static void configure(GameTestHelper h, VirtualModule module, Map<String, ? extends Number> settings) {
        settings.forEach((field, value) -> h.assertTrue(module.edit(field, value.doubleValue(), ""),
                "Could not configure " + module.type() + " property " + field));
    }

    private static void activate(GameTestHelper h, Fixture f) {
        f.core().tryActivate(f.author());
        h.assertTrue(f.core().operational(), "Native assembled Sensor Mine core could not activate");
    }

    private static void expectCount(GameTestHelper h, Fixture f, int expected) {
        int count = f.core().modules().sensorMine().count();
        h.assertTrue(count == expected, "Expected " + expected + " live mines, found " + count);
    }

    private static List<Vec3> positions(Fixture f, VirtualModule mine) {
        return f.core().modules().sensorMine().positions(mine.id());
    }

    private static <T extends Mob> T mob(GameTestHelper h, EntityType<T> type, Vec3 position) {
        var mob = type.create(h.getLevel());
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.noPhysics = true;
        mob.setPos(position);
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static List<Display.ItemDisplay> visuals(ServerLevel level, Vec3 point) {
        return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(point, point).inflate(.45), entity -> !entity.isRemoved());
    }

    private record Fixture(HeartBlockEntity core, ServerSubLevel body, ServerPlayer author, int floorHeight) {
        void power(boolean on) {
            core.wireless().programOutputs("sensor_mine_fixture", on ? Map.of(0, 15) : Map.of());
        }

        int pulse() {
            return core.wireless().output(1);
        }
    }
}
