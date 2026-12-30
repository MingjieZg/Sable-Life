package dev.sablelife.module;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** Deterministic local strokes; no particles, entities, terrain visits or per-frame network traffic. */
public final class PatternGeometry {
    static final float HONEYCOMB_ALPHA = .9f;
    public record Stroke(Vec3 a,Vec3 b,float width,float alpha,double cellPhase){
        public Stroke(Vec3 a,Vec3 b,float width,float alpha){this(a,b,width,alpha,0);}
        public float alphaAt(double phase) {
            if (!Double.isFinite(phase)) return alpha;
            return (float)(alpha/HONEYCOMB_ALPHA*(.55+.4*Math.sin(phase-cellPhase)));
        }
    }
    public static double glowPhase(boolean enabled,double ticks,double speed) {
        return enabled ? ticks*.22*speed : Double.NaN;
    }
    // Draw the shield upright, then map it to the marked face's reference frame.
    private static final Vec3 SHIELD_IMPACT = shieldPoint(-.19, .13);
    private static final List<Vec3> SHIELD_RIM = List.of(
            shieldPoint(0, .97), shieldPoint(.64, .93), shieldPoint(.98, .69),
            shieldPoint(.95, .30), shieldPoint(.72, -.37), shieldPoint(0, -1),
            shieldPoint(-.71, -.39), shieldPoint(-.95, .28), shieldPoint(-.98, .70),
            shieldPoint(-.62, .93));
    private static final List<ShieldSection> SHIELD_SECTIONS = List.of(
            new ShieldSection(0, 3, shieldPoint(.35, .55)),
            new ShieldSection(3, 6, shieldPoint(.30, -.25)),
            new ShieldSection(6, 10, shieldPoint(-.59, .20)));
    private static final List<ShieldShard> SHIELD_SHARDS = shieldShards();

    private record ShieldSection(int start, int end, Vec3 joint) {}

    private record ShieldShard(Vec3 center, Vec3 a, Vec3 b, Vec3 c, Vec3 drift,
                               double pitch, double yaw) {}

    private static void line(List<Stroke> out,Vec3 a,Vec3 b,double width,double alpha){
        if(out.size()<512&&alpha>.005&&a.distanceToSqr(b)>1E-10)
            out.add(new Stroke(a,b,(float)width,(float)Math.clamp(alpha,0,1)));
    }
    private static Vec3 circle(double angle,double radius,double z){return new Vec3(Math.cos(angle)*radius,Math.sin(angle)*radius,z);}
    private static void arc(List<Stroke> out,double radius,double z,double offset,double span,int steps,double width,double alpha){
        for(int i=0;i<steps;i++)line(out,circle(offset+span*i/steps,radius,z),circle(offset+span*(i+1)/steps,radius,z),width,alpha);
    }
    // All distances scale with the existing size control. Z points away from the marked face.
    private static Vec3 dome(Vec3 point,double radius){
        double distance=Math.hypot(point.x,point.y);
        double angle=Math.min(1,distance)*Math.PI/2;
        return point.scale(radius*Math.sin(angle)/Math.max(1e-9,distance)).add(0,0,radius*Math.cos(angle));
    }
    private static void experimental(List<Stroke> out,int pattern,double spin,double r,double w,double fade) {
        switch(pattern) {
            case 10 -> {
                double pulse=.84+.16*Math.sin(spin*4);
                for(int i=0;i<8;i++){
                    double a=i*Math.PI/4, length=r*(i%4==0?1.45:i%2==0?.6:.37)*pulse;
                    for(int j=0;j<8;j++)line(out,circle(a,length*j/8,0),circle(a,length*(j+1)/8,0),
                            w*(8-j)*.45,fade*(1-j/8.));
                }
                for(int i=1;i<=5;i++)arc(out,r*i*.039,0,0,Math.TAU,24,w*3,fade*.82/i);
            }
            case 11 -> {
                for(int i=0;i<6;i++)for(int j=0;j<36;j++){
                    double f=j/36., a=i*Math.TAU/6+spin*2-5*f;
                    line(out,circle(a,r*(.1+.9*f),r*(1-f)*.33),
                            circle(a-5./36,r*(.1+.9*f+.025),r*(1-f-1./36)*.33),w*(3-2*f),fade*(1-f*f));
                }
                arc(out,r*.11,r*.33,0,Math.TAU,24,w*2,fade);
            }
            case 13 -> {
                for(int k=0;k<5;k++)for(int i=0;i<10;i++){
                    double a=i*Math.TAU/10, z=k*.6*r, radius=r*(.31-.038*k)*(.93+.07*Math.sin(6*spin-k));
                    var mid=circle(a,radius,z+.3*r);
                    line(out,circle(a,r*.035,z),mid,w,fade*(1-.15*k));
                    line(out,mid,circle(a,r*.035,z+.6*r),w,fade*(1-.15*k));
                }
            }
            case 18 -> {
                // Map a hexagonal disk to a hemisphere about the marked surface normal.
                for(int q=-3;q<=3;q++)for(int s=-3;s<=3;s++){
                    double x=.30*q,y=Math.sqrt(3)*.20*(s+q*.5);
                    if(Math.hypot(x,y)>.93)continue;
                    for(int i=0;i<6;i++){
                        var a=circle(i*Math.PI/3,.186,0).add(x,y,0);
                        var b=circle((i+1)*Math.PI/3,.186,0).add(x,y,0);
                        Vec3 mid=dome(a.lerp(b,.5),r);
                        line(out,dome(a,r),mid,w,HONEYCOMB_ALPHA);
                        line(out,mid,dome(b,r),w,HONEYCOMB_ALPHA);
                    }
                }
                arc(out,r,0,0,Math.TAU,64,w*1.4,HONEYCOMB_ALPHA);
            }
            case 14 -> {
                for(int q=-2;q<=2;q++)for(int s=-2;s<=2;s++){
                    double x=.33*q,y=.381*(s+q*.5);
                    if(Math.hypot(x,y)>.82)continue;
                    double glow=.55+.4*Math.sin(4*spin-7*Math.hypot(x,y));
                    Vec3 c=new Vec3(x*r,y*r,0);
                    for(int i=0;i<6;i++)line(out,circle(i*Math.PI/3,.204*r,0).add(c),
                            circle((i+1)*Math.PI/3,.204*r,0).add(c),w*1.5,fade*glow);
                }
            }
            case 15 -> {
                // The picker has no world. Show a moving stepped silhouette.
                double[] x={-.42,-.23,-.23,.15,.15,.42,.42,.15,.15,-.23,-.23,-.42};
                double[] y={.18,.18,.38,.38,.18,.18,-.18,-.18,-.38,-.38,-.18,-.18};
                for(int i=4;i>=0;i--){
                    double shift=.85+.17*Math.sin(spin*3)-i*.43;
                    for(int j=0;j<x.length;j++){
                        int k=(j+1)%x.length;
                        line(out,new Vec3(x[j]+shift,y[j],0).scale(r),new Vec3(x[k]+shift,y[k],0).scale(r),w*2,fade*(1-i*.2));
                    }
                }
            }
            case 16 -> {
                var random=new Random((long)(spin*8));
                Vec3 last=Vec3.ZERO;
                for(int i=1;i<=32;i++){
                    Vec3 next=i==32?new Vec3(0,0,3*r):new Vec3(random.nextGaussian()*.08,random.nextGaussian()*.12,i*3./32).scale(r);
                    line(out,last,next,w*5,fade*.17);
                    line(out,last,next,w*1.55,fade);
                    if(i%5==0){
                        Vec3 fork=next;
                        for(int j=0;j<5;j++){
                            var tip=fork.add(.04*r,(i%2==0?1:-1)*random.nextDouble()*.15*r,r*(.04+.11*random.nextDouble()));
                            line(out,fork,tip,w,fade*(.7-.12*j));fork=tip;
                        }
                    }
                    last=next;
                }
            }
            case 17 -> {
                for(int i=1;i<=5;i++)line(out,Vec3.ZERO,new Vec3(0,0,3*r),w*i*i,fade/(i*i));
                for(int i=0;i<5;i++){
                    double f=(spin*.48+i*.2)%1;
                    arc(out,r*(.09+.09*f),3*r*f,0,Math.TAU,20,w,fade*Math.sin(Math.PI*f));
                }
            }
        }
    }

    public static List<Stroke> outline(double size,double alpha){
        var result=new ArrayList<Stroke>(4);
        echo(result,size,0,alpha);
        return result;
    }
    private static void echo(List<Stroke> out,double r,double x,double alpha) {
        for(int j=0;j<4;j++){
            double a=j*Math.PI/2+Math.PI/4;
            line(out,circle(a,r*.63,0).add(x,0,0),circle(a+Math.PI/2,r*.63,0).add(x,0,0),.026*r,alpha);
        }
    }

    static double fade(double age,int duration) {
        return Math.min(1,age/Math.min(4,duration*.15)+.08)*Math.min(1,(1-age/duration)*7);
    }

    public static List<Stroke> strokes(int pattern,double age,int duration,double speed,double size){
        if(pattern<0||(pattern>=6&&pattern<10)||pattern>18||!Double.isFinite(age)||!Double.isFinite(size)||!Double.isFinite(speed)
                ||duration<1||age<0||age>=duration||size<.1||size>32||speed<.1||speed>8)return List.of();
        double t=age/duration,spin=age*.055*speed,fade=fade(age,duration);
        double width=Math.max(.012,size*.014);var out=new ArrayList<Stroke>();
        if(pattern>=10) {
            experimental(out, pattern, spin, size, width, fade);
            return out;
        }
        switch(pattern){
            case 0 -> { // Spirals contract into the muzzle, with short luminous tails.
                for(int i=0;i<36;i++){
                    double phase=(t+i/36.)%1,angle=i*2.399963+spin*2,radius=size*(1-phase);
                    var a=circle(angle,radius,(1-phase)*size*.2);
                    var b=circle(angle+.08,radius*.94,(1-phase)*size*.18);
                    line(out,a,b,width*1.8,fade*(.35+.65*phase));
                }
                arc(out,size*(1-t)*.4,0,-spin,Math.PI*2,32,width,fade*.65);
            }
            case 1 -> { // Counter-rotating broken rings and clockwork graduation marks.
                for(int layer=0;layer<2;layer++){
                    double r=size*(layer==0?1:.68),rotation=spin*(layer==0?1:-1);
                    for(int section=0;section<4;section++)arc(out,r,0,rotation+section*Math.PI/2,Math.PI*.36,12,width,fade);
                    for(int i=0;i<24;i++){
                        double angle=rotation+i*Math.PI/12;
                        line(out,circle(angle,r,0),circle(angle,r*(i%3==0?.87:.94),0),width,fade*.85);
                    }
                }
            }
            case 2 -> shieldFracture(out,t,speed,size,width,fade);
            case 3 -> { // Jets stretch out along the marked face and fade into a plume.
                for(int i=0;i<48;i++){
                    double p=(age*.075*speed+i/48.)%1,angle=i*2.399963+spin*.2;
                    double radius=size*(.08+.2*p),z=p*size*2.7;
                    var a=circle(angle,radius,z);var b=circle(angle+.04,radius*.95,z+size*.13);
                    line(out,a,b,width*(1.4-p*.6),fade*(1-p));
                }
                arc(out,size*.18,0,spin,Math.PI*2,24,width,fade);
            }
            case 4 -> { // Branching fissures spread on the marked plane; no terrain changes.
                double reach=Math.min(1,t*3*speed);
                for(int branch=0;branch<9;branch++){
                    Vec3 last=Vec3.ZERO;double angle=branch*Math.PI*2/9;
                    for(int i=1;i<=7;i++){
                        double distance=size*i/7.;
                        var next=circle(angle+Math.sin(branch*7+i*4)*.18,distance,.015);
                        double fraction=Math.clamp(reach*7-(i-1),0,1);
                        if(fraction==0)break;
                        if(fraction<1){line(out,last,last.lerp(next,fraction),width,fade);break;}
                        line(out,last,next,width,fade);if(i%2==0){var twig=circle(angle+.3,distance+size*.15,.015);line(out,next,twig,width*.7,fade*.65);}
                        last=next;
                    }
                }
            }
            case 5 -> { // Several thin echoes expand from the emitter plane.
                for(int i=0;i<4;i++){
                    double p=(t*speed+i*.18)%1;
                    arc(out,size*(.15+p),p*size*.2,spin*.1,Math.PI*2,64,width*(1-p*.6),fade*(1-p));
                }
            }
            default -> {}
        }
        return List.copyOf(out);
    }

    private static Vec3 shieldPoint(double x, double y) {
        // The visual frame points down on an upright wall, so positive local Y is the lower edge.
        return new Vec3(x, -y, .065 + .24 * Math.max(0, 1 - .56 * x * x - .65 * y * y));
    }

    private static Vec3 shieldRim(int index) {
        return SHIELD_RIM.get(index % SHIELD_RIM.size());
    }

    private static List<ShieldShard> shieldShards() {
        var shards = new ArrayList<ShieldShard>();
        // Each section fans around a crack junction inside its part of the rim.
        for (var section : SHIELD_SECTIONS) {
            addShieldShard(shards, SHIELD_IMPACT, shieldRim(section.start()), section.joint());
            for (int i = section.start(); i < section.end(); i++) {
                addShieldShard(shards, shieldRim(i), shieldRim(i + 1), section.joint());
            }
            addShieldShard(shards, shieldRim(section.end()), SHIELD_IMPACT, section.joint());
        }
        return List.copyOf(shards);
    }

    private static void addShieldShard(List<ShieldShard> shards, Vec3 a, Vec3 b, Vec3 c) {
        Vec3 center = a.add(b).add(c).scale(1.0 / 3);
        Vec3 outward = new Vec3(center.x - SHIELD_IMPACT.x, center.y - SHIELD_IMPACT.y, 0).normalize();
        int index = shards.size();
        double push = .42 + .08 * (index % 4);
        Vec3 drift = outward.scale(push).add(0, 0, .26 + .09 * (index % 5));
        int tilt = index % 2 == 0 ? 1 : -1;
        shards.add(new ShieldShard(center, a.subtract(center), b.subtract(center), c.subtract(center),
                drift, tilt * (.7 + .18 * (index % 4)), outward.x * 1.3 + tilt * .22));
    }

    private static void shieldFracture(List<Stroke> out, double progress, double speed,
                                       double size, double width, double fade) {
        double breakAt = Math.clamp(.21 / Math.sqrt(speed), .11, .34);
        double shardsVisible = ease((progress - breakAt) / .09);
        if (shardsVisible < 1) {
            double alpha = fade * (1 - shardsVisible);
            for (int i = 0; i < SHIELD_RIM.size(); i++) {
                line(out, shieldRim(i).scale(size), shieldRim(i + 1).scale(size), width * 1.45, alpha);
            }
            double crack = Math.clamp((progress / breakAt - .10) / .90, 0, 1);
            for (int i = 0; i < SHIELD_SECTIONS.size(); i++) {
                var section = SHIELD_SECTIONS.get(i);
                double delay = i * .075;
                double reach = (crack - delay) / (1 - delay);
                shieldCrack(out, SHIELD_IMPACT, shieldRim(section.start()), reach / .85, size, width, alpha);
                shieldCrack(out, SHIELD_IMPACT, section.joint(), reach / .55, size, width, alpha);
                for (int edge = section.start(); edge <= section.end(); edge++) {
                    shieldCrack(out, section.joint(), shieldRim(edge), (reach - .55) / .45,
                            size, width * .67, alpha * .72);
                }
            }
        }
        if (shardsVisible > 0) {
            double flight = (progress - breakAt) / (1 - breakAt);
            double travel = flight * (.5 + 1.05 * speed / (1 + speed));
            double alpha = fade * shardsVisible * (1 - .38 * flight);
            double shardWidth = width * (1.10 - .30 * flight);
            var rotation = new Quaterniond();
            var rotated = new Vector3d();
            for (var shard : SHIELD_SHARDS) {
                Vec3 center = shard.center().add(shard.drift().scale(travel)).add(0, .72 * travel * flight, 0);
                rotation.rotationYXZ(shard.yaw() * travel, shard.pitch() * travel, 0);
                Vec3 a = shieldVertex(shard.a(), center, size, rotation, rotated);
                Vec3 b = shieldVertex(shard.b(), center, size, rotation, rotated);
                Vec3 c = shieldVertex(shard.c(), center, size, rotation, rotated);
                line(out, a, b, shardWidth, alpha);
                line(out, b, c, shardWidth, alpha);
                line(out, c, a, shardWidth, alpha);
            }
        }
    }

    private static Vec3 shieldVertex(Vec3 offset, Vec3 center, double size, Quaterniond rotation, Vector3d rotated) {
        rotation.transformUnit(offset.x, offset.y, offset.z, rotated);
        return new Vec3((center.x + rotated.x) * size, (center.y + rotated.y) * size, (center.z + rotated.z) * size);
    }

    private static void shieldCrack(List<Stroke> out, Vec3 from, Vec3 to, double progress,
                                    double size, double width, double alpha) {
        if (progress > 0) {
            line(out, from.scale(size), from.lerp(to, ease(progress)).scale(size), width, alpha);
        }
    }

    private static double ease(double progress) {
        double t = Math.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private PatternGeometry(){}
}
