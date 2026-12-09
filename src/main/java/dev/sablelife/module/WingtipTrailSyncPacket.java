package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** A world-space segment stamped with the Sable snapshots that produced its endpoints. */
public record WingtipTrailSyncPacket(WingtipTrailPacket segment, UUID bodyId, Vec3 localTip,
                                     int startFrame, int endFrame) implements CustomPacketPayload {
    public static final Type<WingtipTrailSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "wingtip_trail_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WingtipTrailSyncPacket> CODEC = StreamCodec.of((buf, packet) -> {
        WingtipTrailPacket.CODEC.encode(buf, packet.segment);
        buf.writeUUID(packet.bodyId);
        buf.writeDouble(packet.localTip.x);
        buf.writeDouble(packet.localTip.y);
        buf.writeDouble(packet.localTip.z);
        buf.writeVarInt(packet.startFrame);
        buf.writeVarInt(packet.endFrame);
    }, buf -> new WingtipTrailSyncPacket(WingtipTrailPacket.CODEC.decode(buf), buf.readUUID(),
            new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readVarInt(), buf.readVarInt()));

    public WingtipTrailSyncPacket withRgb(int rgb) {
        return new WingtipTrailSyncPacket(segment.withRgb(rgb), bodyId, localTip, startFrame, endFrame);
    }

    public boolean valid() {
        return segment != null && segment.valid() && bodyId != null && WingtipTrailPacket.validPoint(localTip)
                && startFrame >= 0 && (long) endFrame - startFrame == 1;
    }

    @Override
    public Type<WingtipTrailSyncPacket> type() { return TYPE; }
}
