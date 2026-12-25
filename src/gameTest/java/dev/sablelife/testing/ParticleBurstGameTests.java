package dev.sablelife.testing;

import dev.sablelife.module.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("sablelife_particle_tests")
@PrefixGameTestTemplate(false)
public final class ParticleBurstGameTests {
    @GameTest(template="combat")
    public static void motionAndBounds(GameTestHelper h) {
        var m=new VirtualModule("particles");
        m.editParticle("add","minecraft:smoke");
        m.edit("particlePattern",5,"");
        m.edit("particleLength",20,"");
        m.edit("particleSpeed",1,"");
        m.edit("particleEndRadius",0,"");
        m.edit("particleAccel",100,"");
        m.edit("particleGravity",1,"");
        m.edit("particleStartSize",.25,"");
        m.edit("particleEndSize",3,"");
        m.edit("particleAngleY",90,"");
        var saved=VirtualModule.load(m.save());
        h.assertTrue(saved.value("particleStartSize")==.25 && saved.value("particleEndSize")==3,"scale");
        var rot=new org.joml.Quaterniond().rotateY(Math.toRadians(saved.value("particleAngleY")));
        var forward=new Vec3(0,0,1);
        var frame=new ParticlePattern.Frame(Vec3.ZERO,rot,Vec3.ZERO,forward);
        var trajectory=ParticleCurve.create(saved,saved.particleEntries().getFirst(),Vec3.ZERO,rot,forward,0,1,net.minecraft.util.RandomSource.create(7));
        h.assertTrue(trajectory.point(10).distanceTo(new Vec3(5,-.125,0))<.0001,"acceleration and gravity");
        saved.edit("particlePattern",8,"");
        saved.edit("particleTurns",-16,"");
        saved.edit("particleNoise",.5,"");
        saved.editParticle("add","minecraft:flame");
        var burst=ParticleBurst.create(saved,frame,Vec3.ZERO,rot,128,32,1);
        h.assertTrue(burst.entries().size()==2,"two styles");
        var curve=ParticleCurve.create(burst.pattern(),burst.entries().getFirst(),Vec3.ZERO,rot,forward,0,1,net.minecraft.util.RandomSource.create(2));
        h.assertTrue(curve.ticks()>=128 && curve.twist()<0 && curve.noise()==.5,"helix sampling");
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            ParticleBurst.CODEC.encode(buf,burst);
            var decoded=ParticleBurst.CODEC.decode(buf);
            h.assertTrue(decoded.entries().equals(burst.entries()) && decoded.pattern().value("particleTurns")==-16,"multi-type codec");
            buf.clear();
            ParticleBurst.CODEC.encode(buf,burst);
            buf.writerIndex(buf.writerIndex()-20);
            boolean rejected=false;
            try {ParticleBurst.CODEC.decode(buf);}
            catch(IndexOutOfBoundsException | IllegalArgumentException expected){rejected=true;}
            h.assertTrue(rejected,"truncated packet");
        } finally {buf.release();}
        h.succeed();
    }

    @GameTest(template="combat")
    public static void patternsAndCodec(GameTestHelper h) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            var m=new VirtualModule("particles");
            m.editParticle("add","minecraft:smoke");
            m.edit("density",999,"");
            h.assertTrue(m.value("density")==128,"density limit");
            var rot=new org.joml.Quaterniond().rotateY(.4);
            var frame=new ParticlePattern.Frame(Vec3.ZERO,rot,Vec3.ZERO,new Vec3(0,-1,0));
            m.edit("surfaceSpread",1,"");
            m.edit("spreadDistance",128,"");
            m.edit("particleSpin",90,"");
            m.edit("particleLength",16,"");
            m.edit("particleSpeed",2,"");
            for(int shape=0;shape<12;shape++) for(int mode=0;mode<3;mode++){
                m.edit("particlePattern",shape,"");
                m.edit("particlePropagation",mode,"");
                var packet=ParticleBurst.create(m,frame,Vec3.ZERO,rot,128,42,20);
                buf.clear();
                ParticleBurst.CODEC.encode(buf,packet);
                int bytes=buf.readableBytes();
                var read=ParticleBurst.CODEC.decode(buf);
                var copy=read.pattern();
                h.assertTrue(!buf.isReadable() && read.count()==128 && read.spread().distance()==128
                    && copy.value("particlePattern")==shape && read.seed()==42,"codec "+shape);
                if(shape>=3)h.assertTrue(Math.abs(read.spin()-Math.PI/2)<1e-6,"spin");
                var rng=net.minecraft.util.RandomSource.create(read.seed());
                for(int i=0;i<128;i++) {
                    if(ParticlePattern.travels(copy)){
                        var path=ParticleCurve.create(copy,read.entries().getFirst(),Vec3.ZERO,rot,frame.forward(),i,128,rng);
                        var end=path.point(path.ticks());
                        h.assertTrue(Double.isFinite(end.lengthSqr()+path.point(0).lengthSqr()),"finite "+shape);
                        if(shape==5) h.assertTrue(Math.abs(end.y+16)<1e-5 && Math.abs(end.horizontalDistance()-3)<1e-5,"cone");
                        if(shape==11) h.assertTrue(end.y<=.0001,"hemisphere");
                    }else{
                        var p=ParticlePattern.sample(copy,frame.half(),frame.forward(),i,128,rng);
                        h.assertTrue(Double.isFinite(p.lengthSqr()),"placed "+shape);
                    }
                }
                if(shape==2&&mode==1){
                    buf.clear();
                    for(int i=0;i<128;i++)ParticleTravelPacket.CODEC.encode(buf,ParticlePattern.travel(m,read.entries().getFirst(),Vec3.ZERO,rot,frame.forward(),i,128,rng));
                    System.out.println("PARTICLE_BYTES legacy="+buf.readableBytes()+" burst="+bytes);
                    h.assertTrue(bytes*10<buf.readableBytes(),"payload reduction");
                }
            }
            for(int n:new int[]{0,257}){
                boolean invalid=false;
                try {ParticleBurst.create(m,frame,Vec3.ZERO,rot,n,42,20);}
                catch(IllegalArgumentException ex){invalid=true;}
                h.assertTrue(invalid,"bad count "+n);
            }
        } finally {buf.release();}
        h.succeed();
    }
}
