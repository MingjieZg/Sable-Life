package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;

/** The core and both rotating frames share one pixel grid at all viewing distances. */
final class OrbCrystal {
    private static final int OUTER_PIXELS=20;
    private static final float PIXEL_WIDTH=1.3f/OUTER_PIXELS;
    private static final Tile[][] LAYERS={tiles(12,true),tiles(16,false),tiles(OUTER_PIXELS,false)};
    private record Tile(Vector3f a,Vector3f b,Vector3f c,Vector3f d,int tone,int alpha) {}

    private static Vector3f corner(int face,int x,int y,int n) {
        int axis=face/2;
        float half=n*.5f;
        return new Vector3f().setComponent(axis,face%2==0?half:-half)
                .setComponent((axis+1)%3,x-half).setComponent((axis+2)%3,y-half).mul(PIXEL_WIDTH);
    }

    private static Tile[] tiles(int n,boolean solid) {
        var result=new ArrayList<Tile>();
        for(int face=0;face<6;face++) for(int y=0;y<n;y++) {
            // Merge adjacent pixels of equal tint within a row.
            for(int x=0;x<n;) {
                int start=x;
                int color=pixel(n,x,y,solid);
                x++;
                while(x<n && pixel(n,x,y,solid)==color) x++;
                result.add(new Tile(corner(face,start,y,n),corner(face,x,y,n),corner(face,x,y+1,n),
                        corner(face,start,y+1,n),color>>8,color&255));
            }
        }
        return result.toArray(Tile[]::new);
    }

    private static int pixel(int n,int x,int y,boolean solid) {
        // Mirror one octant so each face, shared edge and corner has identical shading.
        int u=Math.min(x,n-1-x),v=Math.min(y,n-1-y);
        int edge=Math.min(u,v),along=Math.max(u,v),half=n/2-1;
        if(solid) {
            // Soft square rings with a slightly brighter center and darker corners.
            float t=(3*edge+along)/(4f*half);
            int tone=Math.round(16*t);
            return (tone<<8)|255;
        }
        if(edge==0) {
            int tone=14-Math.round(6f*along/half);
            return (tone<<8)|212;
        }
        if(edge==1 && along<=half/3) return (11<<8)|116;
        if(edge>=2 && u+v==half) return (13<<8)|43;
        return (7<<8)|13;
    }

    // Desaturate toward the selected color's grey, then blend up to the central highlight.
    private static int[] palette(int rgb,float glow) {
        int[] colors=new int[17];
        float grey=((rgb>>16&255)+(rgb>>8&255)+(rgb&255))/3f;
        for(int i=0;i<colors.length;i++) {
            float t=i/16f;
            float white=t*t*(.38f+.53f*glow);
            float shade=.44f+.56f*t;
            for(int shift=0;shift<=16;shift+=8) {
                float channel=.39f*(rgb>>shift&255)+.61f*grey;
                colors[i]|=Math.round(channel*shade*(1-white)+255*white)<<shift;
            }
        }
        return colors;
    }

    static void draw(VertexConsumer out,Matrix4f pose,int rgb,float angle,float glow) {
        int[] colors=palette(rgb,glow);
        var frame=new Matrix4f();
        for(int layer=0;layer<LAYERS.length;layer++) {
            float turn=angle*switch(layer){case 0->.24f;case 1->.32f;default->-.24f;};
            frame.set(pose).rotateY(turn+layer).rotateX(.69f).rotateZ(.7854f);
            for(var tile:LAYERS[layer]) {
                int color=colors[tile.tone]|tile.alpha<<24;
                vertex(out,frame,tile.a,color);
                vertex(out,frame,tile.b,color);
                vertex(out,frame,tile.c,color);
                vertex(out,frame,tile.d,color);
            }
        }
    }
    private static void vertex(VertexConsumer out,Matrix4f frame,Vector3f p,int color) {
        out.addVertex(frame,p.x,p.y,p.z).setColor(color);
    }
}
