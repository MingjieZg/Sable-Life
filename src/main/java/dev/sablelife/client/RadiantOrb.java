package dev.sablelife.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import org.joml.Quaternionf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.GameRenderer;
import java.util.Random;

/** Smooth spherical gradient and cached tapered rays. */
final class RadiantOrb {
    // Transparent edges must not mask water or other translucent geometry.
    private abstract static class LightPass extends RenderType {
        private LightPass() {
            super("orb_light",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,65536,false,true,()->{},()->{});
        }
        static final RenderType TYPE=create("sablelife_orb_light",DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS,65536,false,true,CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));
        static final RenderType SPHERE=gradient("sablelife_orb_gradient");
        static final RenderType BURST=gradient("sablelife_orb_burst");
        private static RenderType gradient(String name) {
            return create(name,DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS,65536,false,true,CompositeState.builder()
                .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                .setTextureState(new TextureStateShard(ResourceLocation.fromNamespaceAndPath("sablelife",
                        "textures/effect/orb_gradient.png"),true,false))
                // Ray quads span several sphere bands. Their sorted centers cannot determine
                // per-pixel depth order, so test terrain depth without masking other layers.
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL).createCompositeState(false));
        }
    }
    static final RenderType BURST=LightPass.BURST;
    static final RenderType PASS=LightPass.TYPE;
    static final RenderType SPHERE=LightPass.SPHERE;

    // Sample the opaque center of the first mask for colored shell, ray and trail vertices.
    // This keeps all of an orb's geometry in the same sorted translucent batch.
    private record Solid(VertexConsumer delegate) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x,float y,float z){
            delegate.addVertex(x,y,z).setUv(.25f,.5f);
            return this;
        }
        @Override public VertexConsumer setColor(int r,int g,int b,int a){delegate.setColor(r,g,b,a);return this;}
        @Override public VertexConsumer setUv(float u,float v){delegate.setUv(u,v);return this;}
        @Override public VertexConsumer setUv1(int u,int v){delegate.setUv1(u,v);return this;}
        @Override public VertexConsumer setUv2(int u,int v){delegate.setUv2(u,v);return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){delegate.setNormal(x,y,z);return this;}
    }

    // Each cap uses one triangle per sector, interior bands use two.
    private static final Sphere NEAR=new Sphere(80,33), MID=new Sphere(40,17), FAR=new Sphere(20,9);

    private static final class Sphere {
        private final Vector3f[][] rings;

        Sphere(int sectors,int bands) {
            rings=new Vector3f[bands+1][sectors+1];
            for(int j=0;j<=bands;j++) {
                double theta=Math.PI*j/bands;
                float z=(float)Math.cos(theta), r=(float)Math.sin(theta);
                for(int i=0;i<sectors;i++) {
                    double phi=2*Math.PI*i/sectors;
                    rings[j][i]=new Vector3f(r*(float)Math.cos(phi),r*(float)Math.sin(phi),z);
                }
                rings[j][sectors]=rings[j][0];
            }
        }

        // Sample the gradient by viewing angle. Shader packs can use flat vertex
        // colors, so use interpolated UVs for both tint and the white highlight.
        void draw(VertexConsumer out,Matrix4f frame,int color,float ratio,boolean highlight) {
            float center=highlight?.75f:.25f;
            float previous=center;
            float offset=highlight?.001f:0;
            for(int j=1;j<rings.length;j++) {
                var row=rings[j];
                var last=rings[j-1];
                float z=row[0].z;
                boolean rim=ratio<1 && z<=ratio;
                float radial=ratio>=1?0:rim?1:row[0].x/(float)Math.sqrt(1+ratio*ratio-2*z*ratio);
                float u=center+.249f*radial;
                for(int i=1;i<row.length;i++) {
                    vertex(out,frame,last[i-1],previous,offset,color);
                    vertex(out,frame,row[i-1],u,offset,color);
                    vertex(out,frame,row[i],u,offset,color);
                    vertex(out,frame,last[i],previous,offset,color);
                }
                if(rim)break;
                previous=u;
            }
        }
        private static void vertex(VertexConsumer out,Matrix4f frame,Vector3f v,float u,float offset,int color) {
            out.addVertex(frame,v.x,v.y,v.z+offset).setUv(u,.5f).setColor(color);
        }
    }

    private static void mask(VertexConsumer out,Matrix4f frame,float u,float z,int color) {
        out.addVertex(frame,-1,-1,z).setUv(u,1).setColor(color);
        out.addVertex(frame, 1,-1,z).setUv(u+.5f,1).setColor(color);
        out.addVertex(frame, 1, 1,z).setUv(u+.5f,0).setColor(color);
        out.addVertex(frame,-1, 1,z).setUv(u,0).setColor(color);
    }

    private static int light(int rgb,float white) {
        int result=0;
        for(int shift=0;shift<24;shift+=8) {
            int channel=rgb>>shift&255;
            result|=Math.round(channel+(255-channel)*white)<<shift;
        }
        return result;
    }

    static VertexConsumer draw(VertexConsumer buffer,Matrix4f frame,int rgb,float glow,
                     boolean rays,OrbMesh mesh,float angle,Vector3f toCamera,float radius,Quaternionf camera,boolean flat) {
        var out=new Solid(buffer);
        int white=(Math.min(255,Math.round(glow*403))<<24)|0xffffff;
        float ratio=0;
        if(flat) {
            frame.rotate(camera);
            mask(buffer,frame,0,0,0xff000000|rgb);
            if(glow>0) mask(buffer,frame,.5f,.001f,white);
        } else {
            var sphere=mesh==OrbMesh.NEAR?NEAR:mesh==OrbMesh.MID?MID:FAR;
            if(toCamera!=null) {
                float distance=toCamera.length();
                ratio=radius/Math.max(distance,1e-5f);
                if(distance>1e-5f)frame.rotate(new Quaternionf().rotationTo(0,0,1,toCamera.x,toCamera.y,toCamera.z));
            } else frame.rotate(camera);
            sphere.draw(buffer,frame,rgb|0xff000000,ratio,false);
            if(glow>0) sphere.draw(buffer,frame,white,ratio,true);
        }
        if(!rays || glow<=0 || ratio>=.998f)return out;
        boolean near=mesh==OrbMesh.NEAR;
        // Project the rays just in front of the surface, preserving their apparent size.
        frame.translate(0,0,flat?.002f:1.002f).scale(1-1.002f*ratio).rotateZ(angle);
        int pale=light(rgb,.64f);
        float strength=Math.min(1,glow/.7f);
        for(RayPoint p:near?RAYS:DISTANT_RAYS) {
            int color=p.band==0?0xffffff:p.band==1?pale:rgb;
            out.addVertex(frame,p.x,p.y,0).setColor((Math.round(p.alpha*strength)<<24)|color);
        }
        return out;
    }

    private record RayPoint(float x,float y,int band,int alpha) {}
    private static final RayPoint[] RAYS=buildRays(false), DISTANT_RAYS=buildRays(true);
    private static RayPoint[] buildRays(boolean distant) {
        var result=new ArrayList<RayPoint>();
        var random=new Random(535);
        for(int i=0;i<32;i++) {
            float angle=(i+.12f+random.nextFloat()*.38f)*6.283185f/32;
            float x=(float)Math.cos(angle),y=(float)Math.sin(angle);
            boolean longRay=i%4==0;
            float length=(longRay?1.38f:.78f)+random.nextFloat()*(longRay?.29f:.39f);
            float width=(longRay?.09f:.061f)*(.65f+.65f*random.nextFloat());
            // At distance the narrow highlight and its halo occupy the same pixels.
            if(distant) {
                float mid=length*.52f;
                int alpha=longRay?150:114;
                for(int sign:new int[]{-1,1}) {
                    float dx=sign*y*width*.78f,dy=sign*x*width*.78f;
                    var center=new RayPoint(0,0,0,230);
                    var bright=new RayPoint(x*mid,y*mid,1,alpha);
                    var edge=new RayPoint(x*mid-dx,y*mid+dy,1,0);
                    var tip=new RayPoint(x*length,y*length,2,0);
                    result.add(center);result.add(bright);result.add(edge);result.add(center);
                    result.add(bright);result.add(tip);result.add(tip);result.add(edge);
                }
                continue;
            }
            for(int layer=0;layer<2;layer++) {
                float w=width*(layer==0?1.7f:.33f);
                int alpha=(int)((longRay?1:.78)*(layer==0?98:223));
                float[] d={0,.35f,length*.62f,length}, widths={.005f,w*.8f,w,0}, power={1,.94f,.55f,0};
                for(int k=0;k<3;k++) for(int sign:new int[]{-1,1}) {
                    result.add(new RayPoint(x*d[k],y*d[k],k,(int)(power[k]*alpha)));
                    result.add(new RayPoint(x*d[k+1],y*d[k+1],k+1,(int)(power[k+1]*alpha)));
                    for(int j=k+1;j>=k;j--)
                        result.add(new RayPoint(x*d[j]-sign*y*widths[j],y*d[j]+sign*x*widths[j],j,0));
                }
            }
        }
        return result.toArray(RayPoint[]::new);
    }
}
