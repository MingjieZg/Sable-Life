package dev.sablelife.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.sablelife.module.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Local examples only. Browsing never triggers world, camera or combat effects. */
public final class EffectPreview {
    private final VirtualModule module;
    private int last=-1;
    private long start;
    private ShieldGrid shieldGrid;
    private SphericalShield sphereShape;
    private SphericalShieldGeometry sphere;
    private double sphereRadius;
    private float shieldRadius;
    private DeployableShieldGeometry shield;
    private final int color;

    public EffectPreview(VirtualModule module) {
        this.module=module;
        var rgb=ModuleColors.vector(module,"visualColor");
        color=Math.round(rgb.x*255)<<16 | Math.round(rgb.y*255)<<8 | Math.round(rgb.z*255);
    }

    public void render(GuiGraphics g,Font font,int index,Component name,int x,int y,int width,int height) {
        if (last!=index) { last=index; start=Util.getMillis(); }
        double time=(Util.getMillis()-start)*.001;
        int cx=x+width/2,cy=y+height/2;
        g.fill(x,y,x+width,y+height,0xff131621);
        g.enableScissor(x,y,x+width,y+height);
        try {
            boolean distortion=index==0 || index==1 || index==HeatHaze.PATTERN;
            switch(index) {
                case 0,1,HeatHaze.PATTERN -> wall(g,index,cx,cy,width,height,time);
                case 8 -> {
                    var text=PatternVisual.SYMBOLS.get((int)module.value("visualSymbol"));
                    g.pose().pushPose();
                    g.pose().translate(cx,cy,0);
                    g.pose().scale(2,2,1);
                    g.drawCenteredString(font,text,0,-4,0xff000000|color);
                    g.pose().popPose();
                }
                case SpriteVisual.PATTERN -> sprite(g,cx,cy,height,time);
                default -> geometry(g,index,cx,cy,width,height,time);
            }
            if (distortion) g.fill(x,y,x+font.width(name)+10,y+15,0xd0131621);
            g.drawString(font,name,x+5,y+4,0xffd9c4ed,false);
        } finally { g.disableScissor(); }
    }

    private void sprite(GuiGraphics g,int cx,int cy,int height,double time) {
        String id=SpriteVisual.selectedTexture(module);
        var sheet=SpriteTextures.resolve(id.isEmpty()?SpriteVisual.DOT:id);
        if (sheet==null) return;
        double w=module.value("spriteSize"),h=module.value("spriteHeight");
        double scale=height*.7/Math.max(w,h);
        int pw=Math.max(1,(int)(w*scale)),ph=Math.max(1,(int)(h*scale));
        int frame=module.value("spriteAnimation")==1 ? (int)(time*20/module.value("spritePeriod"))%sheet.frames() : 0;
        g.flush();
        RenderSystem.enableBlend();
        try { g.blit(sheet.key(),cx-pw/2,cy-ph/2,pw,ph,0,frame*16,16,16,16,16*sheet.frames()); }
        finally { RenderSystem.disableBlend(); }
    }

    // Warp a shared grid so neighboring block faces stay joined at their seams.
    private static final ResourceLocation IRON=ResourceLocation.withDefaultNamespace("block/iron_block");
    private static final ResourceLocation TILES=ResourceLocation.withDefaultNamespace("block/deepslate_tiles");

    private void wall(GuiGraphics g,int index,int cx,int cy,int width,int height,double time) {
        var atlas=Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        var light=atlas.apply(IRON);
        var dark=atlas.apply(TILES);
        boolean heat=index==HeatHaze.PATTERN;
        double strength=module.value(index==1?"shockRadialStrength":"shockDistortion");
        double t=time*module.value("visualSpeed");
        double phase=time%1;
        if (index==0 && module.value("shockReverse")==1) phase=1-phase;
        int tile=Math.clamp(height/4,16,32);
        int cols=(width+tile-1)/(2*tile)+1,rows=(height+tile-1)/(2*tile)+1;
        g.flush();
        var old=RenderSystem.getShader();
        int texture=RenderSystem.getShaderTexture(0);
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0,TextureAtlas.LOCATION_BLOCKS);
            int samples=index==1?12:1;
            if (samples>1) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
            }
            for(int layer=0;layer<samples;layer++) {
                double stretch=layer*.18*strength*(1-phase)/11;
                if(samples>1) RenderSystem.setShaderColor(1,1,1,1f/(layer+1));
                var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
                var pose=g.pose().last().pose();
                for(int j=-rows;j<rows;j++) for(int i=-cols;i<cols;i++) {
                    var sprite=((i+j)&1)==0?light:dark;
                    int n=index==1 || Math.abs((i+.5)*tile)>height*.55+tile ? 1 : 12;
                    for(int v=0;v<n;v++) for(int u=0;u<n;u++) for(int k=0;k<4;k++) {
                        float fx=(u+(k>=2?1:0))/(float)n,fy=(v+(k==1||k==2?1:0))/(float)n;
                        float x=(i+fx)*tile,y=(j+fy)*tile;
                        double dx=0,dy=0;
                        if(index==1) {
                            dx=x*stretch;
                            dy=y*stretch;
                        } else if(heat) {
                            double h=.5-y/height;
                            if(h>0 && h<1) {
                                double p=x/(height*.84)+.045*h*Math.sin(9*h-3*t);
                                double fade=Math.clamp((.32+.14*h-Math.abs(p))*4,0,1)*Math.min(1,h*14)*(1-h*h);
                                double a=Math.sin(27*h-9*t+2*Math.sin(22*p+8*h-5*t));
                                double b=Math.sin(47*h-14*t-13*p+1.4*a);
                                dx=-(a+.44*b)*fade*height*.064*strength;
                            }
                        } else {
                            double radius=Math.sqrt(x*x+y*y)/height;
                            double d=(radius-phase*.46)/.095;
                            double bend=.39*Math.exp(-d*d);
                            double factor=bend*strength*Math.clamp((.5-radius)*8,0,1);
                            dx=x*factor;
                            dy=y*factor;
                        }
                        buffer.addVertex(pose,cx+x+(float)dx,cy+y+(float)dy,0).setUv(sprite.getU(fx),sprite.getV(fy));
                    }
                }
                BufferUploader.drawWithShader(buffer.buildOrThrow());
            }
        } finally {
            if(index==1) {
                RenderSystem.setShaderColor(1,1,1,1);
                RenderSystem.disableBlend();
            }
            RenderSystem.setShaderTexture(0,texture);
            RenderSystem.setShader(()->old);
        }
    }

    private double shieldProgress(double time) {
        double travel = ShieldVisualPacket.transitionTicks(module.value("visualSpeed")) / 20d;
        double cycle = 2*travel+1.3;
        double phase = (time+.08) % cycle;
        return Math.min(1, Math.min(phase,cycle-phase)/travel);
    }

    private void geometry(GuiGraphics g,int index,int cx,int cy,int panelWidth,int height,double time) {
        List<PatternGeometry.Stroke> strokes;
        if (index==ShieldVisualPacket.MODULE_PATTERN) {
            var grid = ShieldGrid.from(module);
            float radius = (float)module.value("visualSize");
            if (shield==null || !java.util.Objects.equals(grid,shieldGrid) || radius!=shieldRadius) {
                shieldGrid=grid;
                shieldRadius=radius;
                shield=grid==null ? new DeployableShieldGeometry(radius) : new DeployableShieldGeometry(grid);
            }
            strokes=shield.strokes(shieldProgress(time));
        } else if(index==SphericalShield.PATTERN){
            var shape=SphericalShield.from(module);
            double radius=module.legacyDome()?1:module.value("sphereRadius");
            if(sphere==null || !java.util.Objects.equals(shape,sphereShape) || sphereRadius!=radius) {
                sphereShape=shape;
                sphereRadius=radius;
                sphere=new SphericalShieldGeometry(radius,shape);
            }
            strokes=sphere.strokes(shieldProgress(time));
        } else strokes=PatternGeometry.strokes(index-2,(time*20)%42,42,module.value("visualSpeed"),1);
        if (strokes.isEmpty()) return;
        g.flush();
        var old=RenderSystem.getShader();
        RenderSystem.enableBlend();
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            var pose=g.pose().last().pose();
            float scale=height*.39F;
            if (index==ShieldVisualPacket.MODULE_PATTERN) {
                scale=shieldGrid==null ? scale/shieldRadius
                        : Math.min(panelWidth*.84F/shieldGrid.width(),height*.8F/shieldGrid.height());
            }
            if(index==SphericalShield.PATTERN && module.legacyDome())cy+=Math.round(scale*.24f);
            if(index==SphericalShield.PATTERN && !module.legacyDome()){
                double half=Math.toRadians(sphereShape.arc()/2);
                double extent=Math.sin(Math.min(Math.PI/2,half));
                scale=(float)(height*.43/(sphereRadius*extent));
                cy+=(int)(scale*sphereRadius*.45*(1+Math.cos(half)));
            }
            // The fracture mesh uses the marked wall's downward Y axis. Its X axis also
            // points left when viewed from outside. Keep depth skew in screen space.
            boolean downwardY = index == 4 || index==ShieldVisualPacket.MODULE_PATTERN;
            float scaleY = downwardY ? scale : -scale;
            boolean barrier = index==ShieldVisualPacket.MODULE_PATTERN || index==SphericalShield.PATTERN;
            double phase = PatternGeometry.glowPhase(barrier && module.value("shieldGlow")==1,time*20,module.value("visualSpeed"));
            for (var s:strokes) {
                float x1=cx+scale*project(s.a(),index),x2=cx+scale*project(s.b(),index);
                float y1=cy+scaleY*vertical(s.a(),index),y2=cy+scaleY*vertical(s.b(),index);
                double length=Math.max(.01,Math.hypot(x2-x1,y2-y1));
                float width=(float)(Math.max(.65,s.width()*scale*(barrier?.5:1))/length);
                float dx=(y2-y1)*width,dy=(x1-x2)*width;
                int rgba=(Math.clamp(Math.round(s.alphaAt(phase)*255),0,255)<<24)|color;
                buffer.addVertex(pose,x1-dx,y1-dy,0).setColor(rgba);
                buffer.addVertex(pose,x2-dx,y2-dy,0).setColor(rgba);
                buffer.addVertex(pose,x2+dx,y2+dy,0).setColor(rgba);
                buffer.addVertex(pose,x1+dx,y1+dy,0).setColor(rgba);
            }
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        } finally { RenderSystem.disableBlend(); RenderSystem.setShader(()->old); }
    }

    private static float vertical(Vec3 v,int index){
        return (float)(index==20 ? .43*v.y+.90*v.z : v.y);
    }
    private static float project(Vec3 v,int index) {
        if (index==15 || index==18 || index==19) return (float)(v.z-1.5+.32*v.x);
        if(index==20)return (float)v.x;
        if (index == ShieldVisualPacket.MODULE_PATTERN) return (float)v.x;
        if (index == 4) return (float)(-v.x + .25*v.z);
        return (float)(index==5 ? v.z-1.3+.2*v.x : v.x+.25*v.z);
    }
}
