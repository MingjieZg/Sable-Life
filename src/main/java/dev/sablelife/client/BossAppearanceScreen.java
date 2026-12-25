package dev.sablelife.client;

import dev.sablelife.boss.BossDesign;
import dev.sablelife.boss.BossDesign.Layer;
import dev.sablelife.boss.BossDesign.Option;
import dev.sablelife.boss.BossDesign.Skin;
import dev.sablelife.boss.BossPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.io.IOException;
import java.util.*;
import java.util.function.*;

/** A local draft. The server accepts a complete design only against the opening revision. */
public final class BossAppearanceScreen extends Screen {
    private static final List<String> PAGES=List.of("basic","animation","layers","phases","presets");
    private final HeartSettingsScreen parent;
    private final BossMotion motion=new BossMotion();
    private final BossPresetLibrary library;
    private final List<Runnable> painters=new ArrayList<>();
    private final Map<EditBox,IntConsumer> wheels=new LinkedHashMap<>();
    private final Set<EditBox> errors=new HashSet<>();
    private final Map<String,Button> controls=new HashMap<>();
    private BossDesign draft,saved;
    private UUID revision;
    private int page,stage=100,hp=85,threshold=60,layerIndex;
    private int left,top,w,h,cw,stride,bh;
    private int awaiting;
    private boolean discard,confirmDelete,conflict,editable;
    private String preset="",newName="",notice="";
    private GuiGraphics graphics;
    private Button save,back;
    private EditBox asset;
    private int col,row;
    private final Component sample;
    Component previewName(){return sample;}

    static Component tr(String key,Object... args){return Component.translatable("boss.sablelife."+key,args);}
    static boolean supported(CompoundTag data) {
        var player=Minecraft.getInstance().player;
        return data.hasUUID("BossRevision") && !data.getBoolean("BossInvalid") && player!=null
                && NetworkRegistry.hasChannel(player.connection,BossPackets.Edit.TYPE.id());
    }
    BossAppearanceScreen(HeartSettingsScreen parent) {
        super(tr("open"));
        this.parent=parent;
        var data=parent.getMenu().snapshot();
        String name=data.getString("name");
        sample=name.isBlank()?Component.translatable("entity.sablelife.creature"):dev.sablelife.heart.CreatureNames.formatted(name);
        draft=saved=BossDesign.decode(data.getString("BossDesign"));
        revision=data.getUUID("BossRevision");
        editable=canEdit(data);
        library=new BossPresetLibrary(Minecraft.getInstance().gameDirectory.toPath());
        try{library.load();}catch(IOException failure){libraryFailure(failure);}
        preset=library.names().isEmpty()?"":library.names().getFirst();
    }
    boolean valid(){return minecraft.player!=null && minecraft.player.containerMenu==parent.getMenu();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        if(valid() && !draft.equals(saved) && !discard) {
            discard=true; notice="discard"; back.setMessage(tr("discardButton")); return;
        }
        minecraft.setScreen(valid()?parent:null);
    }
    private void resetNotice(){
        discard=confirmDelete=false;
        notice="";
        if(back!=null)back.setMessage(Component.translatable("dashboard.sablelife.back"));
    }
    private void commit(){
        if(!canSave() || !valid())return;
        try {
            submitted=draft;
            PacketDistributor.sendToServer(new BossPackets.Edit(parent.getMenu().containerId,revision,submitted.encode()));
            awaiting=100;
            notice="waiting";
            save.active=false;
        }catch(IllegalArgumentException invalid){notice="invalid";}
    }
    @Override public void tick(){
        if(!valid()){minecraft.setScreen(null);return;}
        var data=parent.getMenu().snapshot();
        if(!data.hasUUID("BossRevision")){
            editable=false;
            save.active=canSave();
            return;
        }
        var current=data.getUUID("BossRevision");
        if(!current.equals(revision)){
            if(submitted!=null && !data.getBoolean("BossInvalid")
                    && submitted.equals(BossDesign.decode(data.getString("BossDesign")))) {
                saved=submitted;
                submitted=null;
                revision=current;
                notice="saved";
            } else conflict=true;
            awaiting=0;
        }
        if(awaiting>0 && --awaiting==0)notice="rejected";
        editable=canEdit(data);
        save.active=canSave();
    }
    private static boolean canEdit(CompoundTag data){
        return data.getBoolean("LiveControls") && !data.getBoolean("BossInvalid");
    }
    private boolean canSave(){
        return !conflict && editable && awaiting==0 && !draft.equals(saved) && errors.isEmpty();
    }
    private BossDesign submitted;
    private Skin selected(){return draft.select(stage,100);}
    private void update(Skin skin){draft=draft.skin(stage,skin);resetNotice();}
    private void select(int value){
        stage=hp=value;
        threshold=stage==100?freeThreshold():value;
        motion.reset(); rebuildWidgets();
    }
    private int freeThreshold(){
        for(int i:new int[]{60,25,75,50,10})if(!exists(i))return i;
        for(int i=99;i>0;i--)if(!exists(i))return i;
        return 1;
    }
    private boolean exists(int value){return draft.phases().stream().anyMatch(p->p.at()==value);}
    private void cyclePhase(int step){
        var values=new ArrayList<Integer>();
        values.add(100);
        draft.phases().reversed().forEach(p->values.add(p.at()));
        select(values.get(Math.floorMod(values.indexOf(stage)+step,values.size())));
    }
    private void changePhase(boolean move){
        if(exists(threshold) || move && stage==100){notice="duplicate";return;}
        if(!move && draft.phases().size()>=BossDesign.MAX_PHASES){notice="full";return;}
        var skin=selected();
        if(move)draft=draft.skin(stage,null);
        draft=draft.skin(threshold,skin);
        select(threshold);
    }

    @Override protected void init(){
        painters.clear();wheels.clear();controls.clear();errors.clear();
        asset=null;discard=confirmDelete=false;
        w=Math.min(530,width-12); h=Math.min(306,height-8);
        left=(width-w)/2;top=(height-h)/2;
        cw=(w-24)/2;stride=(h-103)/5;bh=Math.clamp(stride-11,13,19);
        int edge=left+w-8;
        back=button("back",Component.translatable("dashboard.sablelife.back"),edge-52,top+6,52,16,this::onClose);
        save=button("save",tr("save"),edge-115,top+6,59,16,this::commit);
        int phaseWidth=Math.min(134,(w-140)/2);
        var phase=button("phase",stage==100?tr("normal"):tr("at",stage),left+8,top+6,phaseWidth,16,()->cyclePhase(1));
        LifeUiStyle.reverse(phase,()->cyclePhase(-1));
        phase.setTooltip(Tooltip.create(tr("phaseHelp")));
        int restoreX=left+phaseWidth+12;
        button("restore",tr("restore"),restoreX,top+6,edge-restoreX-119,16,()->{
            replaceAppearance(BossDesign.vanilla(draft.normal().get(Option.vanillaColor)));
            layerIndex=0;
            rebuildWidgets();
        }).setTooltip(Tooltip.create(tr("restoreHelp")));
        int mini=Math.min(72,(w-148)/3);
        var health=button("preview",Component.literal(hp+"%"),edge-mini,top+28,mini,15,()->preview(5));
        LifeUiStyle.reverse(health,()->preview(-5));
        health.setTooltip(Tooltip.create(tr("previewHelp")));
        button("hit",tr("hit"),edge-mini,top+46,mini,15,()->preview(-25));
        int tab=(w-16)/PAGES.size();
        for(int i=0;i<PAGES.size();i++){
            int id=i;
            var b=button(PAGES.get(i),tr(PAGES.get(i)),left+8+tab*i,top+65,tab-2,15,()->go(id));
            if(i==page) LifeUiStyle.fill(b,0xff805b92);
        }
        switch(page){
            case 0 -> basic();
            case 1 -> animation();
            case 2 -> layers();
            case 3 -> phases();
            case 4 -> presets();
            default -> throw new IllegalStateException();
        }
        button("previous",Component.literal("<"),left+8,top+h-21,25,15,()->go(page-1)).active=page>0;
        button("next",Component.literal(">"),edge-25,top+h-21,25,15,()->go(page+1)).active=page<PAGES.size()-1;
        save.active=canSave();
    }
    private void go(int index){
        if(!errors.isEmpty()){notice="invalid";return;}
        resetNotice();page=index;rebuildWidgets();
    }
    private void preview(int step){
        hp=Math.clamp(hp+step,0,100);
        controls.get("preview").setMessage(Component.literal(hp+"%"));
    }
    private Button button(String id,Component name,int x,int y,int size,int tall,Runnable action){
        var b=addRenderableWidget(LifeUiStyle.button(name,x,y,size,tall,action));
        controls.put(id,b);
        return b;
    }
    private int x(){return left+8+col*(cw+8);}
    private int y(){return top+84+row*stride+10;}
    private void label(int c,int r,Component title){
        col=c;row=r;
        int x=x(),y=y();
        painters.add(()->text(title,x,y-10,cw,0xFFE6D8EA));
    }
    private Button action(int c,int r,String key,Runnable run) {
        col=c;row=r;
        return button(key,tr(key),x(),y(),cw,bh,run);
    }
    private Button cycle(String key,Component title,IntConsumer change){
        var b=button(key,title,x(),y(),cw,bh,()->change.accept(1));
        LifeUiStyle.reverse(b,()->change.accept(-1));
        return b;
    }
    private Component choiceCaption(Option key,int value) {
        return switch(key) {
            case edge -> tr(value==0?"pixel":"smoothEdge");
            case style -> tr(BossDesign.STYLES.get(value));
            case vanillaColor -> Component.translatable("core.sablelife.bossbar_color_"+net.minecraft.world.BossEvent.BossBarColor.values()[value].getName());
            case display -> tr("display"+value);
            default -> Component.translatable("core.sablelife."+(value==0?"off":"on"));
        };
    }
    private void choice(int c,int r,Option key) {
        label(c,r,tr(key.name()));
        int value=selected().get(key);
        var b=cycle(key.name(),choiceCaption(key,value),step->{
            if(!errors.isEmpty())return;
            var ids=key==Option.style?BossDesign.selectableStyles():VisualEffectPickerScreen.range(key.max+1);
            VisualEffectPickerScreen.choose(this,tr(key.name()),ids,value,step,id->choiceCaption(key,id),
                    next->{update(selected().with(key,next));rebuildWidgets();});
        });
        if(key==Option.vanillaColor){
            b.active=selected().get(Option.style)==0;
            b.setTooltip(Tooltip.create(Component.translatable("core.sablelife.bossbar_color_help")));
        }
    }
    private void color(int c,int r,Option key){
        color(c,r,key.name(),selected().get(key),v->update(selected().with(key,v)));
    }
    private void color(int c,int r,String key,int rgb,IntConsumer apply){
        label(c,r,tr(key));
        var b=button(key,Component.literal(String.format(Locale.ROOT,"#%06X",rgb)),x(),y(),cw,bh,()->{
            if(errors.isEmpty())minecraft.setScreen(new ColorPickerScreen(this,tr(key),rgb,apply));
        });
        LifeUiStyle.bookmark(b,0xff000000|rgb);
    }
    private EditBox input(Component title,String value,int maxLength,Consumer<String> change){
        var box=addRenderableWidget(new EditBox(font,x(),y(),cw,bh,title));
        box.setMaxLength(maxLength); box.setValue(value); box.setResponder(change);
        return box;
    }
    private void mark(EditBox box,boolean ok){
        if(ok) errors.remove(box); else errors.add(box);
        box.setTextColor(ok?0xFFE0E0E0:0xFFFF7878);
        if(ok)resetNotice();
        save.active=canSave();
    }
    private void number(int c,int r,Option key){
        number(c,r,key.name(),selected().get(key),key.min,key.max,v->update(selected().with(key,v)));
    }
    private void number(int c,int r,String key,int value,int min,int max,IntConsumer apply){
        String labelKey=selected().get(Option.style)==BossDesign.ARC?switch(key){
            case "width" -> "diameter";
            case "height" -> "thickness";
            default -> key;
        }:key;
        Component title=tr(labelKey).copy().append(" ("+min+"–"+max+")");
        label(c,r,title);
        var box=input(title,""+value,5,v->{});
        box.setFilter(t->t.matches("-?[0-9]{0,4}"));
        box.setResponder(t->{
            try {
                int v=Integer.parseInt(t);
                if(v>=min && v<=max){apply.accept(v);mark(box,true);return;}
            }catch(NumberFormatException ignored){}
            mark(box,false);
        });
        wheels.put(box,step->{
            int n=value;
            try {n=Integer.parseInt(box.getValue());}catch(NumberFormatException ignored){}
            box.setValue(""+Math.clamp(n+step,min,max));
        });
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(vertical!=0){
            int step=vertical>0?1:-1;
            if(controls.get("preview").isMouseOver(x,y)){preview(step);return true;}
            for(var e:wheels.entrySet())if(e.getKey().active && e.getKey().isMouseOver(x,y)){
                e.getValue().accept(step);return true;
            }
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    private void basic(){
        choice(0,0,Option.style);choice(1,0,selected().geometric()?Option.edge:Option.vanillaColor);
        if(selected().geometric()) controls.get("edge").setTooltip(Tooltip.create(tr("edgeHelp")));
        color(0,1,Option.health);color(1,1,Option.background);
        color(0,2,Option.frame);number(1,2,Option.opacity);
        number(0,3,Option.width);number(1,3,Option.height);
        number(0,4,Option.segments);
        number(1,4,"distance",draft.distance(),1,BossDesign.MAX_DISTANCE,
                v->draft=new BossDesign(1,v,draft.normal(),draft.phases()));
    }
    private void animation(){
        choice(0,0,Option.showName);
        label(1,0,tr("nameColor"));
        boolean custom=selected().on(Option.nameMode);
        int rgb=selected().get(Option.nameColor), swatch=Math.min(74,cw/2);
        var mode=cycle("nameMode",tr(custom?"customName":"followName"),step->{
            if(!errors.isEmpty())return;
            update(selected().with(Option.nameMode,custom?0:1));
            rebuildWidgets();
        });
        mode.setWidth(custom?cw-swatch-4:cw);
        mode.setTooltip(Tooltip.create(tr("nameModeHelp")));
        if(custom){
            var button=button("nameColor",Component.literal(String.format(Locale.ROOT,"#%06X",rgb)),
                    x()+cw-swatch,y(),swatch,bh,()->{
                if(errors.isEmpty())minecraft.setScreen(new ColorPickerScreen(this,tr("nameColor"),rgb,
                        v->update(selected().with(Option.nameColor,v))));
            });
            LifeUiStyle.bookmark(button,0xff000000|rgb);
        }
        choice(0,1,Option.display);choice(1,1,Option.smooth);
        choice(0,2,Option.trail);color(1,2,Option.trailColor);
        number(0,3,Option.trailTicks);choice(1,3,Option.flash);
        number(1,4,Option.threshold);
        action(0,4,"reset",()->{update(BossDesign.vanilla(selected().get(Option.vanillaColor)).normal());rebuildWidgets();});
    }
    private void replaceAppearance(BossDesign design) {
        draft=new BossDesign(1,draft.distance(),design.normal(),design.phases());
        stage=hp=100;
        threshold=freeThreshold();
        motion.reset();
        resetNotice();
    }

    private void setTexture(String key,String id) {
        Layer old=selected().layers().get(key);
        Layer next=id.isEmpty()?null:old==null?Layer.texture(id):
                new Layer(id,old.tint(),old.width(),old.height(),old.x(),old.y());
        update(selected().layer(key,next));
    }

    private void layers(){
        String key=selected().geometric()?"icon":BossDesign.LAYERS.get(layerIndex);
        label(0,0,tr("layer"));
        cycle("layer",tr("layer_"+key),step->{
            if(!errors.isEmpty())return;
            VisualEffectPickerScreen.choose(this,tr("layer"),VisualEffectPickerScreen.range(BossDesign.LAYERS.size()),
                    layerIndex,step,id->tr("layer_"+BossDesign.LAYERS.get(id)),id->layerIndex=id);
        });
        if(selected().geometric()){
            var picker=controls.get("layer");
            picker.active=false;
            picker.setTooltip(Tooltip.create(tr("edgeHelp")));
        }
        Layer layer=selected().layers().get(key);
        label(1,0,tr("asset"));
        asset=input(tr("asset"),layer==null?"":layer.id(),96,id->{
            // Avoid resolving a resource per keystroke. Only confirmed IDs reach the renderer.
            try {
                if(!id.isEmpty())Layer.texture(id);
                mark(asset,true);
            }catch(IllegalArgumentException invalid){mark(asset,false);}
        });
        asset.setHint(Component.literal("pack:theme/"+key));
        asset.setTooltip(Tooltip.create(tr("assetHelp")));
        col=1;row=1;
        int half=(cw-4)/2;
        button("refresh",tr("refresh"),x(),y(),half,bh,()->{
            if(!errors.isEmpty())return;
            setTexture(key,asset.getValue());
            rebuildWidgets();
        });
        button("removeLayer",tr("removeLayer"),x()+half+4,y(),cw-half-4,bh,()->{update(selected().layer(key,null));rebuildWidgets();});
        action(0,2,"browse",()->{
            if(!errors.isEmpty())return;
            minecraft.setScreen(new BossResourcePicker(this,asset.getValue(),id->setTexture(key,id),null));
        });
        action(1,2,"themes",()->{
            if(!errors.isEmpty())return;
            minecraft.setScreen(new BossResourcePicker(this,"",null,this::replaceAppearance));
        }).setTooltip(Tooltip.create(tr("themesHelp")));
        if(layer==null)return;
        color(0,1,"tint",layer.tint(),v->editLayer(key,l->new Layer(l.id(),v,l.width(),l.height(),l.x(),l.y())));
        number(0,3,"layerW",layer.width(),0,360,v->editLayer(key,l->new Layer(l.id(),l.tint(),v,l.height(),l.x(),l.y())));
        number(1,3,"layerH",layer.height(),0,40,v->editLayer(key,l->new Layer(l.id(),l.tint(),l.width(),v,l.x(),l.y())));
        number(0,4,"dx",layer.x(),-32,32,v->editLayer(key,l->new Layer(l.id(),l.tint(),l.width(),l.height(),v,l.y())));
        number(1,4,"dy",layer.y(),-16,16,v->editLayer(key,l->new Layer(l.id(),l.tint(),l.width(),l.height(),l.x(),v)));
    }
    private void editLayer(String key,UnaryOperator<Layer> op){
        Layer l=selected().layers().get(key);
        if(l!=null)update(selected().layer(key,op.apply(l)));
    }
    private void phases(){
        number(0,0,"atValue",threshold,1,99,v->threshold=v);
        action(1,0,"move",()->{if(errors.isEmpty())changePhase(true);}).active=stage!=100;
        action(0,1,"add",()->{
            if(!errors.isEmpty())return;
            if(exists(threshold)){notice="duplicate";return;}
            if(draft.phases().size()>=BossDesign.MAX_PHASES){notice="full";return;}
            draft=draft.skin(threshold,draft.normal());select(threshold);
        });
        action(1,1,"copy",()->{if(errors.isEmpty())changePhase(false);});
        action(0,2,"deletePhase",()->{draft=draft.skin(stage,null);select(100);}).active=stage!=100;
        action(1,2,"editPhase",()->go(0));
        int i=0;
        for(var p:draft.phases().reversed()){
            int value=p.at();
            int size=(2*cw+8)/4;
            var b=button("phase"+value,tr("at",value),left+8+(i%4)*size,top+94+(3+i/4)*stride,size-3,bh,()->select(value));
            if(value==stage)LifeUiStyle.fill(b,0xff805b92);
            LifeUiStyle.bookmark(b,0xff000000|p.skin().get(Option.health));
            i++;
        }
    }
    private void presets(){
        var names=library.names();
        label(0,0,tr("selected"));
        cycle("preset",preset.isEmpty()?tr("empty"):Component.literal(preset),step->{
            preset=names.get(Math.floorMod(names.indexOf(preset)+step,names.size()));
            resetNotice();rebuildWidgets();
        }).active=!names.isEmpty();
        label(1,0,tr("newName"));
        input(tr("newName"),newName,40,text->{newName=text;resetNotice();});
        presetAction(0,1,"store",false,()->{library.add(newName,draft);preset=newName.strip();});
        presetAction(1,1,"load",true,()->{
            draft=library.get(preset);stage=hp=100;threshold=freeThreshold();motion.reset();
        });
        presetAction(0,2,"rename",true,()->{library.rename(preset,newName);preset=newName.strip();});
        presetAction(1,2,"duplicatePreset",true,()->{library.add(newName,library.get(preset));preset=newName.strip();});
        presetAction(0,3,"import",false,()->{
            var value=BossDesign.decode(minecraft.keyboardHandler.getClipboard());
            library.add(newName,value);preset=newName.strip();
        });
        presetAction(1,3,"export",true,()->minecraft.keyboardHandler.setClipboard(library.get(preset).encode()));
        presetAction(0,4,"delete",true,()->{
            library.remove(preset);preset=library.names().isEmpty()?"":library.names().getFirst();
        });
        presetAction(1,4,"loadPhase",true,()->update(library.get(preset).normal()));
    }
    @FunctionalInterface private interface LibraryEdit { void apply() throws IOException; }
    private void presetAction(int c,int r,String key,boolean requiresPreset,LibraryEdit op){
        var b=action(c,r,key,()->{
            if(key.equals("delete")&&!confirmDelete){confirmDelete=true;notice="confirm";return;}
            resetNotice();
            try {
                op.apply();notice="done";rebuildWidgets();
            }catch(IOException failure){libraryFailure(failure);}
            catch(IllegalArgumentException invalid){notice="presetError";}
        });
        b.active=!requiresPreset || !preset.isEmpty();
        b.setTooltip(Tooltip.create(tr(key+"Help")));
    }
    private void libraryFailure(Exception failure){
        notice="libraryError";
        com.mojang.logging.LogUtils.getLogger().warn("Cannot access boss presets",failure);
    }
    private void text(Component value,int x,int y,int width,int rgb){
        float scale=Math.min(1f,width/(float)Math.max(1,font.width(value)));
        var pose=graphics.pose();
        pose.pushPose();pose.translate(x,y,0);pose.scale(scale,scale,1);
        graphics.drawString(font,value,0,0,rgb,false);
        pose.popPose();
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){
        super.renderBackground(g,mx,my,partial);
        graphics=g;
        g.fill(left-2,top-2,left+w+2,top+h+2,0xff17151d);
        g.fill(left,top,left+w,top+h,0xff9b614e);
        g.fill(left+3,top+3,left+w-3,top+h-3,0xff242632);
        g.fill(left+w/2-1,top+83,left+w/2+1,top+h-24,0xff977ab3);
        for(var draw:painters)draw.run();
        var preview=draft.select(hp,100);
        boolean missing=!BossPainter.available(preview);
        if(missing)preview=BossDesign.vanilla(draft.normal().get(Option.vanillaColor)).normal();
        int room=controls.get("hit").getX()-left-18;
        int barHeight=BossPainter.barHeight(preview,preview.get(Option.width));
        int above=3,below=3;
        for(var entry:preview.layers().entrySet()){
            if(!BossPainter.usesLayer(preview,entry.getKey()))continue;
            Layer l=entry.getValue();
            int excess=Math.max(0,((l.height()==0?14:l.height())-barHeight+1)/2);
            above=Math.max(above,excess-l.y());
            below=Math.max(below,excess+l.y());
        }
        float zoom=Math.min(1f,Math.min((room-2f)/(preview.get(Option.width)+40),
                37f/(barHeight+above+below+11)));
        g.pose().pushPose();
        int offset=(int)((37-zoom*(barHeight+above+below+11))/2);
        g.pose().translate(left+8+room/2f,top+26+offset,0);
        g.pose().scale(zoom,zoom,1);
        try {
            BossPainter.draw(g,preview,motion,sample,hp*10,1000,0,10,(int)(room/zoom),barHeight+above+below+4);
        } finally { g.pose().popPose(); }
        String status=conflict?"conflict":discard?"discard":!errors.isEmpty()?"invalid":
                !notice.isEmpty()?notice:missing?"missing":"";
        var footer=status.isEmpty()?tr("page",page+1,PAGES.size(),draft.equals(saved)?"":" *"):tr(status);
        text(footer,left+42,top+h-17,w-84,status.isEmpty()?0xffdccce8:0xffffd195);
        graphics=null;
    }
}
