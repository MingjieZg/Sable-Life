package dev.sablelife.sound;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import java.util.*;

/** Ordered, connection-local dictionary. Negative source numbers are linear slashes. */
public record FlightPacket(int source, Vec3 point, Vec3 step, int age, int slot, ProjectileAudio definition)
        implements CustomPacketPayload {
    public static final Type<FlightPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"flight_audio"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlightPacket> CODEC = StreamCodec.of(FlightPacket::write, FlightPacket::read);
    public static final int SLOTS = 128;
    public Type<FlightPacket> type() { return TYPE; }
    public boolean stop() { return slot < 0; }

    private static void rows(RegistryFriendlyByteBuf b, List<SoundTimeline.Row> rows) {
        if (rows.size() > SoundTimeline.LIMIT) throw new IllegalArgumentException("Too many sound layers");
        b.writeByte(rows.size());
        for (var r : rows) {
            b.writeUtf(r.sound(), 256);
            b.writeVarInt(r.start());
            b.writeFloat(r.volume()); b.writeFloat(r.pitch()); b.writeFloat(r.radius());
            b.writeVarInt(r.duration()); b.writeVarInt(r.fade());
        }
    }
    private static List<SoundTimeline.Row> rows(RegistryFriendlyByteBuf b) {
        int count = b.readUnsignedByte();
        if (count > SoundTimeline.LIMIT) throw new IllegalArgumentException("Too many sound layers");
        var list = new ArrayList<SoundTimeline.Row>(count);
        for (int i = 0; i < count; i++) {
            String sound = b.readUtf(256);
            if (ResourceLocation.tryParse(sound) == null) throw new IllegalArgumentException("Invalid sound");
            list.add(new SoundTimeline.Row(new UUID(0,i),sound,b.readVarInt(),b.readFloat(),b.readFloat(),
                    b.readFloat(),b.readVarInt(),b.readVarInt(),true));
        }
        return List.copyOf(list);
    }
    private static void write(RegistryFriendlyByteBuf b, FlightPacket p) {
        b.writeInt(p.source);
        b.writeDouble(p.point.x); b.writeDouble(p.point.y); b.writeDouble(p.point.z);
        b.writeByte(p.slot);
        if (p.stop()) return;
        if (p.source < 0) {
            b.writeFloat((float)p.step.x); b.writeFloat((float)p.step.y); b.writeFloat((float)p.step.z);
        }
        b.writeVarInt(p.age);
        var mix = p.definition;
        b.writeBoolean(mix != null);
        if (mix != null) {
            b.writeFloat(mix.distance()); b.writeFloat(mix.minimumSpeed());
            rows(b,mix.flight()); rows(b,mix.flyby());
        }
    }
    private static FlightPacket read(RegistryFriendlyByteBuf b) {
        int source = b.readInt();
        var point = new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
        if (!Double.isFinite(point.lengthSqr())) throw new IllegalArgumentException("Invalid audio position");
        int slot = b.readByte();
        if (slot < 0) return end(source,point);
        Vec3 step = source < 0 ? new Vec3(b.readFloat(),b.readFloat(),b.readFloat()) : Vec3.ZERO;
        int age = b.readVarInt();
        if (age < 0 || !Double.isFinite(step.lengthSqr())) throw new IllegalArgumentException("Invalid flight");
        ProjectileAudio mix = null;
        if (b.readBoolean()) {
            float distance=b.readFloat(), speed=b.readFloat();
            if (!(distance>=.1f && distance<=64 && speed>=0 && speed<=1024)) throw new IllegalArgumentException("Invalid flyby");
            mix = new ProjectileAudio(rows(b),rows(b),distance,speed);
        }
        return new FlightPacket(source,point,step,age,slot,mix);
    }
    public static FlightPacket end(int id, Vec3 point) { return new FlightPacket(id,point,Vec3.ZERO,0,-1,null); }

    public static final class Dictionary {
        private final Map<ProjectileAudio,Integer> slots = new HashMap<>();
        private final ProjectileAudio[] previous = new ProjectileAudio[SLOTS];
        private int next;
        public FlightPacket start(int id, Vec3 point, Vec3 step, int age, ProjectileAudio audio) {
            Integer known = slots.get(audio);
            if (known != null) return new FlightPacket(id,point,step,age,known,null);
            int slot = next;
            next = (next+1)%SLOTS;
            slots.remove(previous[slot]);
            previous[slot]=audio;
            slots.put(audio,slot);
            return new FlightPacket(id,point,step,age,slot,audio);
        }
    }
    private static final Map<ServerGamePacketListenerImpl,Dictionary> connections = new WeakHashMap<>();
    public static boolean supported(ServerPlayer player) {
        var connection = player.connection;
        return connection != null && connection.getConnection().channel()!=null && NetworkRegistry.hasChannel(connection,TYPE.id());
    }
    public static void start(ServerPlayer player, int id, Vec3 point, Vec3 step, int age, ProjectileAudio sound) {
        var dict = connections.computeIfAbsent(player.connection, ignored -> new Dictionary());
        PacketDistributor.sendToPlayer(player,dict.start(id,point,step,age,sound));
    }
}
