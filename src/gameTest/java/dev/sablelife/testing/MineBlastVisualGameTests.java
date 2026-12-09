package dev.sablelife.testing;

import dev.sablelife.module.MineBlastVisual;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.ParticleTravelPacket;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;

@GameTestHolder("sablelife_surface_tests")
@PrefixGameTestTemplate(false)
public final class MineBlastVisualGameTests {
    private static final String FIRST = "sablelife:light_ring";
    private static final String SECOND = "minecraft:smoke";
    private static final int COLOR = 0x12AB34;

    @GameTest(template = "combat", batch = "sensor_mine_blast_center")
    public static void DefaultAndCustomCenterUseOnlyTheirConfiguredParticles(GameTestHelper h) {
        var level = h.getLevel();
        var point = h.absoluteVec(new Vec3(4, 12, 4));
        var origin = point.add(0, .15, 0);
        var viewer = TestActors.creative(level);
        viewer.setPos(point);
        var packets = new ArrayList<Packet<?>>();
        viewer.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND),
                viewer, CommonListenerCookie.createInitial(viewer.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) { packets.add(packet); }
        };
        level.players().add(viewer);
        try {
            var mine = new VirtualModule(VirtualModule.SENSOR_MINE);
            var defaults = MineBlastVisual.capture(mine, 2);
            h.assertTrue(!defaults.custom() && defaults.travelParticles(point).isEmpty(), "Default mine sent travel particles");
            defaults.emit(level, point);
            h.assertTrue(packets.size() == 1 && packets.getFirst() instanceof ClientboundLevelParticlesPacket vanilla
                            && vanilla.getParticle() == ParticleTypes.EXPLOSION && vanilla.getCount() == 1
                            && new Vec3(vanilla.getX(), vanilla.getY(), vanilla.getZ()).distanceToSqr(origin) < 1e-10,
                    "Default mine explosion no longer uses its legacy particle and origin");

            packets.clear();
            var entries = customSelection(h, mine);
            var centered = MineBlastVisual.capture(mine, 2);
            h.assertTrue(centered.custom() && centered.travelParticles(point).isEmpty(), "Custom center must not use travel packets");
            centered.emit(level, point);
            var emissions = packets.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(ClientboundCustomPayloadPacket.class::cast).map(ClientboundCustomPayloadPacket::payload)
                    .filter(ModuleNetworking.ParticleVisual.class::isInstance).map(ModuleNetworking.ParticleVisual.class::cast).toList();
            h.assertTrue(emissions.size() == packets.size() && emissions.size() == entries.particleEntries().size(),
                    "Custom center must send one emission per selected particle and no default burst");
            for (int index = 0; index < emissions.size(); index++) {
                var packet = emissions.get(index);
                var entry = entries.particleEntries().get(index);
                h.assertTrue(packet.id().equals(entry.id()) && packet.position().equals(origin) && packet.count() == 1
                                && packet.ticks() == entry.ticks() && packet.size() == entry.size() && packet.color() == entry.color(),
                        "Centered blast lost the configured particle presentation");
            }

            packets.clear();
            for (String id : entries.particles()) entries.editParticle("remove", id);
            MineBlastVisual.capture(mine, 2).emit(level, point);
            h.assertTrue(packets.isEmpty(), "Empty custom particles unexpectedly restored the default burst");
            h.succeed();
        } finally {
            level.players().remove(viewer);
        }
    }

    @GameTest(template = "combat", batch = "sensor_mine_blast_travel")
    public static void TravelShapesKeepBoundedGeometryAndEncodeTheirStyle(GameTestHelper h) {
        var mine = new VirtualModule(VirtualModule.SENSOR_MINE);
        customSelection(h, mine);
        h.assertTrue(mine.edit("blastRadius", 2, "") && mine.edit("impactSpreadMode", 1, "")
                        && mine.edit("impactSpreadRadius", 17, "") && mine.edit("impactCount", 128, ""),
                "Could not configure independent mine visual size");
        var point = h.absoluteVec(new Vec3(4, 12, 4));
        var origin = point.add(0, .15, 0);
        double radius = 17;
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            for (int pattern = 1; pattern <= 3; pattern++) {
                h.assertTrue(mine.edit(ModuleFields.MINE_BLAST_PATTERN, pattern, ""), "Could not select the blast pattern");
                var travel = MineBlastVisual.capture(mine, mine.value("blastRadius")).travelParticles(point);
                h.assertTrue(travel.size() == 128 && travel.stream().map(ParticleTravelPacket::to).distinct().count() == 128,
                        "Blast geometry did not respect its configured count");
                for (var packet : travel) {
                    var offset = packet.to().subtract(origin);
                    boolean withinPattern = switch (pattern) {
                        case 1 -> Math.abs(offset.y) < 1e-6 && offset.horizontalDistance() < radius;
                        case 2 -> Math.abs(offset.y) < 1e-6 && Math.abs(offset.horizontalDistance() - radius) < 1e-6;
                        case 3 -> offset.y > 0 && Math.abs(offset.length() - radius) < 1e-6;
                        default -> false;
                    };
                    h.assertTrue(packet.from().equals(origin) && withinPattern && packet.ticks() >= 4 && packet.ticks() <= 16
                                    && packet.life() > packet.ticks() && packet.life() <= 60,
                            "Outward particle escaped its geometry or duration bounds");
                }

                var first = travel.getFirst();
                var second = travel.get(1);
                h.assertTrue(first.id().equals(FIRST) && first.size() == 2 && first.color() == COLOR
                                && first.life() == 60 && second.id().equals(SECOND),
                        "Travel particle emission lost its selected type or appearance");
                buf.clear();
                ParticleTravelPacket.CODEC.encode(buf, first);
                h.assertTrue(ParticleTravelPacket.CODEC.decode(buf).equals(first) && !buf.isReadable(),
                        "The existing travel packet codec did not preserve mine geometry or style");
            }
        } finally {
            buf.release();
        }

        h.assertTrue(mine.value("blastRadius") == 2 && mine.edit("impactSpreadMode", 0, ""),
                "Independent visual radius modified combat settings");
        var followed = MineBlastVisual.capture(mine, mine.value("blastRadius")).travelParticles(point);
        h.assertTrue(!followed.isEmpty() && followed.stream().allMatch(packet -> Math.abs(packet.to().distanceTo(origin) - 2) < 1e-6),
                "Follow mode did not use the existing damage radius");
        h.succeed();
    }

    private static VirtualModule customSelection(GameTestHelper h, VirtualModule mine) {
        h.assertTrue(mine.edit("impactVisual", 1, ""), "Could not enable custom mine blast visuals");
        var entries = mine.movementParticles("Impact");
        for (String id : entries.particles()) entries.editParticle("remove", id);
        h.assertTrue(entries.editParticle("add", FIRST) && entries.editParticle("add", SECOND)
                        && entries.editParticle("size", FIRST, 2) && entries.editParticle("color", FIRST, COLOR)
                        && entries.editParticle("duration", FIRST, 60), "Could not configure the mine's chosen particles");
        return entries;
    }
}
