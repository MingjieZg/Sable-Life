package dev.sablelife.mixin;

import dev.sablelife.client.ParticleTravel;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;

@Mixin(Particle.class)
public abstract class ParticleTravelMixin implements ParticleTravel {
    @Shadow protected double xo,yo,zo,xd,yd,zd;
    @Shadow protected float gravity,friction,alpha;
    @Shadow protected int age,lifetime;
    @Shadow public abstract Particle scale(float amount);
    @Unique private dev.sablelife.module.ParticleCurve sablelife$curve;
    @Unique private float sablelife$scale, sablelife$endScale;
    @Override public void sablelife$animate(dev.sablelife.module.ParticleCurve path,
                                          dev.sablelife.module.SurfaceSpread spread,int life,float endScale) {
        sablelife$scale=1;
        sablelife$endScale=endScale;
        if (path==null) return;
        var start=path.point(0);
        sablelife$travel(start,path.point(path.ticks()),path.ticks(),life);
        sablelife$curve=path;
        if(spread.distance()>0) sablelife$flight=new dev.sablelife.module.SurfaceFlight(spread,Vec3.ZERO,path.ticks());
    }
    @Unique private dev.sablelife.module.SurfaceFlight sablelife$flight;
    @Unique private float sablelife$initialAlpha;
    @Override public void sablelife$spread(dev.sablelife.module.SurfaceSpread settings) {
        if (settings.distance() == 0) return;
        var velocity = sablelife$jetVelocity != null ? sablelife$jetVelocity :
                sablelife$to.subtract(sablelife$from).scale(1.0 / sablelife$duration);
        double ticks = sablelife$jetVelocity != null ? sablelife$jetRange / sablelife$jetSpeed : sablelife$duration;
        sablelife$flight = new dev.sablelife.module.SurfaceFlight(settings, velocity, ticks);
    }
    @Shadow protected boolean hasPhysics;
    @Shadow protected net.minecraft.client.multiplayer.ClientLevel level;
    @Shadow public abstract void remove();
    @Shadow public abstract void setPos(double x,double y,double z);
    @Shadow public abstract void setLifetime(int ticks);
    @Unique private Vec3 sablelife$from,sablelife$to;
    @Unique private int sablelife$duration,sablelife$elapsed;
    @Unique private Vec3 sablelife$jetVelocity;
    @Unique private double sablelife$jetSpeed,sablelife$jetRange,sablelife$jetTime;
    @Override public void sablelife$travel(Vec3 from,Vec3 to,int ticks,int life){
        sablelife$jetVelocity=null;
        sablelife$from=from;sablelife$to=to;sablelife$duration=Math.clamp(ticks,1,12800);sablelife$elapsed=0;
        hasPhysics=false;gravity=0;friction=1;xd=yd=zd=0;setLifetime(Math.clamp(life,1,12801));
        setPos(from.x,from.y,from.z);xo=from.x;yo=from.y;zo=from.z;
    }
    @Override public void sablelife$advanceTravel(){
        if (sablelife$endScale>0 && sablelife$endScale!=1) {
            float next=1+(sablelife$endScale-1)*Math.clamp(age/(float)Math.max(1,lifetime-1),0,1);
            scale(next/sablelife$scale);
            sablelife$scale=next;
        }
        if(sablelife$from==null)return;
        if (sablelife$flight != null) {
            sablelife$fly(1);
            return;
        }
        if (sablelife$curve!=null) {
            var previous=sablelife$from;
            var next=sablelife$curve.point(++sablelife$elapsed);
            setPos(next.x,next.y,next.z);
            xo=previous.x;yo=previous.y;zo=previous.z;
            xd=yd=zd=0;
            sablelife$from=next;
            return;
        }
        if(sablelife$jetVelocity!=null){sablelife$advanceJet(1);return;}
        var previous=sablelife$from.lerp(sablelife$to,Math.min(1,sablelife$elapsed/(double)sablelife$duration));
        var next=sablelife$from.lerp(sablelife$to,Math.min(1,++sablelife$elapsed/(double)sablelife$duration));
        setPos(next.x,next.y,next.z);xo=previous.x;yo=previous.y;zo=previous.z;
        xd=yd=zd=0;
    }
    @Override public void sablelife$jet(Vec3 from,Vec3 velocity,double speed,double range,double phase,int life,dev.sablelife.module.SurfaceSpread settings){
        sablelife$travel(from,from,1,life>0?life:(int)Math.ceil(range/speed)+2);
        sablelife$jetVelocity=velocity;sablelife$jetSpeed=speed;sablelife$jetRange=range;sablelife$jetTime=0;
        sablelife$spread(settings);
        if (sablelife$flight != null) sablelife$fly(phase);
        else sablelife$advanceJet(phase);
        xo=from.x;yo=from.y;zo=from.z;
    }
    @Unique private void sablelife$fly(double step) {
        var previous = sablelife$from;
        boolean sliding = sablelife$flight.spreading();
        if (!dev.sablelife.client.SpreadBudget.allow(level)) { remove(); return; }
        boolean alive=sablelife$curve!=null && !sliding
                ? sablelife$flight.advanceCurve(level,previous,sablelife$curve.point(++sablelife$elapsed))
                : sablelife$flight.advance(level,previous,step);
        if (!alive) {
            remove();
            return;
        }
        if (!sliding && sablelife$flight.spreading()) {
            setLifetime(age + sablelife$flight.remaining() + 2);
            sablelife$initialAlpha = alpha;
        }
        if (sablelife$flight.spreading()) alpha = Math.min(alpha, sablelife$initialAlpha * sablelife$flight.opacity());
        sablelife$from = sablelife$flight.position();
        setPos(sablelife$from.x, sablelife$from.y, sablelife$from.z);
        xo = previous.x; yo = previous.y; zo = previous.z;
        xd = yd = zd = 0;
    }
    @Unique private void sablelife$advanceJet(double fraction){
        var previous=sablelife$from.add(sablelife$jetVelocity.scale(sablelife$jetTime));
        sablelife$jetTime=Math.min(sablelife$jetRange/sablelife$jetSpeed,sablelife$jetTime+fraction);
        var next=sablelife$from.add(sablelife$jetVelocity.scale(sablelife$jetTime));
        if(level!=null){var hit=level.clip(new net.minecraft.world.level.ClipContext(previous,next,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,(net.minecraft.world.entity.Entity)null));
            if(hit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS){next=dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,hit.getLocation());remove();}}
        setPos(next.x,next.y,next.z);xo=previous.x;yo=previous.y;zo=previous.z;xd=yd=zd=0;
        if(sablelife$jetTime*sablelife$jetSpeed>=sablelife$jetRange-.00001)remove();
    }
}
