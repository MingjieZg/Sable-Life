package dev.sablelife.module;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ModelTrail(PatternVisual effect,List<UUID> bodies) implements CustomPacketPayload {
    public static final int LIMIT=128;
    public static final Type<ModelTrail> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sablelife","model_trail"));
    public ModelTrail {
        bodies=List.copyOf(bodies);
        if(effect.pattern()!=15 || !effect.valid() || bodies.isEmpty() || bodies.size()>LIMIT
                || !bodies.getFirst().equals(effect.anchor().bodyId()) || new HashSet<>(bodies).size()!=bodies.size())
            throw new IllegalArgumentException("Invalid model trail");
    }
    public static final StreamCodec<RegistryFriendlyByteBuf,ModelTrail> CODEC=StreamCodec.of((buf,p)->{
        PatternVisual.CODEC.encode(buf,p.effect);
        buf.writeVarInt(p.bodies.size());
        p.bodies.forEach(buf::writeUUID);
    },buf->{
        var visual=PatternVisual.CODEC.decode(buf);
        int count=buf.readVarInt();
        if(count<1||count>LIMIT)throw new IllegalArgumentException("Invalid trail part count");
        var ids=new ArrayList<UUID>(count);
        for(int i=0;i<count;i++)ids.add(buf.readUUID());
        return new ModelTrail(visual,ids);
    });
    @Override public Type<ModelTrail> type(){return TYPE;}
}
