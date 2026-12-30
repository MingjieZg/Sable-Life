package dev.sablelife.module;

import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.List;
import java.util.function.Consumer;

/** Send the palette once. Both the client and the editor reconstruct the same sphere. */
public record OrbParticleBurst(Vec3 center,float radius,int ticks,int count,List<ModuleParticles.Entry> palette)
        implements CustomPacketPayload {
    public static final Type<OrbParticleBurst> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"orb_particles"));
    public static final StreamCodec<RegistryFriendlyByteBuf,OrbParticleBurst> CODEC=StreamCodec.of((b,p)->{
        b.writeVec3(p.center);
        b.writeFloat(p.radius);
        b.writeByte(p.ticks);
        b.writeByte(p.count);
        b.writeCollection(p.palette,(buf,e)->{
            buf.writeUtf(e.id(),80);
            buf.writeVarInt(e.ticks());
            buf.writeFloat(e.size());
            buf.writeInt(e.color());
        });
    }, b->new OrbParticleBurst(b.readVec3(),b.readFloat(),b.readUnsignedByte(),b.readUnsignedByte(),
            b.readCollection(size->{
                if(size<0 || size>ModuleParticles.LIMIT)throw new io.netty.handler.codec.DecoderException("Invalid orb palette size");
                return new java.util.ArrayList<ModuleParticles.Entry>(size);
            },
                    buf->new ModuleParticles.Entry(buf.readUtf(80),buf.readVarInt(),buf.readFloat(),buf.readInt()))));

    public OrbParticleBurst {
        count=Math.clamp(count,1,128);
        ticks=Math.clamp(ticks,2,100);
        radius=Float.isFinite(radius)?Math.clamp(radius,.01f,64f):.5f;
        palette=List.copyOf(palette.subList(0,Math.min(palette.size(),ModuleParticles.LIMIT)));
    }
    @Override public Type<OrbParticleBurst> type(){return TYPE;}
    public static boolean selected(VirtualModule m) {
        return m.type().equals("energy_orb") && m.value("blastStyle")==5;
    }
    public static float radiusOf(VirtualModule m) {
        double r=m.value("blastVisualRadius");
        return (float)(r>0?r:m.value("blastRadius"));
    }
    public ParticleTravelPacket path(int index) {
        var entry=palette.get(index%palette.size());
        var end=ModuleSphereBlast.shell(center,radius,index,count);
        return new ParticleTravelPacket(entry.id(),center,end,ticks,Math.max(ticks+1,entry.ticks()),entry.size(),entry.color());
    }
    public void forEachPath(Consumer<ParticleTravelPacket> consumer) {
        if(palette.isEmpty() || !Double.isFinite(center.lengthSqr()))return;
        for(int i=0;i<count;i++)consumer.accept(path(i));
    }
    public void send(ServerLevel world) {
        if(palette.isEmpty())return;
        double range=96+radius;
        for(var player:world.players()) {
            if(player.connection!=null && SableBodyProbe.toWorld(world,player.position()).distanceToSqr(center)<=range*range
                    && player.connection.getConnection().channel()!=null
                    && NetworkRegistry.hasChannel(player.connection,TYPE.id()) && VisualBudget.allow(player,count))
                PacketDistributor.sendToPlayer(player,this);
        }
    }
}
