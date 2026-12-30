package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** One cosmetic event per impact. The visual radius never affects damage or chunk loading. */
public record OrbBurst(Vec3 center,int style,int color,float radius,int ticks) implements CustomPacketPayload {
    public static final Type<OrbBurst> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"orb_burst"));
    public static final StreamCodec<RegistryFriendlyByteBuf,OrbBurst> CODEC=StreamCodec.of((b,p)->{
        b.writeVec3(p.center);
        b.writeByte(p.style);
        b.writeInt(p.color);
        b.writeFloat(p.radius);
        b.writeByte(p.ticks);
    }, b->new OrbBurst(b.readVec3(),b.readUnsignedByte(),b.readInt(),b.readFloat(),b.readUnsignedByte()));

    @Override public Type<OrbBurst> type() { return TYPE; }

    public static OrbBurst of(VirtualModule m,Vec3 point,boolean reflected) {
        String key=m.value("blastTint")==1 ? "blastColor" : reflected ? "orbReturnColor" : "orbColor";
        var c=ModuleColors.packedVector(ModuleColors.packed(m,key));
        int rgb=(Math.round(c.x*255)<<16)|(Math.round(c.y*255)<<8)|Math.round(c.z*255);
        double radius=m.value("blastVisualRadius");
        return new OrbBurst(point,(int)m.value("blastStyle"),rgb,
                (float)(radius>0 ? radius : m.value("blastRadius")),(int)m.value("blastDuration"));
    }

    public boolean valid() {
        return style>=1 && style<=4 && ticks>=2 && ticks<=100 && radius>0 && radius<=64
                && Double.isFinite(center.lengthSqr());
    }

    public void send(ServerLevel world) {
        if (!valid()) return;
        double range=96+radius;
        for (var player:world.players()) {
            if (player.distanceToSqr(center)<=range*range && player.connection!=null
                    && player.connection.getConnection().channel()!=null
                    && NetworkRegistry.hasChannel(player.connection,TYPE.id()))
                PacketDistributor.sendToPlayer(player,this);
        }
    }
}
