package dev.sablelife.module;

import dev.sablelife.SableLife;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.function.IntPredicate;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A per-viewer snapshot. Node indices refer to the dashboard at the same revision. */
public record ModuleGraphPacket(int container, int revision, int offset, int total, byte[] bytes)
        implements CustomPacketPayload {
    public static final Type<ModuleGraphPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"module_graph"));
    public static final int PAGE = 60 * 1024, MAX = 4 * 1024 * 1024;
    public static final StreamCodec<RegistryFriendlyByteBuf,ModuleGraphPacket> CODEC = StreamCodec.of(
        (b,p) -> b.writeVarInt(p.container).writeVarInt(p.revision).writeVarInt(p.offset).writeVarInt(p.total).writeByteArray(p.bytes),
        b -> new ModuleGraphPacket(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readByteArray(PAGE)));
    public ModuleGraphPacket {
        if(total<0 || total>MAX || offset<0 || offset>total || bytes.length!=Math.min(PAGE,total-offset))
            throw new IllegalArgumentException("Invalid graph page");
    }
    @Override public Type<ModuleGraphPacket> type(){return TYPE;}

    public static List<ModuleGraphPacket> pages(int container,int revision,List<VirtualModule> modules,
            List<ModuleConnections.Link> links,List<ModuleConnections.Endpoint> endpoints,IntPredicate receiving) {
        var ids=new HashMap<UUID,Integer>();
        for(var m:modules) ids.put(m.id(),ids.size());
        var b=new FriendlyByteBuf(Unpooled.buffer(4096,MAX+4096));
        try {
            b.writeVarInt(modules.size());
            // Actions appear in execution order. Write the move name once and one index per action.
            int source=-1, move=-1, countAt=-1, count=0;
            for(var link:links){
                if(b.writerIndex()>MAX) return failure(container,revision);
                int from=ids.get(link.from());
                int to=ids.computeIfAbsent(link.to(),k->ids.size());
                if(to>=65536) return failure(container,revision);
                if(link.move()>=0){
                    if(source!=from || move!=link.move()){
                        b.writeByte(1).writeVarInt(from).writeVarInt(link.move()).writeUtf(link.detail(),256);
                        countAt=b.writerIndex();
                        b.writeByte(0);
                        count=0;
                        source=from;
                        move=link.move();
                    }
                    b.setByte(countAt,++count);
                    b.writeVarInt(to);
                } else {
                    b.writeByte(2).writeVarInt(from).writeVarInt(to).writeUtf(link.kind(),32).writeUtf(link.detail(),256);
                }
            }
            for(var e:endpoints){
                if(b.writerIndex()>MAX) return failure(container,revision);
                b.writeByte(3).writeVarInt(ids.get(e.module())).writeVarInt(e.channel())
                        .writeBoolean(e.output()).writeBoolean(e.external(receiving.test(e.channel())));
            }
            if(b.writerIndex()>MAX) return failure(container,revision);
            var result=new ArrayList<ModuleGraphPacket>();
            int size=b.readableBytes();
            while(b.isReadable()){
                int start=b.readerIndex();
                byte[] chunk=new byte[Math.min(PAGE,b.readableBytes())];
                b.readBytes(chunk);
                result.add(new ModuleGraphPacket(container,revision,start,size,chunk));
            }
            return result;
        } finally {b.release();}
    }
    static List<ModuleGraphPacket> failure(int container,int revision){
        return List.of(new ModuleGraphPacket(container,revision,0,0,new byte[0]));
    }
}
