package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.nbt.CompoundTag;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Random;

/** Unit-radius geometry shared by the world and preview. Mesh construction never runs per projectile. */
final class OrbMesh {
    static final OrbMesh NEAR = new OrbMesh(48);
    static final OrbMesh MID = new OrbMesh(24);
    static final OrbMesh FAR = new OrbMesh(12);
    static OrbMesh forDistance(double distance, float diameter) {
        return distance < diameter*3.5 ? NEAR : distance < diameter*12 ? MID : FAR;
    }

    private static final float TAU = (float)(Math.PI*2);
    private final Vector3f[] normals;
    private final int[] indices;
    private final int[] colors;
    private final Strip ring, grid, spiral;
    private final Strip[] bolts = new Strip[8];

    private OrbMesh(int n) {
        int rows=n/2;
        normals=new Vector3f[(rows+1)*n];
        colors=new int[normals.length];
        indices=new int[rows*n*4];
        int at=0;
        for(int j=0;j<=rows;j++) {
            for(int i=0;i<n;i++) {
                int k=j*n+i, next=j*n+(i+1)%n;
                normals[k]=polar(TAU*i/n,(float)Math.PI*j/rows);
                if(j<rows) {
                    indices[at++]=k;
                    indices[at++]=next;
                    indices[at++]=next+n;
                    indices[at++]=k+n;
                }
            }
        }
        ring=loop(n*2,1,.022f);
        grid=loop(n,.84f,.009f);
        spiral=vortex(n*2);
        for(int i=0;i<bolts.length;i++) bolts[i]=bolt(n,new Random(4931+i));
    }

    private static Vector3f polar(float lon,float colat) {
        float r=(float)Math.sin(colat);
        return new Vector3f(r*(float)Math.cos(lon),r*(float)Math.sin(lon),(float)Math.cos(colat));
    }

    private static int tint(int rgb,float intensity,float white) {
        float f=intensity*(1-white);
        int w=(int)(255*white);
        return 0xff000000 | ((w+(int)((rgb>>16&255)*f))<<16)
                | ((w+(int)((rgb>>8&255)*f))<<8) | (w+(int)((rgb&255)*f));
    }

    private static void vertex(VertexConsumer out,Matrix4f pose,Vector3f p,int color) {
        out.addVertex(pose,p.x,p.y,p.z).setColor(color);
    }

    /** The color scratch buffer is used synchronously on the render thread only. */
    void core(VertexConsumer out,Matrix4f pose,int shape,int rgb,float age,float glow,Vector3f eye) {
        for(int i=0;i<normals.length;i++) {
            var n=normals[i];
            float edge=1-Math.min(1,Math.abs(n.dot(eye)));
            float rim=edge*edge*edge;
            float light=Math.max(0,-.48f*n.x+.72f*n.y+.5f*n.z);
            float shine=light*light;
            shine*=shine;
            float front=1-edge;
            float energy=.018f+glow*(.08f+.46f*front*front*front)+.57f*shine*shine+.66f*rim;
            if(shape==1) {
                float wave=(float)Math.sin(9*n.x+6*n.z+age*.13+2*Math.sin(n.y*7-age*.07));
                energy+=.4f*wave*wave*wave;
            }
            colors[i]=shape==2 ? tint(rgb,.035f+.96f*rim,.25f*rim*rim)
                    : tint(rgb,.72f+.28f*light,Math.clamp(energy,0,.99f));
        }
        for(int i:indices) vertex(out,pose,normals[i],colors[i]);
    }

    /** Each adjacent pair of edges forms a quad. A second strip gives a loop thickness edge-on. */
    private record Strip(Vector3f[] points) {
        void draw(VertexConsumer out,Matrix4f pose,int color) {
            draw(out,pose,color,255,1);
        }

        // Scale paired vertices around the strip centerline without rebuilding the mesh.
        private static void edge(VertexConsumer out,Matrix4f pose,Vector3f a,Vector3f b,float width,int color) {
            float k=(width-1)*.5f;
            out.addVertex(pose,a.x+(a.x-b.x)*k,a.y+(a.y-b.y)*k,a.z+(a.z-b.z)*k).setColor(color);
        }
        void draw(VertexConsumer out,Matrix4f pose,int color,int alpha,float width) {
            int bright=(alpha<<24) | (tint(color,1,.38f)&0xffffff);
            int base=(alpha<<24) | (tint(color,.92f,0)&0xffffff);
            for(int i=0;i<points.length;i+=4) {
                edge(out,pose,points[i],points[i+1],width,base);
                edge(out,pose,points[i+1],points[i],width,bright);
                edge(out,pose,points[i+2],points[i+3],width,bright);
                edge(out,pose,points[i+3],points[i+2],width,base);
            }
        }
    }

    private static void span(ArrayList<Vector3f> p,Vector3f a,Vector3f b,Vector3f u,Vector3f v) {
        p.add(new Vector3f(a).sub(u)); p.add(new Vector3f(a).add(u));
        p.add(new Vector3f(b).add(v)); p.add(new Vector3f(b).sub(v));
    }

    private static Strip loop(int steps,float radius,float width) {
        var p=new ArrayList<Vector3f>();
        var z=new Vector3f(0,0,width);
        for(int i=0;i<steps;i++) {
            var a=polar(TAU*i/steps,TAU/4).mul(radius);
            var b=polar(TAU*(i+1)/steps,TAU/4).mul(radius);
            span(p,a,b,new Vector3f(a).mul(width),new Vector3f(b).mul(width));
            span(p,a,b,z,z);
        }
        return new Strip(p.toArray(Vector3f[]::new));
    }

    private static Strip vortex(int steps) {
        var p=new ArrayList<Vector3f>();
        Vector3f last=null,side=null;
        for(int i=0;i<=steps;i++) {
            // Linear radius and angle keep the spacing between successive arms constant.
            float t=(float)i/steps, turn=TAU*.72f, angle=-turn*t;
            float c=(float)Math.cos(angle), s=(float)Math.sin(angle);
            var pos=new Vector3f(c,s,0).mul(1.09f*t);
            var width=new Vector3f(turn*t*c-s,turn*t*s+c,0).normalize()
                    .mul(.045f*Math.min(1,Math.min(t*5,(1-t)*4)));
            if(last!=null) span(p,last,pos,side,width);
            last=pos;
            side=width;
        }
        return new Strip(p.toArray(Vector3f[]::new));
    }

    private static Strip bolt(int steps,Random random) {
        var p=new ArrayList<Vector3f>();
        // Smooth radial arches with jagged lateral branches. Close the seam exactly.
        float phase=random.nextFloat()*TAU;
        int lobes=random.nextInt(2,5);
        var a=new Vector3f(.85f,0,0);
        for(int i=1;i<=steps;i++) {
            float lon=TAU*i/steps;
            float lift=Math.max(0,(float)Math.sin(lon*lobes+phase));
            float radius=.85f+.26f*lift+random.nextFloat(-.03f,.04f);
            var b=i==steps ? new Vector3f(.85f,0,0)
                    : polar(lon,TAU/4+random.nextFloat(-.17f,.17f)).mul(radius);
            var width=new Vector3f(a).cross(b).normalize().mul(.017f);
            span(p,a,b,width,width);
            if(i%5==0) {
                var tip=polar(lon+.16f,TAU/4+random.nextFloat(-.45f,.45f)).mul(radius+.09f);
                span(p,b,tip,new Vector3f(b).cross(tip).normalize().mul(.012f),new Vector3f());
            }
            a=b;
        }
        return new Strip(p.toArray(Vector3f[]::new));
    }

    // Distribute tapered beams across the sphere. Each has a triangular section
    // so it remains visible as it turns edge-on. Rotation stops at zero speed.
    private void burst(VertexConsumer out,Matrix4f pose,Matrix4f frame,int rgb,float angle,
                              int count,float width,float length) {
        // Trace the fading part of the sphere mask along each face. Use constant
        // vertex colors because shader packs can disable their interpolation.
        int color=(Math.round(135*Math.min(1,22f/count))<<24)|(tint(rgb,1,.12f)&0xffffff);
        for(int i=0;i<count;i++) {
            float tilt=(float)Math.acos(1-(2f*i+1)/count);
            float spin=i*2.399963f;
            float reach=length*(.82f+.18f*(float)Math.cos(spin*3+angle*1.5f));
            float spread=.092f*width*reach;
            frame.set(pose).rotateY(angle).rotateX(angle*.37f).rotateZ(spin).rotateY(tilt).rotateZ(spin+angle);
            for(int face=0;face<3;face++) {
                out.addVertex(frame,0,0,0).setUv(.34f,.5f).setColor(color);
                out.addVertex(frame,spread,0,reach).setUv(.499f,.5f).setColor(color);
                out.addVertex(frame,-.5f*spread,.8660254f*spread,reach).setUv(.499f,.5f).setColor(color);
                out.addVertex(frame,0,0,0).setUv(.34f,.5f).setColor(color);
                frame.rotateZ(TAU/3);
            }
        }
    }

    void shell(VertexConsumer out,Matrix4f pose,int layer,int rgb,float angle,float age,CompoundTag style) {
        int limit=switch(layer) { case 0 -> 6; case 3 -> 8; case 5 -> 48; default -> 12; };
        int count=style.contains("shellCount")?Math.clamp(style.getInt("shellCount"),1,limit):(layer==0?2:3);
        float width=style.contains("shellWidth")?Math.clamp(style.getFloat("shellWidth"),.1f,4f):1;
        var frame=new Matrix4f();
        switch(layer) {
            case 0 -> {
                float radius=style.contains("ringRadius")?Math.clamp(style.getFloat("ringRadius"),.8f,1.5f):1;
                for(int i=0;i<count;i++) {
                    float turn=count==2?i*1.51f:i*TAU/count;
                    float tilt=count==2 && i==1?.97f:1.04f;
                    ring.draw(out,frame.set(pose).rotateY(angle).rotateZ(turn).rotateX(tilt).scale(radius),
                            rgb,255,width/radius);
                }
            }
            case 2 -> {
                for(int i=0;i<5;i++) grid.draw(out,frame.set(pose).rotateY(angle+i*TAU/10),rgb);
                grid.draw(out,frame.set(pose).rotateX(TAU/4),rgb);
            }
            case 3 -> {
                for(int i=0;i<count;i++) bolts[((int)(age/2)+i*3)&7].draw(out,
                        frame.set(pose).rotateY(angle).rotateZ(i*TAU/count).rotateX(1.02f),rgb,255,width);
            }
            case 5 -> {
                float length=Math.clamp(style.getFloat("burstLength"),1f,4f);
                burst(out,pose,frame,rgb,angle,count,width,length);
            }
            case 4 -> {
                for(int i=0;i<count;i++) spiral.draw(out,frame.set(pose).rotateZ(angle+i*TAU/count),rgb,122,width);
            }
        }
    }
}
