package dev.sablelife.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.sablelife.module.SpriteVisual;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** A single sprite is selected by texture ID, independently of registered particle types. */
final class SpritePickerScreen extends Screen {
    private static final ResourceLocation PREVIEW = ResourceLocation.fromNamespaceAndPath("sablelife","dynamic/sprite_picker");
    private final Screen parent;
    private final Consumer<SpriteVisual.Selection> choose;
    private final int period;
    private double spriteWidth, spriteHeight;
    private EditBox widthInput, heightInput;
    private final List<Button> rows = new ArrayList<>();
    private List<String> catalog = List.of(), matches = List.of();
    private EditBox search;
    private Button previous, next, apply, resetSize;
    private String selected;
    private int left, top, w, h, column, page, revision, frames;
    private long start;

    SpritePickerScreen(Screen parent, String current, int period, double spriteWidth, double spriteHeight, Consumer<SpriteVisual.Selection> choose) {
        super(tr("spriteLibrary"));
        this.parent=parent;
        this.choose=choose;
        this.period=Math.max(1,period);
        this.spriteWidth=spriteWidth;
        this.spriteHeight=spriteHeight;
        selected=current;
    }

    private static Component tr(String key) { return Component.translatable("dashboard.sablelife."+key); }

    private Button button(Component label,int x,int y,int width,Runnable click) {
        return addRenderableWidget(LifeUiStyle.button(label,left+x,top+y,width,16,click));
    }

    @Override protected void init() {
        String query=search==null?"":search.getValue();
        w=Math.min(420,width-16);
        h=Math.min(310,height-16);
        left=(width-w)/2;
        top=(height-h)/2;
        column=(w-30)/2;
        button(tr("back"),w-65,8,55,this::onClose);
        search=addRenderableWidget(new EditBox(font,left+10,top+32,column,16,tr("spriteSearch")));
        search.setSuggestion(query.isEmpty() ? " "+tr("spriteSearch").getString() : null);
        search.setMaxLength(SpriteVisual.MAX_ID);
        search.setValue(query);
        search.setResponder(s -> {
            search.setSuggestion(s.isEmpty() ? " "+tr("spriteSearch").getString() : null);
            filter(false);
        });
        rows.clear();
        int slots=Math.max(1,(h-100)/18+1);
        for(int i=0;i<slots;i++) {
            int row=i;
            rows.add(button(Component.empty(),10,i==slots-1?h-46:54+18*i,column,()->select(matches.get(page*rows.size()+row))));
        }
        previous=button(Component.literal("‹"),10,h-24,30,()->flip(-1));
        next=button(Component.literal("›"),column-20,h-24,30,()->flip(1));
        int half=(column-6)/2;
        resetSize=button(tr("spriteResetSize"),w-10-column,h-24,half,()->{
            String value=Double.toString(SpriteVisual.DEFAULT_SIZE);
            widthInput.setValue(value);
            heightInput.setValue(value);
        });
        apply=button(tr("spriteUse"),w-10-half,h-24,half,()->{
            if(apply.active && revision==SpriteTextures.generation()) {
                choose.accept(new SpriteVisual.Selection(selected,spriteWidth,spriteHeight));
                onClose();
            }
        });
        widthInput=dimension("spriteWidthShort",w-10-column,half,widthInput,spriteWidth);
        heightInput=dimension("spriteHeightShort",w-10-half,half,heightInput,spriteHeight);
        reload();
        setInitialFocus(search);
    }

    private EditBox dimension(String key,int x,int span,EditBox previous,double value) {
        var box=addRenderableWidget(new EditBox(font,left+x,top+h-46,span,16,tr(key)));
        box.setMaxLength(20);
        box.setValue(previous==null ? Double.toString(value) : previous.getValue());
        box.setTooltip(Tooltip.create(tr(key.equals("spriteWidthShort") ? "property_help.spriteSize" : "property_help.spriteHeight")));
        box.setResponder(s->updateDimensions());
        return box;
    }

    private double readSide(EditBox input,double last) {
        double value;
        try { value=Double.parseDouble(input.getValue()); }
        catch (NumberFormatException ignored) { value=Double.NaN; }
        boolean valid=SpriteVisual.Selection.validSide(value);
        input.setTextColor(valid ? 0xe0e0e0 : 0xff7777);
        if (!valid) apply.active=false;
        return valid ? value : last;
    }

    private void updateDimensions() {
        apply.active=frames>0;
        spriteWidth=readSide(widthInput,spriteWidth);
        spriteHeight=readSide(heightInput,spriteHeight);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (vertical!=0 && (widthInput.isMouseOver(x,y) || heightInput.isMouseOver(x,y))) {
            boolean wide=widthInput.isMouseOver(x,y);
            double value=wide ? spriteWidth : spriteHeight;
            double next=Math.clamp(Math.round((value+Math.signum(vertical)*.05)*100)/100.0,.05,8);
            (wide ? widthInput : heightInput).setValue(Double.toString(next));
            return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }

    private void collect(List<String> ids,String folder,boolean vanilla) {
        try {
            var files=minecraft.getResourceManager().listResources(folder,loc ->
                    loc.getNamespace().equals("minecraft")==vanilla && loc.getPath().startsWith(folder+"/")
                    && loc.getPath().endsWith(".png"));
            for(var loc:files.keySet()) {
                String id=loc.getNamespace()+":"+loc.getPath().substring(folder.length()+1,loc.getPath().length()-4);
                if(SpriteVisual.validId(id) && !SpriteVisual.builtin(id)) ids.add(id);
            }
        } catch(RuntimeException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Cannot list sprites in {}",folder,error);
        }
    }

    private void reload() {
        revision=SpriteTextures.generation();
        var ids=new ArrayList<String>();
        collect(ids,SpriteTextures.VANILLA,true);
        collect(ids,SpriteTextures.CUSTOM,false);
        ids.sort(String::compareTo);
        ids.addAll(0,SpriteVisual.BUILTINS);
        catalog=ids;
        filter(true);
    }

    private static String displayName(String id) {
        int index=SpriteVisual.BUILTINS.indexOf(id);
        if (index<0) return id;
        var field=dev.sablelife.module.ModuleFields.find("visual_shockwave","spriteTexture");
        return tr("choice_"+field.choiceKey(index)).getString();
    }

    private void filter(boolean keep) {
        String q=search.getValue().strip().toLowerCase(Locale.ROOT).replace(' ','_');
        matches=catalog.stream().filter(id->id.contains(q) || SpriteVisual.builtin(id)
                && displayName(id).toLowerCase(Locale.ROOT).replace(' ','_').contains(q)).toList();
        int index=keep?matches.indexOf(selected):-1;
        page=Math.max(0,index)/rows.size();
        select(matches.isEmpty()?"":matches.get(Math.max(0,index)));
    }

    private void flip(int delta) {
        int first=(page+delta)*rows.size();
        if(first<0 || first>=matches.size()) return;
        page+=delta;
        select(matches.get(first));
    }

    private void select(String id) {
        release();
        selected=id;
        if(!id.isEmpty()) {
            try {
                var image=SpriteTextures.decode(id,256*2048);
                try {
                    int count=image.getHeight()/image.getWidth();
                    minecraft.getTextureManager().register(PREVIEW,new DynamicTexture(image));
                    frames=count;
                    start=Util.getMillis();
                } catch(RuntimeException ex) {
                    image.close();
                    throw ex;
                }
            } catch(IOException | RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().debug("Sprite preview unavailable: {}",id,ex);
            }
        }
        updateDimensions();
        previous.active=page>0;
        next.active=(page+1)*rows.size()<matches.size();
        for(int i=0;i<rows.size();i++) {
            int n=page*rows.size()+i;
            Button b=rows.get(i);
            b.visible=n<matches.size();
            if(!b.visible) continue;
            String key=matches.get(n);
            b.setMessage(Component.literal((key.equals(id)?"✓ ":"")+displayName(key)));
            b.setTooltip(Tooltip.create(Component.literal(key)));
        }
    }

    private void release() {
        if(frames>0) minecraft.getTextureManager().release(PREVIEW);
        frames=0;
    }
    @Override public void tick() { if(revision!=SpriteTextures.generation()) reload(); }
    @Override public void removed() { release(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        int mid=left+w-10-column/2;
        g.fill(left-2,top-2,left+w+2,top+h+2,0xff9b614e);
        g.fill(left,top,left+w,top+h,0xff242632);
        g.drawString(font,title,left+10,top+12,0xffd9c4ed,false);
        g.drawCenteredString(font,tr("spritePreview"),mid,top+36,0xffd9c4ed);
        int pages=Math.max(1,Math.ceilDiv(matches.size(),rows.size()));
        g.drawCenteredString(font,(page+1)+" / "+pages,left+10+column/2,top+h-20,0xffd9c4ed);
        int size=Math.max(8,Math.min(128,Math.min(column-8,h-142))/8*8);
        int x=mid-size/2,y=top+50+(h-142-size)/2;
        if(frames==0) {
            g.drawCenteredString(font,tr(selected.isEmpty()?"spriteEmpty":"spriteInvalid"),mid,y+size/2,0xffddd5e0);
        } else {
            for(int i=0;i<size;i+=8) for(int j=0;j<size;j+=8)
                g.fill(x+i,y+j,x+i+8,y+j+8,((i+j)/8%2==0)?0xff393945:0xff484854);
            int frame=(int)((Util.getMillis()-start)/(period*50L)%frames);
            g.flush();
            RenderSystem.enableBlend();
            try {
                double scale=size/Math.max(1,Math.max(spriteWidth,spriteHeight));
                int pw=Math.max(1,(int)Math.round(spriteWidth*scale));
                int ph=Math.max(1,(int)Math.round(spriteHeight*scale));
                g.blit(PREVIEW,x+(size-pw)/2,y+(size-ph)/2,pw,ph,0f,frame*size,size,size,size,size*frames);
                g.flush();
            } finally { RenderSystem.disableBlend(); }
        }
        String label=font.width(selected)>column?"…"+font.plainSubstrByWidth(selected,column-10,true):selected;
        g.drawCenteredString(font,label,mid,top+h-83,0xffeee5f1);
        g.drawCenteredString(font,tr("spriteWidthShort"),widthInput.getX()+widthInput.getWidth()/2,top+h-60,0xffd9c4ed);
        g.drawCenteredString(font,tr("spriteHeightShort"),heightInput.getX()+heightInput.getWidth()/2,top+h-60,0xffd9c4ed);
    }
}
