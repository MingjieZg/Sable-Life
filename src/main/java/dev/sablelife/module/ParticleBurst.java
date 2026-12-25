package dev.sablelife.module;

import dev.sablelife.SableLife;
import dev.sablelife.attack.ContactBox;
import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;

/** Versioned, bounded visual data only. No anchors, module NBT or player identity. */
public record ParticleBurst(Vec3 start, Vec3 end, Quaterniond before, Quaterniond after, Vec3 half,
                            Vec3 forward, long seed, double spin, int count, List<ModuleParticles.Entry> entries,
                            float[] values, SurfaceSpread spread) implements CustomPacketPayload {
    public static final Type<ParticleBurst> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"particle_burst_v1"));
    private static final List<String> KEYS=List.of("particlePattern","particleRadius","particleLength",
            "particleRingHeight","particleDistribution","particleFill","particleLineMode","particlePropagation",
            "particleSpeed","drift","particleStartRadius","particleEndRadius","particleArcAngle","particleTurns",
            "particleStartSize","particleEndSize","particleAccel","particleGravity","particleNoise");
    public static final StreamCodec<RegistryFriendlyByteBuf,ParticleBurst> CODEC=StreamCodec.of(ParticleBurst::write,ParticleBurst::read);

    public ParticleBurst {
        entries=List.copyOf(entries);
        if(entries.isEmpty() || entries.size()>ModuleParticles.LIMIT || count<1 || count>256/entries.size()
                || values.length!=KEYS.size() || !Double.isFinite(start.lengthSqr()+end.lengthSqr()+half.lengthSqr()+spin)
                || start.distanceToSqr(end)>64.001 || !(Math.abs(forward.lengthSqr()-1)<.001)
                || !(Math.abs(before.lengthSquared()-1)<.001 && Math.abs(after.lengthSquared()-1)<.001))
            throw new IllegalArgumentException("Invalid particle burst");
        for(var e:entries) if(e.id().length()>80 || ResourceLocation.tryParse(e.id())==null)
            throw new IllegalArgumentException("Invalid particle id");
        for(float v:values) if(!Float.isFinite(v)) throw new IllegalArgumentException("Invalid particle field");
    }

    @Override public Type<ParticleBurst> type() { return TYPE; }

    private static void write(RegistryFriendlyByteBuf b,ParticleBurst p) {
        b.writeVec3(p.start); b.writeVec3(p.end);
        for(var q:List.of(p.before,p.after)) b.writeFloat((float)q.x).writeFloat((float)q.y).writeFloat((float)q.z).writeFloat((float)q.w);
        b.writeVec3(p.half); b.writeVec3(p.forward);
        b.writeLong(p.seed).writeDouble(p.spin);
        b.writeVarInt(p.count); b.writeByte(p.entries.size());
        for(var e:p.entries) {
            b.writeUtf(e.id(),80); b.writeVarInt(e.ticks());
            b.writeFloat(e.size()).writeInt(e.color());
        }
        for(float v:p.values)b.writeFloat(v);
        p.spread.write(b);
    }

    private static Quaterniond quaternion(RegistryFriendlyByteBuf b) {
        return new Quaterniond(b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat()).normalize();
    }

    private static ParticleBurst read(RegistryFriendlyByteBuf b) {
        Vec3 start=b.readVec3(),end=b.readVec3();
        Quaterniond before=quaternion(b),after=quaternion(b);
        Vec3 half=b.readVec3(),forward=b.readVec3();
        long seed=b.readLong();
        double spin=b.readDouble();
        int count=b.readVarInt(), types=b.readUnsignedByte();
        if(types<1 || types>ModuleParticles.LIMIT || count<1 || count>256/types)
            throw new IllegalArgumentException("Invalid particle count");
        var entries=new ArrayList<ModuleParticles.Entry>(types);
        for(int i=0;i<types;i++)entries.add(new ModuleParticles.Entry(b.readUtf(80),b.readVarInt(),b.readFloat(),b.readInt()));
        var values=new float[KEYS.size()];
        for(int i=0;i<values.length;i++)values[i]=b.readFloat();
        return new ParticleBurst(start,end,before,after,half,forward,seed,spin,count,entries,values,SurfaceSpread.read(b));
    }

    public VirtualModule pattern() {
        var m=new VirtualModule("particles");
        for(int i=0;i<values.length;i++)m.edit(KEYS.get(i),values[i],"");
        return m;
    }

    public static ParticleBurst create(VirtualModule m, ParticlePattern.Frame frame, Vec3 start,
                                       Quaterniond before,int count,long seed,long tick) {
        var values=new float[KEYS.size()];
        for(int i=0;i<values.length;i++)values[i]=(float)m.value(KEYS.get(i));
        double spin=m.value("particlePattern")>=3 ? Math.toRadians((tick*m.value("particleSpin")/20)%360) : 0;
        return new ParticleBurst(start,frame.center(),before,frame.rotation(),frame.half(),frame.forward(),
                seed,spin,count,m.particleEntries(),values,SurfaceSpread.of(m));
    }

    public static void send(ServerLevel world, VirtualModule m, ParticlePattern.Frame frame, Vec3 start,
                            Quaterniond before,int count,ServerPlayer only) {
        if (count==0 || m.particles().isEmpty()) return;
        ParticleBurst packet=null;
        for(var player:only==null?world.players():List.of(only)) {
            if(player.connection==null || player.connection.getConnection().channel()==null || player.position().distanceToSqr(frame.center())>512*512) continue;
            if((count*m.particles().size()<=3 && m.value("particlePattern")<5
                    && m.value("particleStartSize")==1 && m.value("particleEndSize")==1
                    && m.value("particleSpin")==0 && m.value("particleNoise")==0
                    && m.value("particleGravity")==0 && m.value("particleAccel")==0)
                    || !NetworkRegistry.hasChannel(player.connection,TYPE.id())) {
                if(m.value("particlePattern")<5) legacy(world,m,frame,start,before,count,player);
                continue;
            }
            if(!VisualBudget.allow(player,count*m.particles().size())) continue;
            if(packet==null)packet=create(m,frame,start,before,count,world.random.nextLong(),world.getGameTime());
            PacketDistributor.sendToPlayer(player,packet);
        }
    }

    private static void legacy(ServerLevel world,VirtualModule m,ParticlePattern.Frame frame,Vec3 start,
                               Quaterniond before,int count,ServerPlayer player) {
        for(var entry:m.particleEntries())for(int i=0;i<count;i++) {
            double t=(i+1.)/count;
            var rotation=new Quaterniond(before).slerp(frame.rotation(),t);
            var center=start.lerp(frame.center(),t);
            if(ParticlePattern.travels(m)) {
                ParticlePattern.emit(world,m,entry,center,rotation,frame.forward(),i,count,world.random,player);
            } else if(VisualBudget.allow(player,1)) {
                var offset=ParticlePattern.sample(m,frame.half(),frame.forward(),i,count,world.random);
                var pos=center.add(ContactBox.rotate(rotation,offset));
                var velocity=ParticlePattern.velocity(m,rotation,frame.forward(),world.random);
                PacketDistributor.sendToPlayer(player,new ModuleNetworking.ParticleVisual(entry.id(),pos,0,velocity,1,
                        entry.ticks(),entry.size(),entry.color()));
            }
        }
    }
}
