package dev.sablelife.client;

import dev.sablelife.module.*;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class FolderManagerScreen extends Screen {
    private final net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<HeartDashboardMenu> parent;
    private final MoveSetScreen moves;
    private boolean grouped;
    private final HeartDashboardScreen dashboard;
    private final Screen back;
    private String previousQuery;
    private int revision,waiting;
    private String preferred="",draft="";
    private java.util.function.ToIntFunction<String> colorIndex;
    private final java.util.function.BiConsumer<Boolean,Boolean> display;
    private final Change edit;
    private interface Change { void apply(String op,int index,String text); }
    private List<String> names;
    private int current;
    private int left, top, size;
    private EditBox name;
    private boolean confirming;
    private Button create, rename, delete, selected;
    private final Button[] swatches=new Button[FolderLayout.COLORS.length];
    private int pendingColor=-1, queuedColor=-1;

    private void paintColor(int color){
        LifeUiStyle.bookmark(selected,FolderLayout.COLORS[color]);
        for(int i=0;i<swatches.length;i++)
            swatches[i].setMessage(Component.literal(i==color?"✓":""));
    }

    private void chooseColor(int color){
        if(names.isEmpty())return;
        if(pendingColor>=0){
            // Coalesce rapid clicks while the previous revision is in flight.
            queuedColor=color==pendingColor?-1:color;
            paintColor(color);
            return;
        }
        if(waiting>0 || revision!=parent.getMenu().graphRevision()
                || colorIndex.applyAsInt(names.get(current))==color)return;
        if(dashboard!=null && !dashboard.refreshFolders())return;
        waiting=60;
        pendingColor=color;
        confirming=false;
        delete.setMessage(tr("folder_delete"));
        paintColor(color);
        edit.apply("color",current,Integer.toString(color));
    }

    private static Component tr(String key){return Component.translatable("dashboard.sablelife."+key);}
    FolderManagerScreen(HeartDashboardScreen parent,ModuleInspectorScreen inspector){
        super(tr("folders"));
        this.parent=parent;
        moves=null;
        dashboard=parent;
        previousQuery=parent.folderSearch("");
        back=inspector;
        revision=parent.folderRevision();
        grouped=parent.grouped();
        colorIndex=parent::folderColor;
        display=parent::folderView;
        edit=parent::folderChange;
        names=parent.groups();
        current=Math.max(0,names.indexOf(parent.folderName()));
    }
    FolderManagerScreen(MoveSetScreen parent, MoveSet table, String active, boolean grouped){
        super(Component.translatable("moveset.sablelife.folders"));
        this.parent=parent;
        moves=parent;
        revision=parent.folderRevision();
        dashboard=null;
        back=parent;
        this.grouped=grouped;
        colorIndex=table::folderColor;
        display=parent::folderView;
        edit=parent::folderChange;
        names=table.folderNames();
        current=Math.max(0,names.indexOf(active));
    }
    private Button button(String label,int x,int y,int width,Runnable action){
        return addRenderableWidget(LifeUiStyle.button(tr(label),left+x,top+y,width,18,action));
    }
    private void change(String op,String text){
        if(waiting>0 || revision!=parent.getMenu().graphRevision())return;
        if(dashboard!=null && !dashboard.refreshFolders())return;
        preferred=op.equals("rename") || op.equals("create")?text:names.get(current);
        waiting=60;
        confirming=false;
        edit.apply(op,op.equals("create")?0:current,text);
        rebuildWidgets();
    }
    private void view(boolean enabled,Boolean collapse){
        if(waiting>0)return;
        display.accept(enabled,collapse);
        if(moves!=null)moves.showFolder("",false);
        grouped=enabled;
        refreshSelection();
    }
    private void cycle(int delta){
        if(waiting>0 || names.isEmpty())return;
        current=Math.floorMod(current+delta,names.size());
        if(moves!=null)moves.showFolder(names.get(current),true);
        refreshSelection();
    }
    private void refreshSelection(){
        confirming=false;
        rebuildWidgets();
    }
    @Override protected void init(){
        if(dashboard!=null){
            if(dashboard.width!=width || dashboard.height!=height)dashboard.init(minecraft,width,height);
            size=dashboard.folderPanelWidth();
            left=dashboard.folderPanelX();
            top=dashboard.folderPanelY();
            dashboard.focusFolder(names.isEmpty()?"":names.get(current));
        }else{
            if(moves.width!=width || moves.height!=height)moves.init(minecraft,width,height);
            size=moves.folderPanelWidth();
            left=moves.folderPanelX();
            top=moves.folderPanelY();
            moves.showFolder(names.isEmpty()?"":names.get(current),false);
            addRenderableWidget(moves.folderSearchBox());
        }
        int half=(size-20)/2;
        button(grouped?"folder_original":"folder_grouped",8,27,half,()->view(!grouped,null));
        var backButton=button("back",12+half,27,half,this::onClose);
        button("folder_expand",8,49,half,()->view(true,false));
        button("folder_collapse",12+half,49,half,()->view(true,true));
        selected=button("folders",8,72,size-16,()->cycle(1));
        selected.active=!names.isEmpty();
        LifeUiStyle.reverse(selected,()->cycle(-1));
        if(selected.active){
            String key=names.get(current);
            selected.setMessage(Component.literal("‹  "+key+"  ›"));
            LifeUiStyle.bookmark(selected,FolderLayout.COLORS[colorIndex.applyAsInt(key)]);
        }
        name=addRenderableWidget(new EditBox(font,left+9,top+95,size-18,17,tr("folders")));
        name.setMaxLength(64);
        name.setHint(tr("folder_name"));
        create=button("folder_create",8,117,half,()->change("create",name.getValue().trim()));
        rename=button("folder_rename",12+half,117,half,()->change("rename",name.getValue().trim()));
        delete=button("folder_delete",8,139,half,()->{
            if(confirming)change("delete","");
            else {confirming=true;delete.setMessage(tr("confirm"));}
        });
        delete.active=selected.active;
        delete.setTooltip(Tooltip.create(tr("folder_keep")));
        int palette=12+half;
        for(int i=0;i<FolderLayout.COLORS.length;i++){
            int id=i;
            int x=palette+i*half/8;
            boolean checked=selected.active && colorIndex.applyAsInt(names.get(current))==i;
            var swatch=addRenderableWidget(LifeUiStyle.button(Component.literal(checked?"✓":""),
                    left+x,top+139,palette+(i+1)*half/8-x-1,18,()->chooseColor(id)));
            swatches[i]=swatch;
            swatch.active=selected.active;
            LifeUiStyle.fill(swatch,FolderLayout.COLORS[i]);
            swatch.setTooltip(Tooltip.create(tr("folder_color")));
        }
        button("folder_up",8,161,half,()->change("up","")).active=current>0;
        button("folder_down",12+half,161,half,()->change("down","")).active=current+1<names.size();
        if(moves!=null){
            var assign=addRenderableWidget(LifeUiStyle.button(Component.translatable("inspector.sablelife.assign"),
                    left+8,top+183,half,18,()->change("assign",names.get(current))));
            assign.active=selected.active && moves.canAssign(names.get(current));
            var remove=addRenderableWidget(LifeUiStyle.button(Component.translatable("inspector.sablelife.ungroup"),
                    left+12+half,top+183,half,18,()->change("assign","")));
            remove.active=moves.canAssign("");
        }
        name.setValue(draft);
        name.setResponder(value->{draft=value;update();});
        update();
        if(pendingColor>=0)paintColor(queuedColor>=0?queuedColor:pendingColor);
        else if(waiting>0){
            for(var child:children())if(child instanceof AbstractWidget widget && widget!=backButton)widget.active=false;
            name.setEditable(false);
        }
    }
    private int panelHeight(){return moves==null?186:208;}
    private void update(){
        var value=name.getValue().trim();
        boolean valid=!value.isBlank() && ModuleFolders.valid(value) && !names.contains(value);
        create.active=valid && names.size()<FolderLayout.MAX;
        rename.active=valid && !names.isEmpty();
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float time){
        super.renderBackground(g,x,y,time);
        if(dashboard!=null)dashboard.drawFolderSidebar(g,x,y,time);
        else moves.drawFolderSidebar(g,x,y,time);
        g.fill(left,top,left+size,top+panelHeight(),0xff252532);
        g.drawCenteredString(font,title,left+size/2,top+9,0xffefdef7);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(waiting==0 && button==0 && x<left){
            if(moves!=null && super.mouseClicked(x,y,button))return true;
            int index=names.indexOf(dashboard!=null?dashboard.folderAt(x,y):moves.folderClick(x,y));
            if(index>=0)current=index;
            if(index>=0 || moves!=null)refreshSelection();
            return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(x<left && vertical!=0){
            if(dashboard!=null)dashboard.scrollFolderList(vertical>0?-1:1);
            else moves.scrollFolderList(vertical>0?-1:1);
            return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public void tick(){
        if(minecraft.player==null || minecraft.player.containerMenu!=parent.getMenu()){
            minecraft.setScreen(null);
            return;
        }
        if(dashboard!=null && !dashboard.refreshFolders()){onClose();return;}
        boolean changed=revision!=parent.getMenu().graphRevision();
        if(!changed && (waiting==0 || --waiting>0))return;
        var oldNames=names;
        String previous=names.isEmpty()?"":names.get(current);
        if(dashboard!=null){
            revision=dashboard.folderRevision();
            names=dashboard.groups();
            grouped=dashboard.grouped();
        }else{
            var table=moves.refreshedFolders();
            if(table==null){onClose();return;}
            revision=moves.folderRevision();
            names=table.folderNames();
            grouped=moves.grouped();
            colorIndex=table::folderColor;
        }
        if(pendingColor>=0){
            int sent=pendingColor, next=queuedColor;
            pendingColor=queuedColor=-1;
            waiting=0;
            if(names.equals(oldNames)){
                int actual=colorIndex.applyAsInt(previous);
                paintColor(actual);
                if(changed && actual==sent && next>=0)chooseColor(next);
                return;
            }
        }
        if(changed && !preferred.isEmpty() && names.contains(preferred)){
            if(!preferred.equals(previous))draft="";
            previous=preferred;
        }
        if(moves!=null && waiting>0 && changed)moves.showFolder(previous,true);
        waiting=0;
        preferred="";
        current=names.contains(previous)?names.indexOf(previous):Math.max(0,Math.min(current,names.size()-1));
        refreshSelection();
    }
    @Override public void onClose(){
        if(dashboard!=null)dashboard.folderSearch(previousQuery);
        if(moves!=null)moves.clearPicked();
        minecraft.setScreen(back);
    }
    @Override public boolean isPauseScreen(){return false;}
}
