package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Dimensions in the local plane of the marked face. */
public record ShieldGrid(float width, float height, float cell, Expansion expansion) {
    public enum Expansion { RADIAL, HORIZONTAL, VERTICAL, BOTTOM_UP }

    public ShieldGrid {
        if (!(width >= 1 && width <= 64 && height >= 1 && height <= 64 && cell >= .1f && cell <= 4)
                || expansion == null) throw new IllegalArgumentException("Invalid shield grid");
    }

    public static ShieldGrid from(VirtualModule m) {
        if (m.value("shieldLayout") != 0) return null;
        return new ShieldGrid((float)m.value("shieldWidth"), (float)m.value("shieldHeight"),
                (float)m.value("shieldCell"), Expansion.values()[(int)m.value("shieldExpansion")]);
    }

    /** Keep the original shield payload intact for peers without grid support. */
    public record Packet(ShieldVisualPacket shield, ShieldGrid grid) implements CustomPacketPayload {
        public static final Type<Packet> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "shield_grid"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC = StreamCodec.of((buf,p) -> {
            ShieldVisualPacket.CODEC.encode(buf,p.shield);
            buf.writeFloat(p.grid.width);
            buf.writeFloat(p.grid.height);
            buf.writeFloat(p.grid.cell);
            buf.writeEnum(p.grid.expansion);
        }, buf -> new Packet(ShieldVisualPacket.CODEC.decode(buf),
                new ShieldGrid(buf.readFloat(),buf.readFloat(),buf.readFloat(),buf.readEnum(Expansion.class))));

        @Override public Type<Packet> type() { return TYPE; }
    }
}
