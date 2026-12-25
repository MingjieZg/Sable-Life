package dev.sablelife.module;

import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.SableLife;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public record HeatHaze(ResourceLocation dimension, UUID id, ModuleAnchor anchor, float width, float height, float depth,
                       float speed, float strength, float range, SpriteVisual.Phase phase) implements AttachedVisual {
    public static final int PATTERN = 11;
    public static final Type<HeatHaze> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"heat_volume"));
    public static final StreamCodec<RegistryFriendlyByteBuf,HeatHaze> CODEC = StreamCodec.of((b,p)->{
        b.writeResourceLocation(p.dimension); b.writeUUID(p.id); b.writeUUID(p.anchor.bodyId());
        b.writeBlockPos(p.anchor.offset()); b.writeEnum(p.anchor.face());
        b.writeFloat(p.width); b.writeFloat(p.height); b.writeFloat(p.depth); b.writeFloat(p.speed); b.writeFloat(p.strength); b.writeFloat(p.range); b.writeEnum(p.phase);
    }, b->new HeatHaze(b.readResourceLocation(),b.readUUID(),
            new ModuleAnchor(b.readUUID(),b.readBlockPos(),b.readEnum(Direction.class)),
            b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readEnum(SpriteVisual.Phase.class)));

    @Override public Type<HeatHaze> type() { return TYPE; }

    @Override public boolean valid() {
        var p=anchor.offset();
        return Math.abs((long)p.getX())<=4096 && Math.abs((long)p.getY())<=4096 && Math.abs((long)p.getZ())<=4096
                && width>=.1F && width<=32 && height>=.1F && height<=32 && depth>=.1F && depth<=32 && speed>=.1F && speed<=8 && strength>=0 && strength<=1 && range>=1 && range<=256;
    }

    @Override public Vec3 localPoint(SubLevel body) { return anchor.position(body).getCenter().add(0,.5,0); }
    @Override public HeatHaze close() { return new HeatHaze(dimension,id,anchor,width,height,depth,speed,strength,range,SpriteVisual.Phase.CLOSE); }
}
