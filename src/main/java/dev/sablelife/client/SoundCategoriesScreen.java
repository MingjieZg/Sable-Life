package dev.sablelife.client;

import dev.sablelife.module.VirtualModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import dev.sablelife.module.ModuleNetworking;
import net.neoforged.neoforge.network.PacketDistributor;
import static dev.sablelife.module.SoundCategories.*;

/** Send complete selections in order, coalescing clicks while the server confirms a revision. */
final class SoundCategoriesScreen extends Screen {
    private enum Tab {
        EVENTS("events",0), SOURCES_TAB("sources",SOURCE), INCLUDE("allow",ALLOW), EXCLUDE("deny",DENY);
        final String key;
        final int flag;
        Tab(String key,int flag){this.key=key;this.flag=flag;}
        boolean ids(){return flag==ALLOW || flag==DENY;}
    }
    private final HeartDashboardScreen parent;
    private final java.util.UUID moduleId;
    private record Selection(int mask,String ids,String blocked) {
        static Selection read(VirtualModule m){
            int mask=dev.sablelife.module.SoundCategories.mask(m);
            String ids=m.text("hearIds");
            // A legacy tab could carry dormant selections from all the other tabs.
            if ((mask&MIX)!=0) return new Selection(mask&~MIX,ids,m.text(BLOCKED));
            return switch(mask&MODE){
                case SOURCE -> new Selection(mask&SOURCE_BITS,"","");
                case ALLOW -> new Selection(0,ids,"");
                case DENY -> new Selection(0,"",ids);
                default -> new Selection(mask&ALL,"","");
            };
        }
        int count(Tab option){
            if(option.ids()){
                String list=option==Tab.INCLUDE?ids:blocked;
                return list.isEmpty()?0:list.split(",").length;
            }
            return (int)(option==Tab.EVENTS?GROUPS:SOURCES).stream().filter(g->(mask&g.bits())!=0).count();
        }
    }
    private Selection saved,sent,desired;
    private int revision,waitTicks;
    private boolean closing,failed;
    private static final int SELECTED=0xFF24583D;
    private static final int ACTION_GAP=6;
    private int bits,left,top,w,row,split;
    private Tab tab;
    private static final int PAGE_SIZE=5;
    private final java.util.List<String> entries=new java.util.ArrayList<>();
    private String draft="";
    private int page;
    private EditBox input;
    private Button add;

    private java.util.List<String> candidate(){
        var result=new java.util.ArrayList<>(entries);
        if(!draft.isBlank()){
            for(String item:draft.replace('，',',').split(",",-1)){
                String id=item.trim();
                if(!result.contains(id))result.add(id);
            }
        }
        return result;
    }
    private void openTab(Tab option){
        tab=option;
        entries.clear();
        draft="";
        page=0;
        String list=tab==Tab.INCLUDE?desired.ids():desired.blocked();
        if(tab.ids() && !list.isEmpty())entries.addAll(java.util.List.of(list.split(",")));
    }
    private void saveSelection(){
        String ids=tab==Tab.INCLUDE?String.join(",",entries):desired.ids();
        String blocked=tab==Tab.EXCLUDE?String.join(",",entries):desired.blocked();
        if(!validMix(bits,ids+"|"+blocked))return;
        desired=new Selection(bits,ids,blocked);
        sendNext();
    }
    private void sendNext(){
        if(sent!=null || failed || desired.equals(saved))return;
        var menu=parent.getMenu();
        if(menu.graphRevision()!=revision)return;
        sent=desired;
        waitTicks=0;
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,revision,moduleId,
                "edit",EDIT,sent.mask(),sent.ids()+"|"+sent.blocked()));
    }
    private void validateDraft(){
        var proposed=candidate();
        String text=String.join(",",proposed);
        boolean ok=draft.isBlank() || (!proposed.contains("") && valid(ALLOW,text));

        if(tab.ids()){
            add.active=ok && proposed.size()>entries.size();
            input.setTextColor(ok?0xffffff:0xff7777);
        }
    }
    private void addDraft(){
        if(!add.active)return;
        var result=candidate();
        entries.clear();
        entries.addAll(result);
        draft="";
        page=(entries.size()-1)/PAGE_SIZE;
        saveSelection();
        rebuildWidgets();
        setFocused(input);
    }
    private void listEditor(){
        int x=split,end=left+w-9,y=top+40;
        int buttonWidth=Math.min(68,(end-x)/4);
        input=addRenderableWidget(new EditBox(font,x+1,y+1,end-x-buttonWidth-6,row-4,tr("filter")));
        input.setMaxLength(LIMIT+1);
        input.setHint(Component.literal("minecraft:block.anvil.land"));
        add=addRenderableWidget(LifeUiStyle.button(tr("add"),end-buttonWidth,y,buttonWidth,row-2,this::addDraft));
        add.setTooltip(Tooltip.create(tr("ids")));
        input.setTooltip(Tooltip.create(tr("ids")));
        input.setValue(draft);
        input.setResponder(s->{draft=s;validateDraft();});
        int last=Math.max(0,(entries.size()-1)/PAGE_SIZE);
        page=Math.min(page,last);
        for(int i=page*PAGE_SIZE;i<Math.min(entries.size(),(page+1)*PAGE_SIZE);i++){
            int index=i;
            int lineY=y+(i%PAGE_SIZE+1)*row;
            String id=entries.get(i);
            var item=addRenderableWidget(LifeUiStyle.button(Component.literal(id),x,lineY,end-x-25,row-2,()->{
                input.setValue(id);
                setFocused(input);
                input.setHighlightPos(0);
            }));
            item.setTooltip(Tooltip.create(Component.literal(id)));
            var remove=addRenderableWidget(LifeUiStyle.button(Component.literal("×"),end-22,lineY,22,row-2,()->{
                String removed=entries.remove(index);
                if(draft.equals(removed))draft="";
                saveSelection();
                rebuildWidgets();
            }));
            remove.setTooltip(Tooltip.create(tr("remove")));
        }
        int pageY=y+6*row+ACTION_GAP;
        addRenderableWidget(LifeUiStyle.button(Component.literal("‹"),x,pageY,28,row-2,()->{page--;rebuildWidgets();})).active=page>0;
        addRenderableWidget(LifeUiStyle.button(Component.literal("›"),end-28,pageY,28,row-2,()->{page++;rebuildWidgets();})).active=page<last;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(tab.ids() && input.isFocused() && (key==257 || key==335)){
            addDraft();
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }


    private static Component tr(String key){return Component.translatable("dashboard.sablelife.hearing."+key);}
    static Component summary(VirtualModule m){
        var selection=Selection.read(m);
        var used=java.util.Arrays.stream(Tab.values()).filter(t->selection.count(t)>0).toList();
        if(used.size()!=1)return tr("combined").copy().append("  "+used.size()+" / 4");
        var option=used.getFirst();
        return tr(option.key).copy().append("  "+selection.count(option));
    }
    SoundCategoriesScreen(HeartDashboardScreen parent,VirtualModule m,int revision){
        super(Component.translatable("dashboard.sablelife.hearCategories"));
        this.parent=parent;
        this.revision=revision;
        moduleId=m.id();
        saved=desired=Selection.read(m);
        bits=desired.mask();
        openTab(java.util.Arrays.stream(Tab.values()).filter(t->desired.count(t)>0).findFirst().orElse(Tab.EVENTS));
    }
    private Button button(Component label,int col,int line,Runnable action){
        int step=(left+w-6-split)/2;
        return addRenderableWidget(LifeUiStyle.button(label,split+step*col,top+40+line*row+(line>=6?ACTION_GAP:0),step-3,row-2,action));
    }
    private void select(int mask){bits=mask;saveSelection();rebuildWidgets();}
    @Override protected void init(){
        w=Math.min(width-8,580);
        row=Math.clamp((height-54-ACTION_GAP)/7,14,23);
        left=(width-w)/2;
        top=(height-50-ACTION_GAP-7*row)/2;
        split=left+w/4+10;
        int line=0;
        for(var option:Tab.values()){
            int count=desired.count(option);
            var b=addRenderableWidget(LifeUiStyle.button(tr(option.key).copy().append("  "+count),left+8,top+40+line++*row,split-left-18,row-2,()->{
                if(tab==option)return;
                openTab(option);
                rebuildWidgets();
            }));
            if(count>0)LifeUiStyle.fill(b,SELECTED);
            b.setTooltip(Tooltip.create(tr(option.key+".tip")));
        }
        int backWidth=Math.min(74,w/5);
        addRenderableWidget(LifeUiStyle.button(Component.translatable("dashboard.sablelife.back"),
                left+w-9-backWidth,top+4,backWidth,17,this::onClose));
        if(!tab.ids()){
            var groups=tab.flag==SOURCE?SOURCES:GROUPS;
            int activeBits=tab.flag==SOURCE?SOURCE_BITS:ALL;
            for(int i=0;i<groups.size();i++){
                var g=groups.get(i);
                int selected=bits&g.bits();
                boolean full=selected==g.bits();
                var label=Component.literal(full?"[✓] ":selected==0?"[ ] ":"[-] ").append(tr(g.key()));
                var b=button(label,i%2,i/2,()->select(full?bits&~g.bits():bits|g.bits()));
                if(selected!=0)LifeUiStyle.fill(b,SELECTED);
                b.setTooltip(Tooltip.create(tr(g.key()+".tip")));
            }
            button(tr("all"),0,6,()->select(bits|activeBits));
            button(tr("none"),1,6,()->select(bits&~activeBits));
        }else listEditor();
        validateDraft();

    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float time){
        super.renderBackground(g,x,y,time);
        g.fill(left,top,left+w,height-top,0xff252532);
        g.fill(split-6,top+24,split-5,height-top-8,0xff9573b1);
        g.fill(left+5,top+40+tab.ordinal()*row,left+8,top+38+(tab.ordinal()+1)*row,0xff7bda99);
        g.drawCenteredString(font,title,width/2,top+9,0xffefdef7);
        g.drawCenteredString(font,tr("mode"),(left+split)/2,top+26,0xffdac7ec);
        g.drawCenteredString(font,tr(tab.ids()?"filter":"receive"),(split+left+w)/2,top+26,0xffdac7ec);
        if(tab.ids()){
            String count=(page+1)+" / "+Math.max(1,(entries.size()+PAGE_SIZE-1)/PAGE_SIZE)+"    ·    "+entries.size()+" / 16";
            g.drawCenteredString(font,count,(split+left+w-9)/2,top+40+6*row+ACTION_GAP+(row-10)/2,0xffefdef7);
        }
    }
    @Override public void tick(){
        var menu=parent.getMenu();
        if(minecraft.player==null || minecraft.player.containerMenu!=menu){minecraft.setScreen(null);return;}
        if(failed)return;
        if(menu.graphRevision()!=revision){
            var state=menu.snapshot();
            revision=state.getInt("Revision");
            Selection actual=null;
            for(var entry:state.getList("Modules",10)){
                var tag=(net.minecraft.nbt.CompoundTag)entry;
                if(tag.hasUUID("Id") && tag.getUUID("Id").equals(moduleId)){
                    actual=Selection.read(VirtualModule.load(tag));
                    break;
                }
            }
            if(!state.getBoolean("Editable") || actual==null || !actual.equals(sent==null?saved:sent)){
                saveError();
                return;
            }
            saved=actual;
            sent=null;
            sendNext();
        }else if(sent!=null && ++waitTicks>=100){saveError();return;}
        if(closing && sent==null && desired.equals(saved))minecraft.setScreen(parent);
    }
    private void saveError(){
        failed=true;
        minecraft.player.displayClientMessage(tr("save_error"),false);
        minecraft.setScreen(parent);
    }
    @Override public void onClose(){
        if(sent==null && desired.equals(saved))minecraft.setScreen(parent);
        else closing=true;
    }
    @Override public boolean isPauseScreen(){return false;}
}