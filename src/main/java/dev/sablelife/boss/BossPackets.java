package dev.sablelife.boss;

import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartSettingsMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import java.util.UUID;

public final class BossPackets {
    private BossPackets() {}

    public record Edit(int menu, UUID revision, String json) implements CustomPacketPayload {
        public static final Type<Edit> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"boss_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC=StreamCodec.of(
            (out,p)->out.writeVarInt(p.menu).writeUUID(p.revision).writeUtf(p.json,BossDesign.MAX_TEXT),
            in->new Edit(in.readVarInt(),in.readUUID(),in.readUtf(BossDesign.MAX_TEXT)));
        @Override public Type<Edit> type(){return TYPE;}
    }

    /** Empty design is an amount update, or removal when maximum is zero. */
    public record Sync(UUID id,float current,float maximum,String json) implements CustomPacketPayload {
        public static final Type<Sync> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"boss_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Sync> CODEC=StreamCodec.of(
            (out,p)->{out.writeUUID(p.id);out.writeFloat(p.current);out.writeFloat(p.maximum);out.writeUtf(p.json,BossDesign.MAX_TEXT);},
            in->new Sync(in.readUUID(),in.readFloat(),in.readFloat(),in.readUtf(BossDesign.MAX_TEXT)));
        @Override public Type<Sync> type(){return TYPE;}
        public void send(ServerPlayer player) {
            if(player.connection!=null && NetworkRegistry.hasChannel(player.connection,TYPE.id()))
                PacketDistributor.sendToPlayer(player,this);
        }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.optional().playToServer(Edit.TYPE,Edit.CODEC,(p,ctx)->{
            var player=ctx.player();
            if(player.containerMenu instanceof HeartSettingsMenu menu && menu.containerId==p.menu)
                menu.applyBossDesign(player,p.revision,p.json);
        });
        registrar.optional().playToClient(Sync.TYPE,Sync.CODEC,
                (p,ctx)->dev.sablelife.client.BossOverlayClient.receive(p));
    }
}
