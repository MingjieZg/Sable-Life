package dev.sablelife.module;

import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A bounded cosmetic birth. Following uses the already synchronized Sable render pose. */
public record PatternVisual(ResourceLocation dimension,UUID id,ModuleAnchor anchor,Vec3 point,Vec3 normal,Vec3 up,
        float startDistance,float size,float speed,int duration,int rgb,int pattern,int symbol,boolean follow,float range)
        implements CustomPacketPayload {
    public static final List<String> SYMBOLS=List.of("!","?","!!","?!","+","...");
    public static final int PATTERNS=19,MAX_EFFECTS=32;
    public static final Type<PatternVisual> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"pattern_visual"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PatternVisual> CODEC=StreamCodec.of((b,p)->{
        b.writeResourceLocation(p.dimension);b.writeUUID(p.id);b.writeUUID(p.anchor.bodyId());
        b.writeBlockPos(p.anchor.offset());b.writeEnum(p.anchor.face());point(b,p.point);point(b,p.normal);point(b,p.up);
        b.writeFloat(p.startDistance);b.writeFloat(p.size);b.writeFloat(p.speed);b.writeVarInt(p.duration);
        b.writeInt(p.rgb);b.writeVarInt(p.pattern);b.writeVarInt(p.symbol);b.writeBoolean(p.follow);b.writeFloat(p.range);
    },b->new PatternVisual(b.readResourceLocation(),b.readUUID(),new ModuleAnchor(b.readUUID(),b.readBlockPos(),b.readEnum(Direction.class)),
            point(b),point(b),point(b),b.readFloat(),b.readFloat(),b.readFloat(),b.readVarInt(),b.readInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readFloat()));
    private static void point(RegistryFriendlyByteBuf b,Vec3 p){b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);}
    private static Vec3 point(RegistryFriendlyByteBuf b){return new Vec3(b.readDouble(),b.readDouble(),b.readDouble());}
    public boolean valid(){
        return dimension!=null&&id!=null&&anchor!=null&&anchor.bodyId()!=null&&anchor.face()!=null
                &&Math.abs((long)anchor.offset().getX())<=4096&&Math.abs((long)anchor.offset().getY())<=4096&&Math.abs((long)anchor.offset().getZ())<=4096
                &&point!=null&&Double.isFinite(point.lengthSqr())&&Math.abs(point.x)<=30000000&&Math.abs(point.z)<=30000000&&Math.abs(point.y)<=30000000
                &&normal!=null&&Double.isFinite(normal.lengthSqr())&&normal.lengthSqr()>.9&&normal.lengthSqr()<1.1
                &&up!=null&&Double.isFinite(up.lengthSqr())&&up.lengthSqr()>.9&&up.lengthSqr()<1.1&&Math.abs(up.dot(normal))<.01
                &&Float.isFinite(startDistance)&&startDistance>=0&&startDistance<=128
                &&Float.isFinite(size)&&size>=.1&&size<=32&&Float.isFinite(speed)&&speed>=.1&&speed<=8
                &&duration>=1&&duration<=1200&&pattern>=0&&pattern<PATTERNS&&pattern!=8&&pattern!=9&&pattern!=ModuleFields.RETIRED_PATTERN-2&&symbol>=0&&symbol<SYMBOLS.size()
                &&rgb>=0&&rgb<=0xFFFFFF&&Float.isFinite(range)&&range>=1&&range<=256;
    }
    // Shields have no text symbol. Use the existing variant slot so packet sizes stay unchanged.
    private static int variant(VirtualModule module) {
        if (SurfaceFieldSettings.isDeployableShield(module) || module.value("shockPattern")==SphericalShield.PATTERN)
            return module.value("shieldGlow")==1 ? 0 : 1;
        return (int)module.value("visualSymbol");
    }
    public boolean animatedShield() {
        return (pattern==ShieldVisualPacket.GEOMETRY_PATTERN || pattern==SphericalShield.PATTERN-2) && symbol==0;
    }
    public static boolean paired(VirtualModule m) {
        return m.type().equals("visual_shockwave") && m.value("shockContact")==0
                && (m.value("shockPattern")==18 || m.value("shockPattern")==19);
    }
    public static PatternVisual create(HeartBlockEntity core,VirtualModule module,Vec3 contact){
        return create(core,module,contact,UUID.randomUUID());
    }
    static PatternVisual create(HeartBlockEntity core, VirtualModule module, Vec3 contact, UUID id) {
        var anchor=module.anchors().getFirst();var body=anchor.body(core);
        double start=paired(module)&&module.anchors().size()==2?0:module.value("visualStart");
        var local=ModuleHealthBar.localPoint(anchor,body,start);
        var point=body.logicalPose().transformPosition(local);
        var normal=body.logicalPose().transformPosition(local.add(Vec3.atLowerCornerOf(anchor.face().getNormal()))).subtract(point).normalize();
        var localNormal=Vec3.atLowerCornerOf(anchor.face().getNormal());
        var localRight=localNormal.cross(Math.abs(localNormal.y)>.9?new Vec3(0,0,1):new Vec3(0,1,0)).normalize();
        var up=body.logicalPose().transformPosition(local.add(localNormal.cross(localRight))).subtract(point).normalize();
        boolean follow=contact==null&&module.value("visualPlacement")==0;
        float size=(float)module.value(module.value("shockPattern")==SphericalShield.PATTERN ? "sphereRadius" : "visualSize");
        // For rays only, a following frame travels in rigid-body coordinates.
        // The mesh spans three radii, so its tip stays on the second face.
        if (module.value("shockPattern")==18 || module.value("shockPattern")==19) {
            if (paired(module) && module.anchors().size()==2) {
                var end=module.anchors().get(1);
                if(end.bodyId().equals(anchor.bodyId())){
                    Vec3 delta=ModuleHealthBar.localPoint(end,body,0).subtract(local);
                    if(delta.length()>=.3 && delta.length()<=96){
                        size=(float)(delta.length()/3);
                        localNormal=delta.normalize();
                    }
                }
            }
            var right=localNormal.cross(Math.abs(localNormal.y)>.9?new Vec3(0,0,1):new Vec3(0,1,0)).normalize();
            var localUp=localNormal.cross(right);
            normal=follow?localNormal:body.logicalPose().transformPosition(local.add(localNormal)).subtract(point).normalize();
            up=follow?localUp:body.logicalPose().transformPosition(local.add(localUp)).subtract(point).normalize();
        }
        var color=ModuleColors.vector(module,"visualColor");
        int rgb=(Math.round(color.x*255)<<16)|(Math.round(color.y*255)<<8)|Math.round(color.z*255);
        return new PatternVisual(core.getLevel().dimension().location(),id,anchor,
                contact==null?point:contact.add(normal.scale(.025)),normal,up,(float)start,
                size,(float)module.value("visualSpeed"),(int)module.value("visualTime"),rgb,
                (int)module.value("shockPattern")-2,variant(module),follow,(float)module.value("shockRange"));
    }
    @Override public Type<PatternVisual> type(){return TYPE;}
}
