package dev.sablelife.module;

import dev.sablelife.attack.ContactBox;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** A path in world space, fixed at birth so moving nozzles leave real trails. */
public record ParticleCurve(Vec3 from, Vec3 to, Vec3 radial, Vec3 tangent, double radius0, double radius1,
                            double twist, double offset, int ticks, double acceleration, double gravity, double noise, double phase) {
    public Vec3 point(double time) {
        double t = Math.clamp((time+offset) / ticks, 0, 1);
        double u = t + acceleration * t * (t - 1);
        Vec3 p = from.lerp(to, u);
        if (radius0 != 0 || radius1 != 0) {
            double r = radius0 + (radius1 - radius0) * u;
            p = p.add(radial.scale(r * Math.cos(twist*u))).add(tangent.scale(r * Math.sin(twist*u)));
        }
        if (gravity != 0) p = p.add(0, Math.clamp(-gravity*time*time/800, -128, 128), 0);
        if (noise != 0) {
            double a = noise * Math.min(1, time/3);
            p = p.add(a*Math.sin(phase+time*.31), a*Math.cos(phase+time*.23), a*Math.sin(phase*2+time*.37));
        }
        return p;
    }

    public static ParticleCurve create(VirtualModule m, ModuleParticles.Entry style, Vec3 center, Quaterniond rotation,
                                       Vec3 forward, int index, int count, RandomSource random) {
        int shape = (int)m.value("particlePattern");
        double accel = m.value("particleAccel")/100;
        double gravity = m.value("particleGravity");
        double noise = m.value("particleNoise");
        double phase = noise == 0 ? 0 : random.nextDouble()*Math.PI*2;
        if (shape < 5) {
            var line = ParticlePattern.travel(m,style,center,rotation,forward,index,count,random);
            return new ParticleCurve(line.from(),line.to(),Vec3.ZERO,Vec3.ZERO,0,0,0,0,line.ticks(),accel,gravity,noise,phase);
        }
        double q = m.value("particleDistribution")==0 ? random.nextDouble() : (index+.5)/count;
        double angle = 2*Math.PI*q;
        double r0=m.value("particleStartRadius"), r1=m.value("particleEndRadius");
        double length=m.value("particleLength"), twist=0;
        Vec3 x=ParticlePattern.side(forward), y=x.cross(forward).normalize();
        Vec3 end=Vec3.ZERO;
        if (shape==6 || shape==7) {
            angle = (q-.5)*Math.toRadians(m.value("particleArcAngle"));
            if (shape==6) {
                // A fan sweeps about the forward axis in the forward/side plane.
                Vec3 ray=forward.scale(Math.cos(angle)).add(x.scale(Math.sin(angle)));
                end=ray.scale(length);
                x=y;
                y=ray.cross(x);
                angle=0;
                double width=m.value("particleDistribution")==0 ? random.nextDouble()*2-1 :
                        2*((index*.61803398875+.5)%1)-1;
                r0*=width;
                r1*=width;
            }
        }
        if (shape==5 || shape==8 || shape==9) {
            end=forward.scale(length);
            if (shape==8 || shape==9) {
                twist=2*Math.PI*m.value("particleTurns");
                if (shape==8) {
                    // Emit along one spiral; additional samples are staggered along its length.
                    angle=0;
                }
                else { double scale=Math.sqrt(q); r0*=scale; r1*=scale; angle=index*2.3999632297; }
            }
        }
        Vec3 radial=x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
        if (shape==11) {
            double z=m.value("particleDistribution")==0 ? random.nextDouble() : q;
            if (m.value("particleDistribution")!=0) radial=x.scale(Math.cos(index*2.3999632297)).add(y.scale(Math.sin(index*2.3999632297)));
            radial=radial.scale(Math.sqrt(1-z*z)).add(forward.scale(z));
        }
        if (shape>=7 && shape!=8 && shape!=9) {
            length=Math.abs(r1-r0);
            if (m.value("particlePropagation")==2) { double swap=r0; r0=r1; r1=swap; }
        }
        if (shape==10) {
            double area=Math.sqrt(q);
            if (m.value("particlePropagation")==2) r0=r1+(r0-r1)*area;
            else r1=r0+(r1-r0)*area;
            if(m.value("particleDistribution")!=0) radial=x.scale(Math.cos(index*2.3999632297)).add(y.scale(Math.sin(index*2.3999632297)));
        }
        int ticks=Math.clamp((int)Math.ceil(Math.max(length/m.value("particleSpeed"),Math.abs(twist)*1.3)),1,12800);
        Vec3 perpendicular=forward.cross(radial);
        return new ParticleCurve(center, center.add(ContactBox.rotate(rotation,end)),ContactBox.rotate(rotation,radial),
                ContactBox.rotate(rotation,perpendicular),r0,r1,twist,shape==8?q:0,ticks,accel,gravity,noise,phase);
    }

    public static Vec3 placed(VirtualModule m, Vec3 forward, int i, int count, RandomSource random) {
        int shape=(int)m.value("particlePattern");
        double q=m.value("particleDistribution")==0?random.nextDouble():(i+.5)/count;
        double angle=shape==7?(q-.5)*Math.toRadians(m.value("particleArcAngle")):i*2.3999632297;
        if(shape!=7 && m.value("particleDistribution")==0) angle=random.nextDouble()*Math.PI*2;
        var x=ParticlePattern.side(forward);
        var radial=x.scale(Math.cos(angle)).add(x.cross(forward).scale(Math.sin(angle)));
        double a=m.value("particleStartRadius"), b=m.value("particleEndRadius");
        return switch(shape) {
            case 7 -> radial.scale(b);
            case 10 -> radial.scale(Math.sqrt(a*a+(b*b-a*a)*q));
            case 11 -> radial.scale(Math.sqrt(1-q*q)).add(forward.scale(q)).scale(b);
            default -> throw new IllegalArgumentException("Not a placed particle shape");
        };
    }
}
