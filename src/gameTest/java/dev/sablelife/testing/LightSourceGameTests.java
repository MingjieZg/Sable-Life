package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.LightSourceState;
import dev.sablelife.module.LightTimeline;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@GameTestHolder("sablelife_core_ui_tests")
@PrefixGameTestTemplate(false)
public final class LightSourceGameTests {
    private static io.netty.channel.embedded.EmbeddedChannel connect(net.minecraft.server.level.ServerPlayer player,
            List<LightSourceState> received, boolean extended) {
        return connect(player, received, extended, null);
    }

    private static io.netty.channel.embedded.EmbeddedChannel connect(net.minecraft.server.level.ServerPlayer player,
            List<LightSourceState> received, boolean extended, List<Object> preview) {
        var transport = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(transport);
        var channels = net.neoforged.neoforge.network.registration.ChannelAttributes.getOrCreateAdHocChannels(transport);
        channels.add(LightSourceState.TYPE.id());
        if (preview != null) channels.add(LightSourceState.Preview.TYPE.id());
        if (extended) channels.add(LightSourceState.Extended.TYPE.id());
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(player.serverLevel().getServer(),
                transport, player, net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(),false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket p) {
                    if (preview != null) preview.add(p.payload());
                    if (p.payload() instanceof LightSourceState state) received.add(state);
                    if (p.payload() instanceof LightSourceState.Extended update) received.add(update.state());
                }
            }
        };
        return channel;
    }

    @GameTest(template="combat", batch="light_preview")
    public static void PreviewUsesConfiguredLightAndOnlyReachesEditor(GameTestHelper h) {
        var level = h.getLevel();
        var core = ContactSensorGameTests.core(h, SableLife.HEART.get(), 4);
        var mark = ModuleAnchor.create(core, core.getBlockPos(), Direction.UP);
        var lamp = core.modules().add(VirtualModule.LIGHT_SOURCE);
        lamp.anchors(List.of(mark));
        lamp.edit("lightRadius", 48, "");
        lamp.edit("lightMode", 2, "");
        lamp.edit("lightTimeline", 0, "ff0000,10,20;0000ff,10,20");
        var editor = TestActors.creative(level);
        var other = TestActors.creative(level);
        editor.setPos(mark.world(core, false));
        other.setPos(editor.position());
        var sent = new java.util.ArrayList<Object>();
        var bystander = new java.util.ArrayList<Object>();
        var a = connect(editor, new java.util.ArrayList<>(), true, sent);
        var b = connect(other, new java.util.ArrayList<>(), true, bystander);
        level.players().add(editor);
        level.players().add(other);
        try {
            var menu = new HeartDashboardMenu(6, editor.getInventory(), core);
            h.assertTrue(menu.action(editor, core.modules().revision(), lamp.id(), "preview", "", 0, ""),
                    "Dashboard rejected light preview");
            var preview = sent.stream().filter(LightSourceState.Preview.class::isInstance)
                    .map(LightSourceState.Preview.class::cast).findFirst().orElseThrow();
            var state = preview.state();
            h.assertTrue(state.radius() == 48 && state.bodyId().equals(mark.bodyId())
                    && state.colorAt(state.startTick()+20) == 0x800080 && bystander.isEmpty()
                    && sent.stream().anyMatch(p -> p instanceof dev.sablelife.module.MarkOutline o && o.color()==0xFF0000),
                    "Wrong preview geometry, color or recipient");
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                LightSourceState.Preview.CODEC.encode(buf, preview);
                h.assertTrue(preview.equals(LightSourceState.Preview.CODEC.decode(buf)) && !buf.isReadable(),
                        "Preview payload mismatch");
            } finally { buf.release(); }
        } finally {
            level.players().remove(editor);
            level.players().remove(other);
            a.finishAndReleaseAll();
            b.finishAndReleaseAll();
        }
        h.succeed();
    }

    @GameTest(template="combat", batch="light_dormant")
    public static void dormantLamp(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var lamp=core.modules().add(VirtualModule.LIGHT_SOURCE);
        lamp.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        var old=lamp.save();
        old.getCompound("Settings").remove("displayAlways");
        h.assertTrue(VirtualModule.load(old).value("displayAlways")==0 && lamp.value("displayAlways")==1,"Lamp migration");
        var viewer=TestActors.creative(level);
        var received=new java.util.ArrayList<LightSourceState>();
        var channel=connect(viewer,received,true);
        try {
            viewer.setPos(lamp.anchors().getFirst().world(core,false));
            level.players().add(viewer);
            core.modules().tick(core);
            h.assertTrue(!core.operational() && received.size()==1 && received.getLast().brightness()==15,"Dormant lamp off");
            lamp.edit("displayAlways",0,"");
            core.modules().changed();
            core.modules().tick(core);
            h.assertTrue(received.size()==2 && received.getLast().brightness()==0,"Lamp stayed on");
            lamp.edit("displayAlways",1,"");
            lamp.edit("enabled",0,"");
            core.modules().changed();
            core.modules().tick(core);
            h.assertTrue(received.size()==2,"Disabled lamp lit");
        } finally {
            level.players().remove(viewer);
            channel.finishAndReleaseAll();
        }
        h.succeed();
    }

    @GameTest(template="combat", batch="light_mixed_viewers")
    public static void mixedViewersDisconnectRangeAndStop(GameTestHelper h) {
        var level = h.getLevel();
        var core = ContactSensorGameTests.core(h,SableLife.HEART.get(),4);
        var mark = ModuleAnchor.create(core,core.getBlockPos(),Direction.UP);
        var lamp = core.modules().add(VirtualModule.LIGHT_SOURCE);
        lamp.anchors(List.of(mark));
        lamp.edit("lightRadius",32,"");
        ContactSensorGameTests.activate(h,core);
        var fake = TestActors.creative(level);
        var viewer = TestActors.creative(level);
        var received = new java.util.ArrayList<LightSourceState>();
        var channel = connect(viewer,received,true);
        try {
            var center = mark.world(core,false);
            fake.setPos(center);
            viewer.setPos(center);
            level.players().add(fake);
            level.players().add(viewer);
            core.modules().tick(core);
            h.assertTrue(received.size()==1 && received.getFirst().radius()==32,"Live viewer missed extended lamp");
            viewer.setPos(center.add(80,0,0));
            lamp.edit("lightBrightness",10,"");
            core.modules().changed();
            core.modules().tick(core);
            h.assertTrue(received.size()==2 && received.getLast().brightness()==0,"No stop at range exit");
            viewer.setPos(center);
            lamp.edit("lightBrightness",11,"");
            core.modules().changed();
            core.modules().tick(core);
            h.assertTrue(received.size()==3 && received.getLast().brightness()==11,"No update on return");
            channel.finishAndReleaseAll();
            core.modules().clearRuntime();
            h.assertTrue(received.size()==3,"Stop attempted on a disconnected channel");
            channel = connect(viewer,received,false);
            core.modules().tick(core);
            h.assertTrue(received.size()==4 && received.getLast().radius()==16,"Legacy viewer missed reconnect");
            core.modules().clearRuntime();
            h.assertTrue(received.size()==5 && received.getLast().brightness()==0,"Missing stop on reset");
        } finally {
            level.players().remove(fake);
            level.players().remove(viewer);
            channel.finishAndReleaseAll();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "light_source_editing")
    public static void TimelinesRoundTripThroughNormalEditorAndPackets(GameTestHelper test) {
        var level = test.getLevel();
        var point = test.absolutePos(new BlockPos(3, 40, 3));
        level.setBlockAndUpdate(point, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(point.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, point, List.of(point, point.east()),
                new BoundingBox3i(point.getX(), point.getY(), point.getZ(), point.getX() + 1, point.getY(), point.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var author = TestActors.creative(level);
        author.setPos(SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()));
        var module = core.modules().add(VirtualModule.LIGHT_SOURCE);
        test.assertTrue(module.value("lightBrightness") == 15
                && VirtualModule.load(module.save()).value("lightBrightness") == 15,
                "A new light did not save the default brightness of 15");
        var legacyModule = module.save();
        legacyModule.getCompound("Settings").remove("lightBrightness");
        test.assertTrue(VirtualModule.load(legacyModule).value("lightBrightness") == 12,
                "The historical default changed for a saved light without a brightness setting");
        var menu = new HeartDashboardMenu(6, author.getInventory(), core);
        var timeline = new LightTimeline(Collections.nCopies(LightTimeline.MAX_STOPS,
                new LightTimeline.Stop(0x8877FA, LightTimeline.MAX_TIME_TICKS, LightTimeline.MAX_TIME_TICKS)));
        String text = timeline.encode();
        test.assertTrue(text.length() == LightTimeline.MAX_TEXT, "Did not reach the action text limit");
        int revision = core.modules().revision();
        var action = new ModuleNetworking.Action(menu.containerId, revision, module.id(), "edit", "lightTimeline", 0, text);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            test.assertTrue(decoded.equals(action) && !buffer.isReadable(), "Timeline action codec changed the list");
            test.assertTrue(menu.action(author, decoded.revision(), decoded.module(), decoded.operation(),
                    decoded.key(), decoded.value(), decoded.text()), "Dashboard rejected the timeline");
        } finally { buffer.release(); }
        var tooLong = new ModuleNetworking.Action(menu.containerId, revision, module.id(),
                "edit", "lightTimeline", 0, text + "0");
        var oversizedBytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            boolean rejected = false;
            try {
                ModuleNetworking.Action.CODEC.encode(oversizedBytes, tooLong);
            } catch (RuntimeException limit) {
                rejected = true;
            }
            test.assertTrue(rejected, "Action encoded a value larger than the timeline limit");
        } finally { oversizedBytes.release(); }
        test.assertTrue(!menu.action(author, core.modules().revision(), module.id(), "edit", "lightTimeline", 0,
                "ffffff,0,0;ff0000,0,1201"), "Dashboard accepted oversized stop duration");
        test.assertTrue(!menu.action(author, revision, module.id(), "edit", "lightTimeline", 0, LightTimeline.DEFAULT.encode()),
                "Dashboard accepted stale editor revision");
        test.assertTrue(module.value("lightRadius") == 8, "Default light radius changed");
        for (double radius : new double[] {12.25, 37.25, 48, 49}) {
            var radiusEdit = new ModuleNetworking.Action(menu.containerId, core.modules().revision(), module.id(),
                    "edit", "lightRadius", radius, "");
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ModuleNetworking.Action.CODEC.encode(bytes, radiusEdit);
                var decoded = ModuleNetworking.Action.CODEC.decode(bytes);
                test.assertTrue(decoded.equals(radiusEdit) && !bytes.isReadable(), "Radius action codec changed the edit");
                test.assertTrue(menu.action(author, decoded.revision(), decoded.module(), decoded.operation(),
                        decoded.key(), decoded.value(), decoded.text()), "Dashboard rejected the radius edit");
            } finally { bytes.release(); }
            double expectedRadius = Math.min(radius, 48);
            test.assertTrue(module.value("lightRadius") == expectedRadius
                            && VirtualModule.load(module.save()).value("lightRadius") == expectedRadius,
                    "Light radius did not retain its precision or respect the viewing limit");
        }
        author.setGameMode(GameType.SPECTATOR);
        test.assertTrue(!menu.action(author, core.modules().revision(), module.id(), "edit", "lightTimeline", 0, LightTimeline.DEFAULT.encode()),
                "Spectator changed timeline");
        test.assertTrue(VirtualModule.load(module.save()).text("lightTimeline").equals(text), "Timeline lost on save/load");

        var state = new LightSourceState(level.dimension().location(), module.id(), body.getUniqueId(),
                core.getBlockPos().getCenter(), level.getGameTime(), 12, 8, 2, 0x8877FA, 20, true, timeline);
        for (var packet : List.of(state, LightSourceState.stopped(state.dimension(), state.id()))) {
            var packetBytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                LightSourceState.CODEC.encode(packetBytes, packet);
                test.assertTrue(packet.equals(LightSourceState.CODEC.decode(packetBytes)) && !packetBytes.isReadable(),
                        "Light state codec changed the lamp");
            } finally { packetBytes.release(); }
        }
        var extended = new LightSourceState.Extended(new LightSourceState(state.dimension(), state.id(), state.bodyId(),
                state.position(), state.startTick(), state.brightness(), 48, state.mode(), state.color(), state.blinkTicks(),
                state.loop(), timeline));
        var extendedBytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            LightSourceState.Extended.CODEC.encode(extendedBytes, extended);
            test.assertTrue(extended.equals(LightSourceState.Extended.CODEC.decode(extendedBytes)) && !extendedBytes.isReadable(),
                    "Extended light state codec did not retain the maximum radius");
        } finally { extendedBytes.release(); }
        var gradient = new LightTimeline(List.of(new LightTimeline.Stop(0xFF0000, 10, 20),
                new LightTimeline.Stop(0x0000FF, 0, 10), new LightTimeline.Stop(0x00FF00, 20, 10)));
        test.assertTrue(gradient.colorAt(5, true) == 0xFF0000 && gradient.colorAt(20, true) == 0x800080
                && gradient.colorAt(35, true) == 0x008080 && gradient.colorAt(65, true) == 0x808000
                && gradient.colorAt(70, true) == 0xFF0000 && gradient.colorAt(70, false) == 0x00FF00,
                "Color stop, fade, loop or final color was incorrect");
        var instant = new LightTimeline(List.of(new LightTimeline.Stop(0xFF0000, 0, 0),
                new LightTimeline.Stop(0x0000FF, 0, 0)));
        test.assertTrue(instant.colorAt(100, true) == 0xFF0000 && instant.colorAt(0, false) == 0x0000FF,
                "Zero-duration timeline did not resolve deterministically");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "light_source_survival")
    public static void SurvivalCoreLightKeepsItsConfigurationWhenCopied(GameTestHelper test) {
        var core = ContactSensorGameTests.core(test, SableLife.SURVIVAL_LIFE_CORE.get(), 3);
        var module = core.modules().add(VirtualModule.LIGHT_SOURCE);
        module.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.WEST)));
        module.edit("lightMode", 2, "");
        module.edit("lightBrightness", 7, "");
        module.edit("lightRadius", 4.5, "");
        module.edit("lightLoop", 0, "");
        module.edit("lightTimeline", 0, "7788cc,5,10;ff2020,0,10");
        ContactSensorGameTests.activate(test, core);
        test.assertTrue(HeartModules.triggered(module, core), "Survival core did not start its steady trigger");
        var copy = core.modules().copy(module.id());
        test.assertTrue(copy.value("lightBrightness") == 7 && copy.value("lightRadius") == 4.5
                && copy.value("lightLoop") == 0 && copy.text("lightTimeline").equals(module.text("lightTimeline")),
                "Copied lamp lost its settings");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "light_source_triggers", timeoutTicks = 40)
    public static void RedstoneCoreLightUsesWirelessAndMoveSetWindows(GameTestHelper test) {
        var level = test.getLevel();
        var point = test.absolutePos(new BlockPos(3, 40, 3));
        level.setBlockAndUpdate(point, SableLife.REDSTONE_CORE.get().defaultBlockState());
        level.setBlockAndUpdate(point.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, point, List.of(point, point.east()),
                new BoundingBox3i(point.getX(), point.getY(), point.getZ(), point.getX() + 1, point.getY(), point.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        GameTestCoreTicks.whenReady(test, core, () -> checkLightTriggers(test, core));
    }

    private static void checkLightTriggers(GameTestHelper test, HeartBlockEntity core) {
        var level = test.getLevel();
        var module = core.modules().add(VirtualModule.LIGHT_SOURCE);
        var mark = ModuleAnchor.create(core, core.getBlockPos().east(), Direction.UP);
        test.assertTrue(mark != null, "Could not mark the moving lamp face");
        module.anchors(List.of(mark));
        var channel = core.wireless().add();
        core.wireless().channel(channel).set(6, 3);
        module.edit("trigger", 2, "");
        module.edit("channel", channel + 1, "");
        core.tryActivate(TestActors.creative(level));
        test.assertTrue(core.operational() && !HeartModules.triggered(module, core), "Lamp powered before the wireless source");
        core.wireless().programOutputs("light_test", Map.of(channel, 15));
        core.wireless().tick(level);
        test.assertTrue(HeartModules.triggered(module, core), "Wireless output did not power the light");
        core.wireless().programOutputs("light_test", Map.of());
        core.wireless().tick(level);
        test.assertTrue(!HeartModules.triggered(module, core), "Lamp stayed enabled after wireless output ended");
        var table = core.modules().add("move_set");
        table.moveSet().edit("add", 0, "", core.modules());
        test.assertTrue(table.moveSet().edit("action_add", 0, "0|" + module.id(), core.modules()), "Move Set refused the light");
        module.edit("trigger", 4, "");
        table.moveSet().edit("action_duration", .2, "0|0", core.modules());
        table.moveSet().edit("dispatchRest", 600, "0", core.modules());
        // The default move requires a target. Don't depend on a neighbouring test's mobs.
        var target = net.minecraft.world.entity.EntityType.COW.create(level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()).add(0, 0, -3));
        test.assertTrue(level.addFreshEntity(target), "Could not spawn the light test's target");
        test.assertTrue(table.moveSet().get(0).config().targetPresent(core), "No target for the light move");
        core.modules().tick(core);
        test.assertTrue(HeartModules.triggered(module, core), "Move Set did not start the light");
        test.runAfterDelay(8, () -> {
            test.assertTrue(!HeartModules.triggered(module, core), "Light remained on after the Move Set action");
            target.discard();
            test.succeed();
        });
    }
}
