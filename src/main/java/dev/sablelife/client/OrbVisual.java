package dev.sablelife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.sablelife.module.ModuleColors;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.nbt.CompoundTag;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The vortex faces the camera. Other cores and shells retain world axes. */
final class OrbVisual {
    private final VertexConsumer vertices;
    private final Matrix4f pose;
    private OrbVisual(PoseStack stack,VertexConsumer out) {
        pose=stack.last().pose();
        vertices=out;
    }
    private void point(double x,double y,float z,int rgb,int alpha) {
        vertices.addVertex(pose,(float)x,(float)y,z).setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha);
    }
    private void line(double x,double y,double u,double v,double w,float z,int color,int alpha) {
        double scale=w/Math.max(.00001,Math.hypot(u-x,v-y));
        double dx=(y-v)*scale, dy=(u-x)*scale;
        point(x+dx,y+dy,z,color,alpha); point(x-dx,y-dy,z,color,alpha);
        point(u-dx,v-dy,z,color,alpha); point(u+dx,v+dy,z,color,alpha);
    }
    // Adjacent quads share both edge positions and alpha, including the tip.
    private static int rgb(CompoundTag tag,String key) {
        var c=ModuleColors.packedVector(tag.getInt(key));
        return ((int)(255*c.x)<<16)|((int)(255*c.y)<<8)|(int)(255*c.z);
    }
    static RenderType pass(int shape) {
        return shape==0 ? RadiantOrb.SPHERE : shape==3 ? RadiantOrb.PASS : RenderType.debugQuads();
    }
    static void draw(PoseStack stack,MultiBufferSource buffers,CompoundTag style,float age,float size,int progress,
                     Quaternionf camera,OrbMesh mesh,Vector3f toCamera) {
        stack.pushPose();
        stack.scale(size/2,size/2,size/2);

        int core=rgb(style,progress==100?"orbReturnColor":"orbColor");
        int shell=rgb(style,progress==100?"orbReturnColor":"orbShellColor");
        double angle=Math.toRadians(style.getFloat("orbSpin")*age/20)*(1+progress*.01);
        int shape=(int)style.getFloat("orbCore"), layer=(int)style.getFloat("orbShell");
        var buffer=buffers.getBuffer(pass(shape));
        var out=buffer;
        var model=new Matrix4f(stack.last().pose()).scale(.745f);
        if(shape==0) {
            out=RadiantOrb.draw(out,model,core,style.getFloat("orbGlow"),style.getBoolean("orbRays"),
                    mesh,age*.002f,toCamera,size*.745f/2,camera,style.getBoolean("orb2D"));
        } else if(shape==3) {
            OrbCrystal.draw(out,stack.last().pose(),core,(float)angle,style.getFloat("orbGlow"));
        } else {
            model.rotateY((float)angle*.36f);
            var eye=camera.transform(new Vector3f(0,0,1)).rotateY((float)-angle*.36f);
            mesh.core(out,model,shape,core,age,style.getFloat("orbGlow"),eye);
        }
        if (layer == 4) {
            // Move the billboard toward the eye so opaque cores cannot hide the inner arms.
            // Compensate for perspective to keep it centered even near the screen edge.
            var plane=new Matrix4f(stack.last().pose());
            if (toCamera == null) {
                plane.rotate(camera).translate(0,0,.84f);
            } else {
                float distance=toCamera.length();
                float shift=Math.min(.84f,1.8f*distance/size);
                if (distance>0) plane.translate(new Vector3f(toCamera).mul(shift/distance));
                plane.rotate(camera).scale(distance>0 ? 1-shift*size/(2*distance) : 1);
            }
            mesh.shell(out,plane,layer,shell,(float)angle,age,style);
        } else if (layer != 5) {
            mesh.shell(out,stack.last().pose(),layer,shell,(float)angle,age,style);
        }
        stack.pushPose();
        stack.mulPose(camera);
        var g=new OrbVisual(stack,out);
        float glow=style.getFloat("orbGlow");
        if(shape!=0 && shape!=3 && glow>0) {
            int steps=mesh==OrbMesh.NEAR?64:24;
            for(int i=0;i<steps;i++) {
                double a=2*Math.PI*i/steps,b=2*Math.PI*(i+1)/steps;
                double x=Math.cos(a),y=Math.sin(a),u=Math.cos(b),v=Math.sin(b);
                g.point(x*.72,y*.72,-.02f,core,(int)(150*glow));
                g.point(x*1.16,y*1.16,-.02f,core,0);
                g.point(u*1.16,v*1.16,-.02f,core,0);
                g.point(u*.72,v*.72,-.02f,core,(int)(150*glow));
            }
        }
        if(progress>0 && progress<100)for(int i=0;i<progress;i++){
            double a=Math.PI*2*i/100,b=Math.PI*2*(i+1)/100;
            g.line(1.06*Math.cos(a),1.06*Math.sin(a),1.06*Math.cos(b),1.06*Math.sin(b),.032,.04f,0xffffff,255);
        }
        stack.popPose();
        if(layer==5) {
            // Sort the radiant core and beams together so the roots blend through its translucent rim.
            // Other cores need the textured pass last because changing buffers can flush the core.
            var beams=shape==0?buffer:buffers.getBuffer(RadiantOrb.BURST);
            mesh.shell(beams,stack.last().pose(),layer,shell,(float)angle,age,style);
        }
        stack.popPose();
    }
}
