package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.UUID;

public record LightSourceState(ResourceLocation dimension, UUID id, UUID bodyId, Vec3 position, long startTick,
                               int brightness, float radius, int mode, int color, int blinkTicks,
                               boolean loop, LightTimeline timeline) implements CustomPacketPayload {
    public static final int UPDATE_PERIOD = 20;
    public static final int VIEW_RANGE = 48;
    public static final float MAX_RADIUS = VIEW_RANGE;
    static final float LEGACY_MAX_RADIUS = 16;
    public static final int MAX_BLINK_TICKS = 1200;
    public static final Type<LightSourceState> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "light_source_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LightSourceState> CODEC = StreamCodec.of(
            LightSourceState::encode, LightSourceState::decode);

    public LightSourceState {
        if (dimension == null || id == null || position == null || timeline == null
                || !Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)
                || brightness < 0 || brightness > 15 || !Float.isFinite(radius) || radius < 1 || radius > MAX_RADIUS
                || mode < 0 || mode > 2 || color < 0 || color > 0xFFFFFF || blinkTicks < 2 || blinkTicks > MAX_BLINK_TICKS)
            throw new IllegalArgumentException("Invalid light state");
    }

    public static LightSourceState stopped(ResourceLocation dimension, UUID id) {
        return new LightSourceState(dimension, id, null, Vec3.ZERO, 0, 0, 1, 0, 0, 2, false, LightTimeline.DEFAULT);
    }

    LightSourceState legacyPacket() {
        if (radius <= LEGACY_MAX_RADIUS) return this;
        return new LightSourceState(dimension, id, bodyId, position, startTick, brightness, LEGACY_MAX_RADIUS,
                mode, color, blinkTicks, loop, timeline);
    }

    /** Radius above 16 requires a client that negotiated this payload. */
    public record Extended(LightSourceState state) implements CustomPacketPayload {
        public static final Type<Extended> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "light_source_state_extended"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Extended> CODEC =
                LightSourceState.CODEC.map(Extended::new, Extended::state);

        @Override public Type<Extended> type() { return TYPE; }
    }

    /** Short-lived editor state. Never replaces the live light with the same module ID. */
    public record Preview(LightSourceState state) implements CustomPacketPayload {
        public static final Type<Preview> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "light_source_preview"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Preview> CODEC =
                LightSourceState.CODEC.map(Preview::new, Preview::state);

        @Override public Type<Preview> type() { return TYPE; }
    }

    public int colorAt(double time) {
        return mode == 2 ? timeline.colorAt(Math.max(0, time - startTick), loop) : color;
    }

    private static void encode(RegistryFriendlyByteBuf buf, LightSourceState state) {
        buf.writeResourceLocation(state.dimension);
        buf.writeUUID(state.id);
        buf.writeByte(state.brightness);
        if (state.brightness == 0) return;
        buf.writeBoolean(state.bodyId != null);
        if (state.bodyId != null) buf.writeUUID(state.bodyId);
        buf.writeDouble(state.position.x);
        buf.writeDouble(state.position.y);
        buf.writeDouble(state.position.z);
        buf.writeVarLong(state.startTick);
        buf.writeFloat(state.radius);
        buf.writeByte(state.mode);
        buf.writeInt(state.color);
        buf.writeVarInt(state.blinkTicks);
        buf.writeBoolean(state.loop);
        if (state.mode == 2) {
            buf.writeByte(state.timeline.stops().size());
            for (var stop : state.timeline.stops()) {
                buf.writeInt(stop.rgb());
                buf.writeVarInt(stop.holdTicks());
                buf.writeVarInt(stop.fadeTicks());
            }
        }
    }

    private static LightSourceState decode(RegistryFriendlyByteBuf buf) {
        var dimension = buf.readResourceLocation();
        var id = buf.readUUID();
        int brightness = buf.readUnsignedByte();
        if (brightness == 0) return stopped(dimension, id);
        var bodyId = buf.readBoolean() ? buf.readUUID() : null;
        var position = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        long start = buf.readVarLong();
        float radius = buf.readFloat();
        int mode = buf.readUnsignedByte();
        int color = buf.readInt();
        int blink = buf.readVarInt();
        boolean loop = buf.readBoolean();
        var timeline = mode == 2 ? readTimeline(buf) : LightTimeline.DEFAULT;
        return new LightSourceState(dimension, id, bodyId, position, start, brightness, radius, mode, color, blink, loop, timeline);
    }

    private static LightTimeline readTimeline(RegistryFriendlyByteBuf buf) {
        int count = buf.readUnsignedByte();
        if (count < LightTimeline.MIN_STOPS || count > LightTimeline.MAX_STOPS)
            throw new IllegalArgumentException("Invalid light state stop count");
        var stops = new ArrayList<LightTimeline.Stop>(count);
        for (int i = 0; i < count; i++)
            stops.add(new LightTimeline.Stop(buf.readInt(), buf.readVarInt(), buf.readVarInt()));
        return new LightTimeline(stops);
    }

    @Override public Type<LightSourceState> type() { return TYPE; }
}
