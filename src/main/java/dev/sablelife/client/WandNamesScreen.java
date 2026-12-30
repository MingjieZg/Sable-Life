package dev.sablelife.client;

import dev.sablelife.item.CommandWandItem;
import dev.sablelife.item.WandFleet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import static dev.sablelife.client.WandFleetScreen.tr;

final class WandNamesScreen extends Screen {
    private final WandFleetScreen parent;
    private final int slot,revision;
    private final EditBox[] fields=new EditBox[WandFleet.GROUPS];
    private final Button[] apply=new Button[WandFleet.GROUPS];
    private int x,y,w;

    WandNamesScreen(WandFleetScreen parent,int slot,int revision) {
        super(tr("names"));
        this.parent=parent;
        this.slot=slot;
        this.revision=revision;
    }

    @Override protected void init() {
        w=Math.min(432,width-12);
        x=(width-w)/2;
        y=(height-162)/2;
        addRenderableWidget(LifeUiStyle.button(Component.translatable("gui.done"),x+w-64,y+8,54,20,this::onClose));
        int column=(w-20)/2;
        for(int i=0;i<fields.length;i++) {
            int group=i+1,left=x+10+(i%2)*column,top=y+36+i/2*26;
            String name=fields[i]==null?WandFleet.alias(minecraft.player.getMainHandItem(),group):fields[i].getValue();
            var edit=addRenderableWidget(new EditBox(font,left+21,top+1,column-55,18,Component.literal("G"+group)));
            fields[i]=edit;
            edit.setMaxLength(WandFleet.NAME_LIMIT);
            edit.setValue(name);
            apply[i]=addRenderableWidget(LifeUiStyle.button(Component.literal("✓"),left+column-29,top,24,20,
                    ()->PacketDistributor.sendToServer(new WandFleet.Rename(slot,revision,group,edit.getValue()))));
            apply[i].setTooltip(Tooltip.create(tr("rename",group)));
        }
        tick();
    }

    @Override public void tick() {
        var p=minecraft.player;
        if(p==null || !p.isAlive() || p.getInventory().selected!=slot
                || !(p.getMainHandItem().getItem() instanceof CommandWandItem)
                || WandFleet.read(p.getMainHandItem()).hashCode()!=revision) {
            minecraft.setScreen(null);
            return;
        }
        for(int i=0;i<fields.length;i++)
            apply[i].active=!fields[i].getValue().strip().equals(WandFleet.alias(p.getMainHandItem(),i+1));
    }

    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x,y,x+w,y+162,0xFF9B614E);
        g.fill(x+2,y+2,x+w-2,y+160,0xFF242632);
        g.drawString(font,title,x+10,y+14,0xFFE6D8EA,false);
        for(int i=0;i<fields.length;i++)
            g.drawString(font,"G"+(i+1),fields[i].getX()-21,fields[i].getY()+5,0xFFE6D8EA,false);
        g.drawCenteredString(font,tr("reset"),width/2,y+144,0xFFCAB6D4);
    }
}
