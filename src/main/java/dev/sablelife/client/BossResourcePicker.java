package dev.sablelife.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import dev.sablelife.boss.BossDesign;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static dev.sablelife.client.BossAppearanceScreen.tr;

/** List effective pack resources once per reload. Decode only the highlighted entry. */
final class BossResourcePicker extends Screen {
    private static final String PNG="textures/sablelife/bossbar", JSON="sablelife/bossbars";
    private final BossAppearanceScreen parent;
    private final Consumer<String> choose;
    private final Consumer<BossDesign> theme;
    private final BossMotion motion=new BossMotion();
    private BossDesign design;
    private BossTextures.Image image;
    private final List<Button> rows = new ArrayList<>();
    private List<String> catalog = List.of(), matches = List.of();
    private EditBox search;
    private Button previous, next, apply;
    private String selected;
    private int left, top, w, h, column, page, revision;

    BossResourcePicker(BossAppearanceScreen parent,String current,Consumer<String> choose,Consumer<BossDesign> theme){
        super(tr(theme==null?"browse":"themes"));
        this.parent=parent;
        this.choose=choose;
        this.theme=theme;
        selected=current;
    }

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
        button(Component.translatable("dashboard.sablelife.back"),w-65,8,55,this::onClose);
        search=addRenderableWidget(new EditBox(font,left+10,top+32,column,16,tr("findResource")));
        search.setSuggestion(query.isEmpty() ? " "+tr("findResource").getString() : null);
        search.setMaxLength(96);
        search.setValue(query);
        search.setResponder(s -> {
            search.setSuggestion(s.isEmpty() ? " "+tr("findResource").getString() : null);
            filter(false);
        });
        rows.clear();
        for(int i=0;i<Math.max(1,(h-82)/18);i++) {
            int row=i;
            rows.add(button(Component.empty(),10,54+18*i,column,()->select(matches.get(page*rows.size()+row))));
        }
        previous=button(Component.literal("‹"),10,h-24,30,()->flip(-1));
        next=button(Component.literal("›"),column-20,h-24,30,()->flip(1));
        apply=button(tr("useResource"),w-10-column,h-24,column,()->{
            if(parent.valid() && apply.active && revision==BossTextures.generation()) {
                if(theme==null) choose.accept(selected); else theme.accept(design);
                onClose();
            }
        });
        reload();
        setInitialFocus(search);
    }

    private void reload() {
        revision=BossTextures.generation();
        String folder=theme==null?PNG:JSON;
        String suffix=theme==null?".png":".json";
        var ids=new ArrayList<String>();
        try {
            var files=minecraft.getResourceManager().listResources(folder,loc ->
                    loc.getPath().startsWith(folder+"/") && loc.getPath().endsWith(suffix));
            for(var loc:files.keySet()){
                var path=loc.getPath();
                var id=loc.getNamespace()+":"+path.substring(folder.length()+1,path.length()-suffix.length());
                try { BossDesign.Layer.texture(id); ids.add(id); }
                catch(IllegalArgumentException ignored) { /* Not a supported texture ID. */ }
            }
        } catch(RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Unable to list boss resources in {}",folder,ex);
        }
        ids.sort(String::compareTo);
        catalog=ids;
        filter(true);
    }

    private BossDesign readTheme(String id) throws IOException {
        var key=ResourceLocation.parse(id);
        var file=key.withPath(JSON+"/"+key.getPath()+".json");
        try(var stream=minecraft.getResourceManager().open(file)) {
            var bytes=stream.readNBytes(BossDesign.MAX_TEXT+1);
            if(bytes.length>BossDesign.MAX_TEXT) throw new IOException("Boss theme too large");
            return BossDesign.decode(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private void filter(boolean keep) {
        String q=search.getValue().strip().toLowerCase(Locale.ROOT).replace(' ','_');
        matches=catalog.stream().filter(id->id.contains(q)).toList();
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
        BossTextures.releasePreviews();
        selected=id;
        motion.reset();
        design=null;
        image=null;
        apply.active=false;
        if(!id.isEmpty()) BossTextures.preview(()->{
            try {
                if(theme==null) {
                    image=BossTextures.resolve(BossDesign.Layer.texture(id));
                    apply.active=image!=null;
                } else {
                    var candidate=readTheme(id);
                    if(BossPainter.available(candidate.normal()) && candidate.phases().stream()
                            .allMatch(p->BossPainter.available(p.skin()))) {
                        design=candidate;
                        apply.active=true;
                    }
                }
            } catch(IOException | RuntimeException invalid) {
                com.mojang.logging.LogUtils.getLogger().debug("Boss preview unavailable: {}",id,invalid);
            }
        });
        previous.active=page>0;
        next.active=(page+1)*rows.size()<matches.size();
        for(int i=0;i<rows.size();i++) {
            int n=page*rows.size()+i;
            Button b=rows.get(i);
            b.visible=n<matches.size();
            if(!b.visible) continue;
            String key=matches.get(n);
            b.setMessage(Component.literal((key.equals(id)?"✓ ":"")+key));
            b.setTooltip(Tooltip.create(Component.literal(key)));
        }
    }

    @Override public void tick() {
        if(!parent.valid()){minecraft.setScreen(null);return;}
        if(revision!=BossTextures.generation()) reload();
    }
    @Override public void removed(){BossTextures.releasePreviews();}
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        int mid=left+w-10-column/2;
        g.fill(left-2,top-2,left+w+2,top+h+2,0xff9b614e);
        g.fill(left,top,left+w,top+h,0xff242632);
        g.drawString(font,title,left+10,top+12,0xffd9c4ed,false);
        g.drawCenteredString(font,tr("resourcePreview"),mid,top+36,0xffd9c4ed);
        int pages=Math.max(1,Math.ceilDiv(matches.size(),rows.size()));
        g.drawCenteredString(font,(page+1)+" / "+pages,left+10+column/2,top+h-20,0xffd9c4ed);
        int x=mid-column/2, y=top+54, tall=h-112;
        g.fill(x,y,x+column,y+tall,0xff161722);
        if(!apply.active || revision!=BossTextures.generation()) {
            var msg=tr(selected.isEmpty()?(theme==null?"noTextures":"noThemes"):"resourceInvalid");
            g.drawWordWrap(font,msg,x+6,y+8,column-12,0xffddd5e0);
        } else if(image!=null) {
            float scale=Math.min((column-8f)/image.width(),(tall-8f)/image.height());
            int iw=Math.max(1,(int)(image.width()*scale)),ih=Math.max(1,(int)(image.height()*scale));
            g.flush();
            RenderSystem.enableBlend();
            try {
                g.blit(image.key(),mid-iw/2,y+(tall-ih)/2,iw,ih,0,0,image.width(),image.height(),image.width(),image.height());
                g.flush();
            } finally {RenderSystem.disableBlend();}
        } else {
            int hp=design.phases().isEmpty()?75:100-(int)(net.minecraft.Util.getMillis()/65%101);
            var skin=design.select(hp,100);
            float scale=Math.min(1f,Math.min((column-4f)/(skin.get(BossDesign.Option.width)+80),
                    (tall-4f)/(BossPainter.barHeight(skin,skin.get(BossDesign.Option.width))+72)));
            g.enableScissor(x,y,x+column,y+tall);
            g.pose().pushPose();
            try {
                g.pose().translate(mid,y+tall/2f,0);
                g.pose().scale(scale,scale,1);
                int height=BossPainter.barHeight(skin,skin.get(BossDesign.Option.width));
                BossTextures.preview(()->BossPainter.draw(g,skin,motion,parent.previewName(),hp,100,
                        0,-height/2-7,(int)(column/scale),(int)(tall/scale)));
            } finally {g.pose().popPose();g.disableScissor();}
        }
        String label=font.width(selected)>column?"…"+font.plainSubstrByWidth(selected,column-10,true):selected;
        g.drawCenteredString(font,label,mid,top+h-46,0xffeee5f1);
    }
}
