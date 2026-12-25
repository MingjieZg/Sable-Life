package dev.sablelife.boss;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import java.util.UUID;
import static dev.sablelife.boss.BossDesign.Option.vanillaColor;

/** The server owns visibility. Vanilla add, progress, name and removal always remain authoritative. */
public final class BossPresentation {
    public static final String TAG="BossAppearance";
    private BossDesign design=BossDesign.vanilla(BossEvent.BossBarColor.RED.ordinal());
    private String json=design.encode();
    private UUID revision=UUID.randomUUID();
    private Tag unreadable;
    private boolean dirty,advertised;
    private float previous,previousMax;

    public UUID revision(){return revision;}
    public BossDesign design(){return design;}
    public boolean valid(){return unreadable==null;}
    public String json(){return json;}

    public void set(BossDesign value) {
        String encoded=value.encode();
        design=value;
        json=encoded;
        revision=UUID.randomUUID();
        dirty=advertised || design.custom();
        unreadable=null;
    }
    public void load(CompoundTag tag,BossEvent.BossBarColor legacy) {
        if (!tag.contains(TAG)) {set(BossDesign.vanilla(legacy.ordinal()));return;}
        try {
            set(BossDesign.decode(tag.getString(TAG)));
        } catch(IllegalArgumentException invalid) {
            set(BossDesign.vanilla(legacy.ordinal()));
            unreadable=tag.get(TAG).copy();
            LogUtils.getLogger().warn("Unsupported BossAppearance data retained. Using legacy boss bar.");
        }
    }
    public void save(CompoundTag tag) {
        if(unreadable!=null) tag.put(TAG,unreadable.copy());
        else if(design.custom() || design.distance()!=64) tag.putString(TAG,json);
    }
    public BossEvent.BossBarColor color() {
        return BossEvent.BossBarColor.values()[design.normal().get(vanillaColor)];
    }

    public void joined(ServerBossEvent bar,ServerPlayer player,float current,float max) {
        if(!dirty && design.custom()) new BossPackets.Sync(bar.getId(),current,max,json).send(player);
    }
    public void changed(ServerBossEvent bar,float current,float max) {
        if(dirty) {
            var packet=design.custom()?new BossPackets.Sync(bar.getId(),current,max,json):remove(bar);
            for(var player:bar.getPlayers()) packet.send(player);
            advertised=design.custom();
            dirty=false;
        } else if(design.needsAmounts() && (previous!=current || previousMax!=max) && !bar.getPlayers().isEmpty()) {
            var packet=new BossPackets.Sync(bar.getId(),current,max,"");
            for(var player:bar.getPlayers()) packet.send(player);
        }
        previous=current;
        previousMax=max;
    }
    private static BossPackets.Sync remove(ServerBossEvent bar) {
        return new BossPackets.Sync(bar.getId(),0,0,"");
    }
    public void left(ServerBossEvent bar,ServerPlayer player) {
        if(advertised) remove(bar).send(player);
    }
}
