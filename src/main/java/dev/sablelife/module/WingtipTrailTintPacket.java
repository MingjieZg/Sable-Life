package dev.sablelife.module;

import com.mojang.datafixers.util.Either;
import dev.sablelife.SableLife;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Carries per-segment color while keeping both existing wingtip channel encodings intact. */
public record WingtipTrailTintPacket(Either<WingtipTrailPacket, WingtipTrailSyncPacket> trail)
        implements CustomPacketPayload {
    public static final Type<WingtipTrailTintPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "wingtip_trail_tint"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WingtipTrailTintPacket> CODEC = StreamCodec.of(
            (buffer, packet) -> packet.trail.ifLeft(plain -> {
                writeHeader(buffer, plain.rgb(), false);
                WingtipTrailPacket.CODEC.encode(buffer, plain);
            }).ifRight(sync -> {
                writeHeader(buffer, sync.segment().rgb(), true);
                WingtipTrailSyncPacket.CODEC.encode(buffer, sync);
            }), buffer -> {
                int rgb = buffer.readUnsignedMedium();
                if (buffer.readBoolean()) {
                    return new WingtipTrailTintPacket(Either.right(WingtipTrailSyncPacket.CODEC.decode(buffer).withRgb(rgb)));
                }
                return new WingtipTrailTintPacket(Either.left(WingtipTrailPacket.CODEC.decode(buffer).withRgb(rgb)));
            });

    private static void writeHeader(RegistryFriendlyByteBuf buffer, int rgb, boolean synchronizedSegment) {
        if (!WingtipTrailPacket.validRgb(rgb)) throw new EncoderException("Invalid wingtip trail RGB");
        buffer.writeMedium(rgb);
        buffer.writeBoolean(synchronizedSegment);
    }

    @Override
    public Type<WingtipTrailTintPacket> type() { return TYPE; }
}
