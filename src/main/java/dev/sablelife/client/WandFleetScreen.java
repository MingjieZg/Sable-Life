package dev.sablelife.client;

import dev.sablelife.item.CommandWandItem;
import dev.sablelife.item.WandFleet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import java.util.List;

public final class WandFleetScreen extends Screen {
    static Component tr(String key,Object... args) {
        return Component.translatable("screen.sablelife.wand_fleet."+key,args);
    }
    private final int slot;
    private int aliasRevision;
    private String selectedGroup="";
    private int x,y,w,h,page,capacity,ticks,confirm=-1,until;
    private List<CompoundTag> rows=List.of();
    private WandFleet.Snapshot data;
    private final Button[] groups=new Button[WandFleet.LIMIT];

    WandFleetScreen(int slot) {
        super(tr("title"));
        this.slot=slot;
    }
    public static void receive(WandFleet.Snapshot status) {
        if (Minecraft.getInstance().screen instanceof WandFleetScreen screen && screen.slot==status.slot()) {
            if(!status.equals(screen.data)) {
                screen.data=status;
                screen.rebuild();
            }
        }
    }
    private void send(int action,int index,int value) {
        confirm=-1;
        PacketDistributor.sendToServer(new WandFleet.Request(slot,rows.hashCode(),action,index,value));
    }
    @Override protected void init() {
        w=Math.min(432,width-12);
        capacity=Math.clamp((height-131)/24,1,8);
        h=119+capacity*24;
        x=(width-w)/2;
        y=(height-h)/2;
        rebuild();
        send(WandFleet.REFRESH,0,0);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick() {
        var p=minecraft.player;
        if(p==null || !p.isAlive() || p.getInventory().selected!=slot || !(p.getMainHandItem().getItem() instanceof CommandWandItem)){
            onClose();return;
        }
        if(++ticks%20==0)PacketDistributor.sendToServer(new WandFleet.Request(slot,rows.hashCode(),WandFleet.REFRESH,0,0));
        if(aliasRevision!=p.getMainHandItem().getComponents().hashCode() || !rows.equals(WandFleet.read(p.getMainHandItem())) || confirm>=0 && ticks>until) {
            confirm=-1;
            rebuild();
        }
    }
    private Button button(Component label,int left,int top,int width,Runnable click) {
        return addRenderableWidget(LifeUiStyle.button(label,left,top,width,20,click));
    }
    private void shiftGroup(int i,int direction) {
        send(WandFleet.GROUP,i,Math.floorMod(rows.get(i).getInt("Group")+direction,WandFleet.GROUPS+1));
    }
    private void rebuild() {
        clearWidgets();
        java.util.Arrays.fill(groups,null);
        var stack=minecraft.player.getMainHandItem();
        aliasRevision=stack.getComponents().hashCode();
        selectedGroup="";
        rows=WandFleet.read(stack);
        int pages=Math.max(1,(rows.size()+capacity-1)/capacity);
        page=Math.min(page,pages-1);
        int left=x+10,right=x+w-10,inner=right-left;
        button(tr("settings"),right-107,y+9,61,()->minecraft.setScreen(
                new CommandWandScreen(CommandWandItem.duration(stack),CommandWandItem.enabledModulesMask(stack))));
        button(Component.translatable("gui.done"),right-42,y+9,42,this::onClose);
        int unit=(inner-4*2-2*Math.min(86,inner/4)-4*(WandFleet.GROUPS-1))/WandFleet.GROUPS;
        int groupStart=right-WandFleet.GROUPS*(unit+4)+4;
        int half=(groupStart-left-8)/2;
        button(tr("all"),left,y+36,half,()->send(WandFleet.PICK,0,0)).active=!rows.isEmpty();
        button(tr("clear"),left+half+4,y+36,groupStart-left-half-8,()->send(WandFleet.PICK,0,WandFleet.GROUPS+1)).active=!rows.isEmpty();
        for(int n=1;n<=WandFleet.GROUPS;n++){
            int group=n;
            var pick=button(Component.literal("G"+n),groupStart+(n-1)*(unit+4),y+36,unit,()->send(WandFleet.PICK,0,group));
            pick.active=rows.stream().anyMatch(r->r.getInt("Group")==group);
            String alias=WandFleet.alias(stack,group);
            var members=rows.stream().filter(r->r.getInt("Group")==group).toList();
            var tip=tr("pick",group).copy();
            if(!alias.isEmpty()) tip.append(" · "+alias);
            for(var member:members) tip.append("\n#"+(rows.indexOf(member)+1)+" "+member.getString("Name"));
            pick.setTooltip(Tooltip.create(tip));
            if(!alias.isEmpty() && !members.isEmpty()
                    && rows.stream().allMatch(r->r.getBoolean("Off")!=(r.getInt("Group")==group)))
                selectedGroup="G"+group+" · "+alias;
        }
        boolean live=data!=null && data.revision()==rows.hashCode() && data.rows().size()==rows.size();
        for(int j=0;j<capacity && page*capacity+j<rows.size();j++){
            int i=page*capacity+j,top=y+75+j*24;
            var row=rows.get(i);
            var info=live?data.rows().get(i):null;
            String name=info==null?row.getString("Name"):info.name();
            if(name.isBlank())name=tr("core",i+1).getString();
            boolean on=!row.getBoolean("Off");
            int nameWidth=inner-190;
            String number="#"+(i+1)+" ";
            var select=button(Component.literal((on?"§a✓ §r":"   ")+number+font.plainSubstrByWidth(name,nameWidth-23-font.width(number))),
                    left,top,nameWidth,()->send(WandFleet.SELECT,i,on?0:1));
            if (on) LifeUiStyle.fill(select, 0xFF4D6355);
            select.setTooltip(Tooltip.create(Component.literal(number+name+"\n"+row.getString("Dimension")+" · "+row.getUUID("Core").toString().substring(0,8))));
            int group=row.getInt("Group");
            groups[i]=button(group==0?tr("none"):Component.literal("G"+group),right-78,top,46,()->shiftGroup(i,1));
            groups[i].setTooltip(Tooltip.create(Component.literal(group==0?"":WandFleet.alias(stack,group)+" ").append(tr("group_help"))));
            var remove=button(Component.literal(confirm==i?"§c✓":"§c×"),right-28,top,28,()->{
                if(confirm==i && ticks<=until){send(WandFleet.REMOVE,i,0);rebuild();}
                else {confirm=i;until=ticks+60;rebuild();}
            });
            remove.setTooltip(Tooltip.create(tr(confirm==i?"confirm":"remove")));
        }
        int bottom=y+h-30;
        button(tr("names"),left,bottom,Math.min(100,inner/2-70),
                ()->minecraft.setScreen(new WandNamesScreen(this,slot,rows.hashCode()))).active=
                net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(minecraft.player.connection,WandFleet.Rename.TYPE.id());
        button(Component.literal("‹"),x+w/2-66,bottom,30,()->{page--;confirm=-1;rebuild();}).active=page>0;
        button(Component.literal("›"),x+w/2+36,bottom,30,()->{page++;confirm=-1;rebuild();}).active=page+1<pages;
    }
    @Override public boolean mouseClicked(double mx,double my,int key) {
        if(key==1)for(int i=0;i<groups.length;i++){
            var g=groups[i];
            if(g!=null && g.active && g.isMouseOver(mx,my)){g.playDownSound(minecraft.getSoundManager());shiftGroup(i,-1);return true;}
        }
        return super.mouseClicked(mx,my,key);
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(key==GLFW.GLFW_KEY_TAB){onClose();return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x,y,x+w,y+h,0xFF9B614E);
        g.fill(x+2,y+2,x+w-2,y+h-2,0xFF242632);
        g.drawString(font,font.plainSubstrByWidth(selectedGroup.isEmpty()?title.getString():selectedGroup,w-134),x+10,y+15,0xFFE6D8EA,false);
        int right=x+w-10;
        g.drawCenteredString(font,tr("state"),right-136,y+62,0xFFCAB6D4);
        g.drawCenteredString(font,tr("group"),right-55,y+62,0xFFCAB6D4);
        g.drawString(font,tr("selected",rows.stream().filter(r->!r.getBoolean("Off")).count(),rows.size()),x+10,y+62,0xFFCAB6D4,false);
        if(rows.isEmpty())g.drawCenteredString(font,tr("empty"),width/2,y+81,0xFFE6D8EA);
        if(data!=null && data.revision()==rows.hashCode() && data.rows().size()==rows.size()){
            for(int j=0;j<capacity && page*capacity+j<rows.size();j++){
                var info=data.rows().get(page*capacity+j);
                var label=tr("status_"+info.status()).copy();
                if(info.max()>0) label.append(" "+info.hp()+"/"+info.max());
                g.drawCenteredString(font,font.plainSubstrByWidth(label.getString(),104),right-136,y+81+j*24,
                        info.status()==WandFleet.ACTIVE?0xFF83E3AD:0xFFDEC9B3);
            }
        }
        g.drawCenteredString(font,(page+1)+" / "+Math.max(1,(rows.size()+capacity-1)/capacity),width/2,y+h-24,0xFFE6D8EA);
    }
}
