package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** One tick of an emitter's movement, frozen in world coordinates. */
public record WingtipTrailPacket(ResourceLocation dimension, UUID module, Vec3 start, Vec3 end,
                               float width, int life, float opacity, float range, int rgb) implements CustomPacketPayload {
    public static final int MAX_LIFE_TICKS = 160;
    public static final int DEFAULT_RGB = 0xFFFFFF;
    public static final Type<WingtipTrailPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "wingtip_trail"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WingtipTrailPacket> CODEC = StreamCodec.of((buf, packet) -> {
        buf.writeResourceLocation(packet.dimension);
        buf.writeUUID(packet.module);
        writePoint(buf, packet.start);
        writePoint(buf, packet.end);
        buf.writeFloat(packet.width);
        buf.writeVarInt(packet.life);
        buf.writeFloat(packet.opacity);
        buf.writeFloat(packet.range);
    }, buf -> new WingtipTrailPacket(buf.readResourceLocation(), buf.readUUID(), readPoint(buf), readPoint(buf),
            buf.readFloat(), buf.readVarInt(), buf.readFloat(), buf.readFloat()));

    public WingtipTrailPacket(ResourceLocation dimension, UUID module, Vec3 start, Vec3 end,
                              float width, int life, float opacity, float range) {
        this(dimension, module, start, end, width, life, opacity, range, DEFAULT_RGB);
    }

    public WingtipTrailPacket withRgb(int rgb) {
        return new WingtipTrailPacket(dimension, module, start, end, width, life, opacity, range, rgb);
    }

    public boolean valid() {
        return dimension != null && module != null && validPoint(start) && validPoint(end) && validStep(start, end)
                && width >= .01f && width <= 1 && life >= 1 && life <= MAX_LIFE_TICKS
                && opacity >= 0 && opacity <= 1 && range >= 1 && range <= 256 && validRgb(rgb);
    }

    static boolean validRgb(int rgb) { return rgb >= 0 && rgb <= DEFAULT_RGB; }

    static boolean validStep(Vec3 start, Vec3 end) {
        double distanceSquared = start.distanceToSqr(end);
        return distanceSquared >= 1e-10 && distanceSquared <= 64 * 64;
    }

    public double distanceToSqr(Vec3 position) {
        var delta = end.subtract(start);
        double fraction = Math.clamp(position.subtract(start).dot(delta) / delta.lengthSqr(), 0, 1);
        return position.distanceToSqr(start.lerp(end, fraction));
    }

    static boolean validPoint(Vec3 point) {
        return point != null && Math.abs(point.x) <= 30_000_000 && Math.abs(point.y) <= 30_000_000
                && Math.abs(point.z) <= 30_000_000;
    }

    private static void writePoint(RegistryFriendlyByteBuf buf, Vec3 point) {
        buf.writeDouble(point.x);
        buf.writeDouble(point.y);
        buf.writeDouble(point.z);
    }

    private static Vec3 readPoint(RegistryFriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    @Override
    public Type<WingtipTrailPacket> type() { return TYPE; }
}
