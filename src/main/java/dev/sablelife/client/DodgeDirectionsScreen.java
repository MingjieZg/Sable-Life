package dev.sablelife.client;

import dev.sablelife.module.DodgeDirections;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class DodgeDirectionsScreen extends Screen {
    private static final String[] KEYS = {"dodgeLeft","dodgeRight","dodgeForward","dodgeBack",
            "dodgeFL","dodgeFR","dodgeBL","dodgeBR","dodgeUp","dodgeDown",
            "dodgeInFront","dodgeBehind","dodgeTargetLeft","dodgeTargetRight"};
    private final HeartDashboardScreen parent;
    private final java.util.UUID id;
    private static final int GAP = 6;
    private final int allowed;
    private int revision, saved, sent = -1, waitTicks;
    private boolean closing;
    private int mask, x, y, w, row;

    DodgeDirectionsScreen(HeartDashboardScreen parent, VirtualModule m, int revision) {
        super(tr("dodgeDirections"));
        this.parent=parent;
        this.id=m.id();
        this.revision=revision;
        saved=mask=DodgeDirections.mask(m);
        allowed=DodgeDirections.ALL & (m.value("dodgeGround")==1 ? ~DodgeDirections.VERTICAL : -1);
    }
    private static Component tr(String key) {return Component.translatable("dashboard.sablelife."+key);}
    private void select(int next) {
        if (closing || mask==next) return;
        mask=next;
        sendNext();
        rebuildWidgets();
    }

    // Keep one edit in flight. Rapid clicks replace the pending selection.
    private void sendNext() {
        var menu=parent.getMenu();
        if (sent!=-1 || saved==mask || menu.graphRevision()!=revision) return;
        sent=mask;
        waitTicks=0;
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,revision,id,"edit","dodgePick",sent,""));
    }

    @Override public void tick() {
        var menu=parent.getMenu();
        if (minecraft.player==null || minecraft.player.containerMenu!=menu) {minecraft.setScreen(null);return;}
        if (menu.graphRevision()!=revision) {
            var state=menu.snapshot();
            revision=state.getInt("Revision");
            int actual=-1;
            for (var entry:state.getList("Modules",10)) {
                var tag=(net.minecraft.nbt.CompoundTag)entry;
                if (tag.hasUUID("Id") && id.equals(tag.getUUID("Id")) && "ender_dodge".equals(tag.getString("Type"))) {
                    actual=DodgeDirections.mask(VirtualModule.load(tag));
                    break;
                }
            }
            if (!state.getBoolean("Editable") || actual!=(sent==-1 ? saved : sent)) {saveError();return;}
            saved=actual;
            sent=-1;
            sendNext();
        } else if (sent!=-1 && ++waitTicks>=100) {saveError();return;}
        if (closing && sent==-1 && mask==saved) minecraft.setScreen(parent);
    }

    private void saveError() {
        minecraft.player.displayClientMessage(Component.translatable("light_timeline.sablelife.save_failed"),false);
        minecraft.setScreen(parent);
    }
    private void option(int index,int col,int columns,int line) {
        int bit=1<<index;
        boolean enabled=(allowed&bit)!=0, selected=enabled && (mask&bit)!=0;
        int start=col*w/columns;
        var label=Component.literal(selected?"✓ ":"").append(tr(KEYS[index]));
        var button=addRenderableWidget(LifeUiStyle.button(label,x+start+1,y+row*line,
                (col+1)*w/columns-start-2,row-2,()->select(mask^bit)));
        button.active=enabled;
        if(selected) LifeUiStyle.fill(button,0xff24583d);
        if(!enabled) button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("property_help.dodgeGround")));
    }
    @Override protected void init() {
        w=Math.min(444,width-24); row=Math.min(24,Math.max(12,(height-14-GAP)/11));
        x=(width-w)/2; y=(height-row*11-GAP)/2;
        int[] compass={4,2,5,0,-1,1,6,3,7};
        for(int i=0;i<9;i++) if(compass[i]>=0) option(compass[i],i%3,3,2+i/3);
        option(8,0,2,5);option(9,1,2,5);
        option(10,1,3,7);
        option(12,0,3,8);option(13,2,3,8);
        option(11,1,3,9);
        int half=w/2, footer=y+10*row+GAP;
        int backWidth=Math.min(74,w/5);
        addRenderableWidget(LifeUiStyle.button(tr("back"),x+w-backWidth-1,y,backWidth,row-2,this::onClose));
        addRenderableWidget(LifeUiStyle.button(tr("hearing.all"),x+1,footer,half-2,row-2,()->select(mask|allowed)));
        addRenderableWidget(LifeUiStyle.button(tr("hearing.none"),x+half+1,footer,w-half-2,row-2,()->select(0)));
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x-7,y-5,x+w+7,y+11*row+GAP+5,0xff252532);
        int top=y+(row-9)/2;
        g.drawCenteredString(font,title,width/2,top,0xffefdef7);
        g.drawCenteredString(font,tr("dodgeSelf"),width/2,top+row,0xffdac7ec);
        g.drawCenteredString(font,tr("dodgeTarget"),width/2,top+6*row,0xffdac7ec);
    }
    @Override public void onClose(){
        if (sent==-1 && mask==saved) minecraft.setScreen(parent);
        else closing=true;
    }
    @Override public boolean isPauseScreen(){return false;}
}
