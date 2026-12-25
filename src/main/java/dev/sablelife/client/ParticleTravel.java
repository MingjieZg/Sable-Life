package dev.sablelife.client;

import net.minecraft.world.phys.Vec3;

/** Implemented by client particles; their native sprite/animation is retained. */
public interface ParticleTravel {
    void sablelife$travel(Vec3 from,Vec3 to,int ticks,int life);
    void sablelife$advanceTravel();
    void sablelife$animate(dev.sablelife.module.ParticleCurve path,dev.sablelife.module.SurfaceSpread spread,int life,float endScale);
    void sablelife$spread(dev.sablelife.module.SurfaceSpread settings);
    default void sablelife$jet(Vec3 from,Vec3 velocity,double speed,double range,double phase,int life) {
        sablelife$jet(from,velocity,speed,range,phase,life,dev.sablelife.module.SurfaceSpread.OFF);
    }
    void sablelife$jet(Vec3 from,Vec3 velocity,double axialSpeed,double range,double phase,int life,dev.sablelife.module.SurfaceSpread settings);
}
