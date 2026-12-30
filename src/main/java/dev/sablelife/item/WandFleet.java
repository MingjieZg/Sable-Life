package dev.sablelife.item;

import dev.sablelife.SableLife;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.AuthoringRateLimit;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.ArrayList;
import java.util.List;

public final class WandFleet {
    private WandFleet() {}
    public static final int LIMIT = 16, GROUPS = 8;
    private static final String LEGACY = "SableLifeCommandCore", LIST = "SableLifeCommandCores";
    public static final int REFRESH=0, SELECT=1, GROUP=2, REMOVE=3, PICK=4;
    public static final int ACTIVE=0, INACTIVE=1, UNLOADED=2, OTHER_WORLD=3, DENIED=4, OVERRIDE=5;

    public static List<CompoundTag> read(ItemStack wand) {
        var data = wand.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var entries = new ArrayList<CompoundTag>();
        var list = data.getList(LIST, Tag.TAG_COMPOUND);
        if (!data.contains(LIST) && data.getCompound(LEGACY).hasUUID("Core")) entries.add(data.getCompound(LEGACY));
        for (int i=0; i<Math.min(list.size(), LIMIT); i++) {
            var row = list.getCompound(i);
            if (row.hasUUID("Core") && entries.stream().noneMatch(other -> same(other,row))) entries.add(row);
        }
        return entries;
    }
    static boolean same(CompoundTag a, CompoundTag b) {
        return a.getUUID("Core").equals(b.getUUID("Core")) && a.getString("Dimension").equals(b.getString("Dimension"));
    }
    static void store(ItemStack wand, List<CompoundTag> rows) {
        var list = new ListTag();
        rows.forEach(row -> list.add(row.copy()));
        int mask = CommandWandItem.enabledModulesMask(wand);
        CustomData.update(DataComponents.CUSTOM_DATA, wand, tag -> {
            tag.putInt(CommandWandItem.MODULES, mask);
            tag.put(LIST, list);
            if (rows.isEmpty()) tag.remove(LEGACY);
            else tag.put(LEGACY,rows.getFirst().copy());
        });
    }

    record Access(HeartBlockEntity core, int status) {}
    static Access resolve(ServerPlayer player, CompoundTag row) {
        var level = player.serverLevel();
        if (!row.getString("Dimension").equals(level.dimension().location().toString())) return new Access(null,OTHER_WORLD);
        var id = row.getUUID("Core");
        var core = row.getBoolean("Override") ? LoadedCoreIndex.find(level,id) : LoadedCoreIndex.findRemote(level,id);
        if (core == null) return new Access(null,UNLOADED);
        var lease = CoreOverride.active(core);
        if (lease != null || row.getBoolean("Override")) {
            if (lease == null || !lease.player().equals(player.getUUID())) return new Access(null,DENIED);
        } else if (!CoreRemoteItem.canAccess(player,core)) return new Access(null,DENIED);
        return new Access(core,!core.operational() ? INACTIVE : lease == null ? ACTIVE : OVERRIDE);
    }

    // Clients send only a bounded action against the roster already on the held item.
    public record Request(int slot,int revision,int action,int index,int value) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"wand_manage"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (b,r)->b.writeByte(r.slot).writeInt(r.revision).writeByte(r.action).writeByte(r.index).writeByte(r.value),
            b->new Request(b.readUnsignedByte(),b.readInt(),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte()));
        @Override public Type<Request> type(){return TYPE;}
    }
    public static final int NAME_LIMIT=24;
    private static final String NAMES="SableLifeGroupNames";

    public static String alias(ItemStack wand,int group) {
        String name=wand.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY)
                .copyTag().getCompound(NAMES).getString(Integer.toString(group));
        return validName(name) ? name.strip() : "";
    }

    private static boolean validName(String name) {
        return name.length()<=NAME_LIMIT && name.chars().noneMatch(c->Character.isISOControl(c) || c=='§');
    }

    public record Rename(int slot,int revision,int group,String name) implements CustomPacketPayload {
        public static final Type<Rename> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"wand_rename"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Rename> CODEC=StreamCodec.of(
                (b,r)->b.writeByte(r.slot).writeInt(r.revision).writeByte(r.group).writeUtf(r.name,NAME_LIMIT),
                b->new Rename(b.readUnsignedByte(),b.readInt(),b.readUnsignedByte(),b.readUtf(NAME_LIMIT)));
        @Override public Type<Rename> type(){return TYPE;}
    }

    public static void handle(ServerPlayer p,Rename r) {
        var wand=p.getMainHandItem();
        if(!canEdit(p,r.slot) || r.group<1 || r.group>GROUPS || !validName(r.name)
                || read(wand).hashCode()!=r.revision) return;
        CustomData.update(DataComponents.CUSTOM_DATA,wand,tag->{
            var names=tag.getCompound(NAMES);
            String key=Integer.toString(r.group);
            if(r.name.isBlank()) names.remove(key);
            else names.putString(key,r.name.strip());
            if(names.isEmpty()) tag.remove(NAMES);
            else tag.put(NAMES,names);
        });
        p.inventoryMenu.broadcastChanges();
    }

    public record Info(String name,int status,int hp,int max) {}
    public record Snapshot(int slot,int revision,List<Info> rows) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"wand_status"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,s)->{
            if(s.rows.size()>LIMIT) throw new IllegalArgumentException("Too many wand bindings");
            b.writeByte(s.slot).writeInt(s.revision).writeByte(s.rows.size());
            for(var r:s.rows) b.writeUtf(r.name,128).writeByte(r.status).writeInt(r.hp).writeInt(r.max);
        },b->{
            int slot=b.readUnsignedByte(),revision=b.readInt(),n=b.readUnsignedByte();
            if(n>LIMIT)throw new IllegalArgumentException("Too many wand bindings");
            var rows=new ArrayList<Info>();
            for(int i=0;i<n;i++)rows.add(new Info(b.readUtf(128),b.readUnsignedByte(),b.readInt(),b.readInt()));
            return new Snapshot(slot,revision,rows);
        });
        @Override public Type<Snapshot> type(){return TYPE;}
    }

    public static boolean edit(List<CompoundTag> rows,Request r) {
        if (r.revision!=rows.hashCode() || r.index<0 || r.value<0) return false;
        if (r.action==PICK) {
            if(r.index!=0 || r.value>GROUPS+1) return false;
            // 0 = all, 1..GROUPS = exact group, GROUPS + 1 = clear.
            for(var row:rows) row.putBoolean("Off", r.value!=0 && (r.value>GROUPS || row.getInt("Group")!=r.value));
            return true;
        }
        if(r.index>=rows.size())return false;
        var row=rows.get(r.index);
        if(r.action==SELECT && r.value<=1) row.putBoolean("Off",r.value==0);
        else if(r.action==GROUP && r.value<=GROUPS) row.putInt("Group",r.value);
        else if(r.action==REMOVE && r.value==0) rows.remove(r.index);
        else return false;
        return true;
    }

    private static boolean canEdit(ServerPlayer p,int slot) {
        return p.getMainHandItem().getItem() instanceof CommandWandItem && p.getInventory().selected==slot
                && p.isAlive() && !p.isSpectator() && p.containerMenu==p.inventoryMenu
                && !MarkingSessions.isMarking(p) && AuthoringRateLimit.allow(p,4);
    }

    public static void handle(ServerPlayer p,Request r) {
        var wand=p.getMainHandItem();
        if (!canEdit(p,r.slot)) return;
        var rows=read(wand);
        if(r.action!=REFRESH && edit(rows,r)) {
            store(wand,rows);
            p.inventoryMenu.broadcastChanges();
        }
        var info=new ArrayList<Info>();
        for(var row:rows){
            var access=resolve(p,row);
            var core=access.core();
            String name=core==null ? row.getString("Name") : core.displayName().getString();
            info.add(new Info(net.minecraft.util.StringUtil.truncateStringIfNecessary(name,128,false),access.status(),
                    core==null?0:(int)Math.ceil(core.health().current()),core==null?0:(int)Math.ceil(core.health().maximum())));
        }
        PacketDistributor.sendToPlayer(p,new Snapshot(r.slot,rows.hashCode(),info));
    }
}
