package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.sablelife.boss.BossDesign.Skin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import java.util.ArrayList;

import static dev.sablelife.boss.BossDesign.*;
import static dev.sablelife.boss.BossDesign.Option.*;

/** One cached silhouette per visible bar. Only the two moving boundaries change with HP. */
final class BossGeometry {
    private static final int BODY=1, FRAME=2, DIVIDER=3;
    // Partial coverage of the outside and inside of the one-unit rim, in screen pixels.
    private static final int OUTER=256, INNER=512;
    private record Span(float left,float right,float y,int kind) {}
    private final int type,w,h,scale,thickness,count;
    private final Span[] spans;

    private BossGeometry(int type,int w,int h,int scale,int thickness,int count) {
        this.type=type; this.w=w; this.h=h; this.scale=scale;
        this.thickness=thickness; this.count=count;
        var rows=new ArrayList<Span>();
        for(int row=0;row<h*scale;row++){
            double y=(row+.5)/scale;
            int start=0,kind=0;
            for(int col=0;col<=w*scale;col++){
                int next=col==w*scale?0:sample((col+.5)/scale,y);
                if(next==kind)continue;
                if(kind!=0)rows.add(new Span(start/(float)scale,col/(float)scale,row/(float)scale,kind));
                start=col;
                kind=next;
            }
        }
        spans=rows.toArray(Span[]::new);
    }

    private int sample(double x,double y) {
        double r=w*.5, dx=Math.abs(x-r), dy=Math.abs(y-h*.5);
        double depth;
        if(type==ARC){
            double radius=Math.hypot(dx,h-y);
            double inner=Math.max(2,r-thickness);
            depth=Math.min(h-y,Math.min(r-radius,radius-inner));
        } else {
            double end=r-dx, side=h*.5-dy;
            depth=switch(type){
                case CAPSULE -> h*.5-Math.hypot(Math.max(0,h*.5-end),dy);
                case BEVEL -> Math.min(Math.min(end,side),(end+side-h*.30)/Math.sqrt(2));
                case DIAMOND -> Math.min(side,(end-dy)/Math.sqrt(2));
                default -> Math.min(end,side);
            };
        }
        if(scale>1){
            double coverage=depth*scale+.5;
            if(coverage<=0)return 0;
            if(coverage<1)return OUTER+(int)Math.round(coverage*255);
            double interior=coverage-scale;
            if(interior>0 && interior<1)return INNER+(int)Math.round(interior*255);
        }
        if(depth<0)return 0;
        if(depth<1)return FRAME;
        if(count>1){
            double p=type==ARC?Math.atan2(h-y,r-x)/Math.PI:x/w;
            double nearest=Math.rint(p*count);
            double length=type==ARC?Math.PI*(r-thickness*.5):w;
            double offset=(p-nearest/count)*length;
            if(nearest>0 && nearest<count && offset>=-.5 && offset<.5)return DIVIDER;
        }
        return BODY;
    }

    // A ray intersects each horizontal row at center - distance * cot(angle).
    private double boundary(float progress){
        if(type!=ARC)return Math.round(progress*w*scale)/(double)scale;
        if(progress<=0)return Double.NEGATIVE_INFINITY;
        if(progress>=1)return Double.POSITIVE_INFINITY;
        return -1/Math.tan(progress*Math.PI);
    }
    private float cut(double boundary,float row){
        if(type!=ARC)return (float)boundary;
        double x=w*.5+(h-row-.5/scale)*boundary;
        return Math.round(Math.clamp(x,0,w)*scale)/(float)scale;
    }

    static void draw(GuiGraphics g,Skin skin,BossMotion motion,int x,int y,int w,int h,int alpha,int bright){
        var matrix=g.pose().last().pose();
        double pixels=Minecraft.getInstance().getWindow().getGuiScale()*matrix.m00();
        int scale=skin.on(edge)?Math.clamp((int)Math.ceil(pixels),2,4):1;
        int type=skin.get(style), thickness=Math.min(skin.get(height),Math.max(4,w/2-2));
        int count=Math.min(skin.get(segments),w/3);
        var shape=motion.geometry;
        if(shape==null || shape.type!=type || shape.w!=w || shape.h!=h || shape.scale!=scale
                || shape.thickness!=thickness || shape.count!=count)
            motion.geometry=shape=new BossGeometry(type,w,h,scale,thickness,count);
        g.flush();
        var out=g.bufferSource().getBuffer(RenderType.gui());
        shape.paint(out,matrix,skin,motion,x,y,alpha,bright);
        g.flush();
    }

    private void paint(VertexConsumer out,Matrix4f matrix,Skin skin,BossMotion motion,int x,int y,int alpha,int bright){
        int a=alpha<<24, outline=a|skin.get(frame),empty=a|skin.get(background),damage=a|skin.get(trailColor);
        double fill=boundary(motion.fill),after=boundary(Math.max(motion.fill,motion.after));
        for(var s:spans){
            float left=x+s.left,right=x+s.right,top=y+s.y,bottom=y+(s.y+1f/scale);
            if(s.kind>=OUTER && s.kind<INNER){
                int opacity=alpha*(s.kind-OUTER)/255;
                if(opacity>0)quad(out,matrix,left,top,right,bottom,(opacity<<24)|skin.get(frame));
                continue;
            }
            if(s.kind==FRAME || s.kind==DIVIDER){
                quad(out,matrix,left,top,right,bottom,s.kind==FRAME?outline:a);
                continue;
            }
            float end=Math.clamp(x+cut(fill,s.y),left,right);
            float tail=after==fill?end:Math.clamp(x+cut(after,s.y),end,right);
            quad(out,matrix,left,top,end,bottom,shade(s.kind,outline,a|bright));
            quad(out,matrix,end,top,tail,bottom,shade(s.kind,outline,damage));
            quad(out,matrix,tail,top,right,bottom,shade(s.kind,outline,empty));
        }
    }

    private static int shade(int kind,int rim,int color){
        if(kind==BODY)return color;
        int weight=kind-INNER,result=color&0xff000000;
        for(int shift=0;shift<24;shift+=8)
            result|=(((rim>>shift&255)*(255-weight)+(color>>shift&255)*weight)/255)<<shift;
        return result;
    }

    private static void quad(VertexConsumer out,Matrix4f pose,float l,float t,float r,float b,int color){
        if(r<=l)return;
        out.addVertex(pose,l,t,0).setColor(color);
        out.addVertex(pose,l,b,0).setColor(color);
        out.addVertex(pose,r,b,0).setColor(color);
        out.addVertex(pose,r,t,0).setColor(color);
    }
}
