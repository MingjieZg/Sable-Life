package dev.sablelife.client;

import dev.sablelife.heart.HeartSettingsMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.ObjIntConsumer;
import static dev.sablelife.heart.DeathPresentation.*;

final class DeathFireworkScreen extends Screen {
    private static final int GAP=HeartSettingsScreen.BUTTON_GAP;
    private final Screen parent;
    private final HeartSettingsMenu menu;
    private final ObjIntConsumer<String> edit;
    private final Runnable preview;
    private int x,y,w,amount;
    private EditBox input;
    private Button apply,launchButton;

    DeathFireworkScreen(Screen parent, HeartSettingsMenu menu, ObjIntConsumer<String> edit, Runnable preview) {
        super(tr(FIREWORK));
        this.parent=parent;
        this.menu=menu;
        this.edit=edit;
        this.preview=preview;
        amount=menu.snapshot().getInt(HEIGHT);
    }

    private static Component tr(String key) { return Component.translatable("core.sablelife."+key); }
    private Button button(Component label,int left,int top,int size,Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(label,x+left,y+top,size,18,action));
    }

    @Override protected void init() {
        var data=menu.snapshot();
        w=Math.min(344,width-20);
        x=(width-w)/2;
        y=(height-220)/2;
        int col=(w-GAP)/2;
        int right=col+GAP;
        button(Component.translatable("dashboard.sablelife.back"),w-58,0,58,this::onClose);
        button(tr("preview"),w-58-GAP-64,0,64,()->{
            if (commit()) preview.run();
        }).active=data.getBoolean(FIREWORK);
        for(int i=0;i<5;i++) {
            int id=i;
            boolean selected=data.getInt(SHAPE)==i;
            var label=Component.literal(selected?"✓ ":"").append(DeathFireworkClient.shape(i).getName());
            var b=button(label,i%2*right,44+i/2*22,i==4?w:i%2==0?col:w-right,()->change(SHAPE,id));
            if(selected)LifeUiStyle.fill(b,0xff4d6355);
        }
        input=addRenderableWidget(new EditBox(font,x+right,y+115,w-right-28-GAP,16,tr(HEIGHT)));
        input.setFilter(s->s.matches("[0-9]{0,3}"));
        input.setValue(Integer.toString(amount));
        apply=button(Component.literal("✓"),w-28,114,28,this::commit);
        input.setResponder(s->apply.active=valid() && Integer.parseInt(s)!=amount);
        apply.active=false;
        toggle(LAUNCH,136,right,data.getBoolean(LAUNCH));
        toggle(TRAIL,158,right,data.getBoolean(TRAIL));
        toggle(FLICKER,180,right,data.getBoolean(FLICKER));
    }

    private void toggle(String key,int top,int right,boolean enabled) {
        Runnable toggle=()->change(key,enabled?0:1);
        var b=button(tr(enabled?"on":"off"),right,top,w-right,toggle);
        if (LAUNCH.equals(key)) {
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("rocket_launch_hint")));
            launchButton=b;
            b.active=amount>0;
        }
        LifeUiStyle.reverse(b,toggle);
    }

    private boolean valid() {
        return !input.getValue().isEmpty() && Integer.parseInt(input.getValue())<=MAX_HEIGHT;
    }

    private boolean commit() {
        if(!valid()) { input.setTextColor(0xff7777); return false; }
        int value=Integer.parseInt(input.getValue());
        if(value!=amount) edit.accept(HEIGHT,value);
        amount=value;
        launchButton.active=value>0;
        input.setTextColor(0xe0e0e0);
        apply.active=false;
        return true;
    }

    private void change(String key,int value) {
        if(commit())edit.accept(key,value);
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        if(input.isMouseOver(mx,my) && dy!=0) {
            int base=valid()?Integer.parseInt(input.getValue()):amount;
            input.setValue(Integer.toString(Math.clamp(base+(dy>0?1:-1),0,MAX_HEIGHT)));
            return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(input.isFocused() && (key==257||key==335))return commit();
        return super.keyPressed(key,scan,mods);
    }

    @Override public void tick() {
        var data=menu.snapshot();
        if(!data.getBoolean("LiveControls")) { minecraft.setScreen(parent); return; }
        int state=data.getInt(SHAPE)*8+data.getInt(LAUNCH)*4+data.getInt(TRAIL)*2+data.getInt(FLICKER);
        if(state!=lastState) {
            String draft=input.getValue();
            lastState=state;
            rebuildWidgets();
            input.setValue(draft);
        }
    }
    private int lastState=-1;

    @Override public void onClose() { if(valid())commit(); minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen(){return false;}

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x-10,y-10,x+w+10,y+230,0xff9b614e);
        g.fill(x-8,y-8,x+w+8,y+228,0xff242632);
        g.drawString(font,title,x,y+5,0xffd9c4ed);
        g.drawString(font,tr(SHAPE),x,y+29,0xffd9c4ed);
        g.drawString(font,tr(HEIGHT),x,y+119,0xffe6d8ea);
        g.drawString(font,tr(LAUNCH),x,y+141,0xffe6d8ea);
        g.drawString(font,tr(TRAIL),x,y+163,0xffe6d8ea);
        g.drawString(font,tr(FLICKER),x,y+185,0xffe6d8ea);
        g.drawString(font,tr("rocket_hint"),x,y+206,0xffc6b8d2);
    }
}
