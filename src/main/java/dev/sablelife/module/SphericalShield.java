package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SphericalShield(float arc, float cell) {
    public static final int PATTERN = 20;
    public SphericalShield {
        if (!(arc >= 5 && arc <= 360 && cell >= .1f && cell <= 4))
            throw new IllegalArgumentException("Invalid spherical shield");
    }

    public static boolean held(VirtualModule module) {
        return module.type().equals("visual_shockwave") && module.value("shockPattern")==PATTERN
                && !module.legacyDome() && module.value("shockContact")==0 && module.value("shockMode")==0;
    }

    public record State(Packet sphere, ShieldVisualPacket.Phase phase) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "sphere_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf,p) -> {
            Packet.CODEC.encode(buf,p.sphere);
            buf.writeEnum(p.phase);
        }, buf -> new State(Packet.CODEC.decode(buf),buf.readEnum(ShieldVisualPacket.Phase.class)));
        @Override public Type<State> type() { return TYPE; }
    }

    public static SphericalShield from(VirtualModule module) {
        return module.legacyDome() ? null : new SphericalShield(
                (float)module.value("sphereArc"), (float)module.value("sphereCell"));
    }

    public record Packet(PatternVisual visual, SphericalShield shape) implements CustomPacketPayload {
        public static final Type<Packet> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "sphere_shield"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC = StreamCodec.of((buf,p) -> {
            PatternVisual.CODEC.encode(buf,p.visual);
            buf.writeFloat(p.shape.arc);
            buf.writeFloat(p.shape.cell);
        }, buf -> new Packet(PatternVisual.CODEC.decode(buf),new SphericalShield(buf.readFloat(),buf.readFloat())));
        @Override public Type<Packet> type() { return TYPE; }
    }
}
