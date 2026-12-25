package dev.sablelife.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.sablelife.boss.BossDesign;
import dev.sablelife.boss.BossDesign.Layer;
import dev.sablelife.boss.BossDesign.Skin;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import static dev.sablelife.boss.BossDesign.Option.*;

/** Same layout and draw path for the live overlay and editor. A zero return leaves the vanilla event intact. */
final class BossPainter {
    private static final List<String> COLORS=List.of("pink","blue","red","green","yellow","purple","white");
    private static final List<ResourceLocation> BASE=COLORS.stream().map(c->ResourceLocation.withDefaultNamespace("boss_bar/"+c+"_background")).toList();
    private static final List<ResourceLocation> FILL=COLORS.stream().map(c->ResourceLocation.withDefaultNamespace("boss_bar/"+c+"_progress")).toList();

    static int barHeight(Skin skin,int w) {
        return skin.get(style)==BossDesign.ARC?(w+1)/2:skin.get(height);
    }
    static boolean usesLayer(Skin skin,String key) {
        return !skin.geometric() || key.equals("icon");
    }
    static boolean available(Skin skin) {
        if(skin.get(style)==5 && skin.layers().isEmpty()) return false;
        for(var entry:skin.layers().entrySet())
            if(usesLayer(skin,entry.getKey()) && BossTextures.resolve(entry.getValue())==null) return false;
        return true;
    }

    static int draw(GuiGraphics g,Skin skin,BossMotion motion,Component name,float current,float max,
                    int center,int y,int room,int availableHeight) {
        if(room<40 || availableHeight<8 || !available(skin)) return 0;
        int w=Math.min(skin.get(width),Math.max(24,room-20)),h=barHeight(skin,w);
        int x=center-w/2;
        int above=3,below=h+3;
        for(var entry:skin.layers().entrySet()) {
            if(!usesLayer(skin,entry.getKey()))continue;
            Layer l=entry.getValue();
            int lh=l.height()>0?l.height():entry.getKey().equals("icon")?14:h;
            int top=(h-lh)/2+l.y();
            above=Math.max(above,-top);
            below=Math.max(below,top+lh);
        }
        if(above+below>availableHeight) return 0;
        long now=Util.getMillis();
        float ratio=Math.clamp(current/max,0,1);
        motion.update(skin,ratio,now);
        int alpha=skin.get(opacity)*255/100;
        int bright=skin.on(flash) && ratio*100<=skin.get(threshold)
                ?lighten(skin.get(health),.25+.25*Math.cos(now*.008)):skin.get(health);
        int top=y+above;
        // GuiGraphics 1.21.1 expects absolute scissor coordinates, even under a scaled preview pose.
        var mat=g.pose().last().pose();
        g.enableScissor((int)Math.floor((center-room/2)*mat.m00()+mat.m30()),
                (int)Math.floor((y-10)*mat.m11()+mat.m31()),
                (int)Math.ceil((center+(room+1)/2)*mat.m00()+mat.m30()),
                (int)Math.ceil((top+below)*mat.m11()+mat.m31()));
        try {
            label(g,name,skin,current,max,center,y-9,room,alpha);
            if(skin.geometric()) {
                BossGeometry.draw(g,skin,motion,x,top,w,h,alpha,bright);
            } else {
                boolean original=skin.get(style)==0 && !skin.settings().containsKey(health)
                        && !skin.settings().containsKey(background) && !skin.settings().containsKey(frame)
                        && !skin.on(flash) && skin.layers().isEmpty();
                if(original) sprite(g,BASE.get(skin.get(vanillaColor)),x,top,w,h,w,alpha);
                else layer(g,skin,"background",x,top,w,h,1,skin.get(background),alpha);
                if(motion.after>motion.fill) layer(g,skin,"trail",x,top,w,h,motion.after,skin.get(trailColor),alpha);
                if(original) sprite(g,FILL.get(skin.get(vanillaColor)),x,top,w,h,Math.round(w*motion.fill),alpha);
                else layer(g,skin,"health",x,top,w,h,motion.fill,bright,alpha);
                int count=Math.min(skin.get(segments),w/3);
                for(int i=1;i<count;i++) {
                    int sx=x+i*w/count;
                    g.fill(sx,top,sx+1,top+h,(alpha*3/4)<<24);
                }
                if(skin.layers().containsKey("frame")) layer(g,skin,"frame",x,top,w,h,1,skin.get(frame),alpha);
                else if(!original) border(g,skin,x,top,w,h,alpha);
            }
            if(skin.layers().containsKey("icon")) layer(g,skin,"icon",x,top,w,h,1,0xffffff,alpha);
        } finally {g.disableScissor();}
        return above+below+11;
    }
    private static void sprite(GuiGraphics g,ResourceLocation id,int x,int y,int w,int h,int part,int alpha) {
        if(part<=0)return;
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1,1,1,alpha/255f);
        try {g.blitSprite(id,w,h,0,0,x,y,part,h);g.flush();}
        finally {RenderSystem.setShaderColor(1,1,1,1);RenderSystem.disableBlend();}
    }
    private static void label(GuiGraphics g,Component name,Skin skin,float current,float max,int center,int y,int room,int alpha) {
        var font=Minecraft.getInstance().font;
        String amount=switch(skin.get(display)) {
            case 1 -> Math.round(100*current/max)+"%";
            case 2 -> Math.round(current)+" / "+Math.round(max);
            default -> "";
        };
        if(!skin.on(showName) && amount.isEmpty())return;
        if(!skin.on(nameMode)) {
            int space=Math.max(0,room-font.width(amount)-8);
            if(amount.isEmpty() && font.width(name)<=space) {
                g.drawString(font,name,center-font.width(name)/2,y,(alpha<<24)|0xffffff,true);
                return;
            }
            var text=skin.on(showName)?name.copy():Component.empty();
            if(font.width(text)>space) {
                var prefix=font.substrByWidth(text,Math.max(0,space-font.width("…")));
                text=Component.empty();
                var target=text;
                prefix.visit((style,part)->{
                    target.append(Component.literal(part).setStyle(style));
                    return java.util.Optional.empty();
                },net.minecraft.network.chat.Style.EMPTY);
                text.append("…");
            }
            if(!amount.isEmpty())text.append(Component.literal((skin.on(showName)?"  ":"")+amount).withColor(0xffffff));
            g.drawString(font,text,center-font.width(text)/2,y,(alpha<<24)|0xffffff,true);
            return;
        }
        String title=skin.on(showName)?name.getString():"";
        int left=room-font.width(amount)-8;
        if(font.width(title)>left)title=left<8?"":font.plainSubstrByWidth(title,left-6)+"…";
        String line=amount.isEmpty()?title:title.isEmpty()?amount:title+"  "+amount;
        g.drawString(font,line,center-font.width(line)/2,y,(alpha<<24)|skin.get(nameColor),true);
    }
    private static void layer(GuiGraphics g,Skin skin,String key,int x,int y,int w,int h,float fraction,int rgb,int alpha) {
        Layer l=skin.layers().get(key);
        if(l==null) {
            int size=Math.round(w*fraction);
            if(size<1)return;
            g.fill(x,y,x+size,y+h,(alpha<<24)|rgb);
            if(!key.equals("background") && skin.get(style)!=4) {
                g.fill(x,y,x+size,y+1,(alpha/3<<24)|0xffffff);
                g.fill(x,y+h-1,x+size,y+h,(alpha/3<<24));
            }
            return;
        }
        var image=BossTextures.resolve(l);
        boolean icon=key.equals("icon");
        int dw=l.width()==0?(icon?14:w):l.width(),dh=l.height()==0?(icon?14:h):l.height();
        int dx=x+(icon?-dw-3:(w-dw)/2)+l.x(),dy=y+(h-dh)/2+l.y();
        int fill=Math.round(dw*fraction);
        if(fill<=0 || image==null)return;
        int tint=l.tint();
        // With a supplied health/background texture the default multiplier is neutral.
        if(key.equals("frame") || key.equals("health") && (skin.settings().containsKey(health)||skin.on(flash))
                || key.equals("background") && skin.settings().containsKey(background)
                || key.equals("trail") && skin.settings().containsKey(trailColor)) tint=multiply(tint,rgb);
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor((tint>>16)/255f,((tint>>8)&255)/255f,(tint&255)/255f,alpha/255f);
        try {
            int sw=image.width(),sh=image.height();
            if(key.equals("frame")) frameSlices(g,image.key(),dx,dy,dw,dh,sw,sh);
            else g.blit(image.key(),dx,dy,fill,dh,0f,0f,Math.max(1,Math.round(sw*fraction)),sh,sw,sh);
        } finally {RenderSystem.setShaderColor(1,1,1,1);RenderSystem.disableBlend();}
    }
    // Preserve both axes of the corners. Only the edge strips and center can stretch.
    private static void frameSlices(GuiGraphics g,ResourceLocation image,int x,int y,int w,int h,int sw,int sh) {
        int ex=Math.min(6,Math.min(w,sw)/3),ey=Math.min(4,Math.min(h,sh)/3);
        for(int row=-1;row<=1;row++) {
            int dh=row==0?h-2*ey:ey;
            if(dh==0)continue;
            int v=row<0?0:row>0?sh-ey:ey;
            int dy=y+(row<0?0:row>0?h-ey:ey);
            for(int col=-1;col<=1;col++) {
                int dw=col==0?w-2*ex:ex;
                if(dw==0)continue;
                int u=col<0?0:col>0?sw-ex:ex;
                int dx=x+(col<0?0:col>0?w-ex:ex);
                g.blit(image,dx,dy,dw,dh,(float)u,(float)v,col==0?sw-2*ex:ex,row==0?sh-2*ey:ey,sw,sh);
            }
        }
    }
    private static int multiply(int a,int b){
        return (((a>>16)*(b>>16)/255)<<16) | ((((a>>8)&255)*((b>>8)&255)/255)<<8) | ((a&255)*(b&255)/255);
    }
    private static int lighten(int color,double factor) {
        int result=0;
        for(int i=0;i<=16;i+=8){
            int channel=(color>>i)&255;
            result|=(channel+(int)((255-channel)*factor))<<i;
        }
        return result;
    }
    // Fixed-size pixel ornaments, independent of the stretchable rails.
    private static void border(GuiGraphics g,Skin skin,int x,int y,int w,int h,int alpha) {
        int type=skin.get(style),a=alpha<<24;
        int base=switch(type) {case 1->0xd4aa72;case 2->0x64ecff;case 3->0xffda86;default->0xaba8b4;};
        int c=a|multiply(base,skin.get(frame)),dark=a|0x1b1921,light=a|lighten(c,.45);
        int end=x+w,bottom=y+h,mid=y+h/2;
        if(type==4){
            g.fill(x,bottom+1,end,bottom+2,c);
            return;
        }
        g.fill(x-1,y-1,end+1,y,c);
        g.fill(x-1,bottom,end+1,bottom+1,c);
        for(int sign=-1;sign<=1;sign+=2){
            int p=sign<0?x:end;
            g.fill(p,y,p+sign,bottom,c);
            switch(type){
                case 1 -> {
                    g.fill(p-sign,y-2,p+sign*6,bottom+2,dark);
                    g.fill(p,y-1,p+sign*5,bottom+1,c);
                    g.fill(p,y-1,p+sign*5,y,light);
                    g.fill(p+sign,mid-2,p+sign*4,mid+1,dark);
                    g.fill(p+sign*2,mid-1,p+sign*3,mid,light);
                    g.fill(p+sign*6,mid-2,p+sign*8,mid+2,c);
                    for(int i=0;i<3;i++)g.fill(p-sign*(3+3*i),y-3,p-sign*(5+3*i),y-1,c);
                }
                case 2 -> {
                    g.fill(p-sign*18,y-3,p,y-2,c);
                    g.fill(p,bottom+2,p-sign*10,bottom+3,c);
                    for(int i=0;i<3;i++) {
                        int q=p+sign*(2+i*2);
                        g.fill(q,y+i-1,q+sign,bottom-i+1,c);
                    }
                }
                case 3 -> {
                    for(int i=-3;i<=3;i++){
                        int radius=4-Math.abs(i);
                        g.fill(p+sign*(3-radius),mid+i,p+sign*(3+radius),mid+i+1,c);
                    }
                    g.fill(p+sign*2,mid-1,p+sign*4,mid+1,dark);
                    g.fill(p+sign*7,mid,p+sign*10,mid+1,light);
                    g.fill(p-sign*12,y-2,p-sign*5,y-1,c);
                    g.fill(p-sign*8,bottom+1,p-sign*6,bottom+3,c);
                }
            }
        }
    }
}
