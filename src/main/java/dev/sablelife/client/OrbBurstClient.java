package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.sablelife.SableLife;
import dev.sablelife.module.OrbBurst;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;

@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class OrbBurstClient {
    private record Event(OrbBurst fx,long born) {}
    private static final ArrayDeque<Event> events=new ArrayDeque<>();
    private static final int LIMIT=64;
    private static ClientLevel world;
    private static long clock;

    public static void receive(OrbBurst fx) {
        var level=Minecraft.getInstance().level;
        if(level==null || !fx.valid()) return;
        if(world!=level) { events.clear(); world=level; }
        if(events.size()==LIMIT) events.removeFirst();
        events.addLast(new Event(fx,clock));
    }

    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if(world==null)return;
        if(world!=Minecraft.getInstance().level) { events.clear(); world=null; return; }
        if(Minecraft.getInstance().isPaused())return;
        clock++;
        events.removeIf(e->clock-e.born>=e.fx.ticks());
        if(events.isEmpty()) world=null;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(events.isEmpty() || world!=Minecraft.getInstance().level) return;
        var stage=ShaderParticleCompat.active()?RenderLevelStageEvent.Stage.AFTER_ENTITIES:RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if(event.getStage()!=stage || ShaderParticleCompat.shadowPass()) return;
        var camera=event.getCamera();
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int visible=0;
        for(var entry:events) {
            var fx=entry.fx;
            var delta=fx.center().subtract(camera.getPosition());
            double d=delta.lengthSqr();
            if(d>Math.pow(96+fx.radius(),2) || !event.getFrustum().isVisible(
                    new net.minecraft.world.phys.AABB(fx.center(),fx.center()).inflate(fx.radius()))) continue;
            var frame=new Matrix4f(event.getPoseStack().last().pose())
                    .translate((float)delta.x,(float)delta.y,(float)delta.z).rotate(camera.rotation()).scale(fx.radius());
            float t=(clock-entry.born+partial)/fx.ticks();
            draw(buffers.getBuffer(RadiantOrb.BURST),frame,fx,t,events.size()>12 || d>1024*fx.radius()*fx.radius());
            visible++;
        }
        if(visible>0)buffers.endBatch(RadiantOrb.BURST);
    }

    // Unit meshes shared by every burst, independent of world radius.
    private record Ray(float x,float y,float z,float dx,float dy,float length) {}
    private static final Ray[] RAYS=new Ray[64];
    private static final float[] X=new float[65], Y=new float[65];
    static {
        for(int i=0;i<64;i++) {
            X[i]=(float)Math.cos(i*Math.PI/32);
            Y[i]=(float)Math.sin(i*Math.PI/32);
            double a=i*2.3999632297;
            float z=(float)Math.sin(1.71*i)*.92f,r=(float)Math.sqrt(1-z*z);
            float x=(float)Math.cos(a),y=(float)Math.sin(a);
            RAYS[i]=new Ray(x*r,y*r,z,-y,x,.68f+.32f*(i*37%64)/63);
        }
        X[64]=X[0];Y[64]=Y[0];
    }
    private static int tint(int rgb,float alpha) {
        return (Math.round(255*Math.clamp(alpha,0,1))<<24)|(rgb&0xffffff);
    }
    private static void point(VertexConsumer out,Matrix4f m,float x,float y,float z,int color,float fade) {
        // Shader packs may flatten vertex colors. Interpolate alpha via the gradient instead.
        out.addVertex(m,x,y,z).setUv(.25f+.249f*fade,.5f).setColor(color);
    }
    private static void glow(VertexConsumer out,Matrix4f m,float r,int color) {
        out.addVertex(m,-r,-r,0).setUv(0,0).setColor(color);
        out.addVertex(m,r,-r,0).setUv(.5f,0).setColor(color);
        out.addVertex(m,r,r,0).setUv(.5f,1).setColor(color);
        out.addVertex(m,-r,r,0).setUv(0,1).setColor(color);
    }

    // A translucent spherical front with a bright rim, fading toward both poles.
    private static void wave(VertexConsumer out,Matrix4f m,float radius,float opacity,int rgb,boolean low) {
        int step=low?4:1;
        for(int band=-2;band<2;band++) {
            float a=band*.17f,b=(band+1)*.17f;
            float r0=radius*(float)Math.sqrt(1-a*a), r1=radius*(float)Math.sqrt(1-b*b);
            int color=tint(rgb,opacity);
            float from=Math.abs(band)*.5f,to=Math.abs(band+1)*.5f;
            for(int i=0;i<64;i+=step){
                point(out,m,X[i]*r0,Y[i]*r0,a*radius,color,from);
                point(out,m,X[i+step]*r0,Y[i+step]*r0,a*radius,color,from);
                point(out,m,X[i+step]*r1,Y[i+step]*r1,b*radius,color,to);
                point(out,m,X[i]*r1,Y[i]*r1,b*radius,color,to);
            }
        }
    }

    static void draw(VertexConsumer out,Matrix4f frame,OrbBurst fx,float t,boolean low) {
        if(t<0 || t>=1 || fx.style()==0) return;
        int rgb=fx.color();
        boolean implode=fx.style()==3 && t<.32f;
        if(fx.style()==3) t=implode ? t/.32f : (t-.32f)/.68f;
        float fade=1-t*t;
        float radius=implode ? .8f*(1-t*t) : 1-(1-t)*(1-t)*(1-t);
        float flash=implode ? t : (1-t)*(1-t);
        glow(out,frame,.24f+radius*.68f,tint(rgb,implode?.45f:fade*.8f));
        glow(out,frame,.12f+.42f*flash,tint(0xffffff,implode?flash:fade));
        if(fx.style()!=2) {
            float span=implode ? radius : Math.min(1,t*(fx.style()==4?4:2.6f));
            float tail=implode ? span*.55f : Math.max(0,t-.43f)*1.75f*span;
            for(int i=0;i<(low?20:RAYS.length);i++) {
                var p=RAYS[i];
                float head=p.length*span, base=p.length*tail;
                float width=(i%5==0?.054f:.019f)*span*(implode?1:fade);
                float x=p.x*base,y=p.y*base,z=p.z*base;
                int root=tint(i%4==0?0xffffff:rgb,implode?.8f:fade);
                point(out,frame,x-width*p.dx,y-width*p.dy,z,root,0);
                point(out,frame,x+width*p.dx,y+width*p.dy,z,root,0);
                point(out,frame,p.x*head+width*p.dx*.06f,p.y*head+width*p.dy*.06f,p.z*head,root,1);
                point(out,frame,p.x*head-width*p.dx*.06f,p.y*head-width*p.dy*.06f,p.z*head,root,1);
            }
        }
        if(fx.style()==1)return;
        if(implode) { wave(out,frame,radius,.9f,rgb,low);return; }
        float progress=fx.style()==4?(t-.16f)/.84f:t;
        if(progress<=0)return;
        float front=1-(1-progress)*(1-progress);
        wave(out,frame,front,fade,rgb,low);
        if(!low && fx.style()!=3)wave(out,frame,front*.82f,fade*.42f,0xffffff,false);
    }
}
