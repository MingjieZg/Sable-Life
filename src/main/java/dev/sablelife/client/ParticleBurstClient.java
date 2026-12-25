package dev.sablelife.client;

import dev.sablelife.attack.ContactBox;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;
import org.joml.Quaterniond;

/** Expand one server emission locally; no client result is used by combat. */
public final class ParticleBurstClient {
    public static void receive(ParticleBurst packet) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || mc.player.position().distanceToSqr(packet.end())>512*512)return;
        var m=packet.pattern();
        var rng=RandomSource.create(packet.seed());
        boolean travel=ParticlePattern.travels(m);
        int count=packet.count();
        if(travel && packet.spread().distance()>0) {
            count=SpreadBudget.samples(mc.level,count,packet.entries().size());
        }
        boolean fixed=packet.start().equals(packet.end()) && packet.before().equals(packet.after());
        var forward=packet.forward();
        var finalRotation=new Quaterniond(packet.after()).rotateAxis(packet.spin(),forward.x,forward.y,forward.z);
        for(var style:packet.entries()) {
            var type=ModuleParticles.options(style);
            if(type==null)continue;
            for(int i=0;i<count;i++) {
                double t=(i+1.)/count;
                var center=fixed?packet.end():packet.start().lerp(packet.end(),t);
                var rotation=fixed?finalRotation:new Quaterniond(packet.before()).slerp(packet.after(),t)
                        .rotateAxis(packet.spin(),forward.x,forward.y,forward.z);
                var curve=travel?ParticleCurve.create(m,style,center,rotation,forward,i,count,rng):null;
                var point=travel?curve.point(0):center.add(ContactBox.rotate(rotation,
                        ParticlePattern.sample(m,packet.half(),forward,i,count,rng)));
                var velocity=travel?net.minecraft.world.phys.Vec3.ZERO:ParticlePattern.velocity(m,rotation,forward,rng);
                var p=mc.particleEngine.createParticle(type,point.x,point.y,point.z,velocity.x,velocity.y,velocity.z);
                if(p==null)continue;
                ParticleVisualClient.color(p,style);
                float start=(float)m.value("particleStartSize"), end=(float)m.value("particleEndSize");
                p.scale(style.size()*start);
                if(travel) {
                    int life=style.ticks()==0?curve.ticks()+1:Math.min(style.ticks(),curve.ticks()+1);
                    ((ParticleTravel)p).sablelife$animate(curve,packet.spread(),life,end/start);
                } else {
                    if(style.ticks()>0)p.setLifetime(style.ticks());
                    if(start!=end)((ParticleTravel)p).sablelife$animate(null,SurfaceSpread.OFF,0,end/start);
                }
            }
        }
    }
    private ParticleBurstClient() {}
}
