package dev.sablelife.heart;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** One cosmetic launch. No projectile entity or damage source. */
public record DeathFirework(Vec3 origin,int height,int shape,boolean trail,boolean flicker) implements CustomPacketPayload {
    public static final Type<DeathFirework> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"death_firework"));
    public static final StreamCodec<RegistryFriendlyByteBuf,DeathFirework> CODEC=StreamCodec.of((buf,p)->{
        buf.writeDouble(p.origin.x); buf.writeDouble(p.origin.y); buf.writeDouble(p.origin.z);
        buf.writeByte(p.height); buf.writeByte(p.shape); buf.writeBoolean(p.trail); buf.writeBoolean(p.flicker);
    },buf->new DeathFirework(new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()),
            buf.readUnsignedByte(),buf.readUnsignedByte(),buf.readBoolean(),buf.readBoolean()));

    public DeathFirework {
        if (!Double.isFinite(origin.x+origin.y+origin.z) || height<0 || height>DeathPresentation.MAX_HEIGHT || shape<0 || shape>4)
            throw new IllegalArgumentException("Invalid death firework");
    }

    @Override public Type<DeathFirework> type(){return TYPE;}

    void send(ServerLevel level) {
        for (var player:level.players()) {
            var listener=player.connection;
            if (player.distanceToSqr(origin)>256*256 || listener==null || listener.getConnection().channel()==null) continue;
            if (NetworkRegistry.hasChannel(listener,TYPE.id())) PacketDistributor.sendToPlayer(player,this);
        }
    }
}
