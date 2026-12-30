package dev.sablelife.client;

import dev.sablelife.attack.OrbFlight;
import dev.sablelife.module.OrbParticleBurst;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModuleColors;
import dev.sablelife.module.ModuleNetworking;
import net.minecraft.client.gui.components.EditBox;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.List;
import java.util.LinkedHashMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;

final class OrbPreviewScreen extends Screen {
    private final HeartDashboardScreen parent;
    private final VirtualModule module;
    private CompoundTag style;
    private final OrbImpactPreview impact;
    private int divider, page, capacity, revision, sentAt, nextSend;
    private boolean playing, closing, failed, dragging, returned;
    private List<ModuleFields.Field> rows=List.of();
    private final java.util.Map<EditBox,ModuleFields.Field> inputs=new LinkedHashMap<>();
    private record Edit(String key,double value,String text) {}
    private final LinkedHashMap<String,Edit> pending=new LinkedHashMap<>();
    private Edit sent;
    private int ticks, playbackStart;
    private float yaw=.29f, pitch=.16f;
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(button==0 && dragging) {
            yaw+=(float)dx*.016f;
            pitch=Math.clamp(pitch+(float)dy*.016f,-1.55f,1.55f);
            return true;
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    OrbPreviewScreen(HeartDashboardScreen parent,VirtualModule module) {
        super(label("type_energy_orb"));
        this.parent=parent;
        this.module=VirtualModule.load(module.save());
        impact=new OrbImpactPreview(this.module);
        revision=parent.getMenu().graphRevision();
        style=OrbFlight.style(module);
    }
    private static Component label(String key) { return Component.translatable("dashboard.sablelife."+key); }
    static boolean visible(VirtualModule m,String k) {
        boolean charge=m.value("orbCharge")==1, interrupt=charge && m.value("orbInterrupt")==1;
        boolean radial=OrbParticleBurst.selected(m);
        boolean deflect=m.value("orbDeflect")==1, blast=m.value("explode")==1;
        if (k.startsWith("chargeSound")) return charge;
        if (k.startsWith("blastSound")) return blast;
        if (k.startsWith("orbReturnColor")) return deflect && m.value("orbResponse")!=2;
        return switch(k) {
            case "orbBurstCount","orbBurstWidth","orbBurstLength" -> m.value("orbShell")==5;
            case "orbRingCount","orbRingWidth","orbRingRadius" -> m.value("orbShell")==0;
            case "orbArcCount","orbArcWidth" -> m.value("orbShell")==3;
            case "orbVortexCount","orbVortexWidth" -> m.value("orbShell")==4;
            case "orbRays","orbRender" -> m.value("orbCore")==0;
            case "chargeTime","orbInitial","orbFollow","orbInterrupt" -> charge;
            case "orbBreakChannel" -> interrupt;
            case "orbMeasure","orbMargin" -> interrupt || deflect;
            case "orbHits" -> (interrupt || deflect) && m.value("orbMeasure")==0;
            case "orbDamage" -> (interrupt || deflect) && m.value("orbMeasure")==1;
            case "orbResponse","orbDeflectChannel" -> deflect;
            case "orbMultiplier","orbReturnChannel" -> deflect && m.value("orbResponse")!=2;
            case "blastStyle" -> blast;
            case "blastParticleCount" -> blast && radial;
            case "blastTint" -> blast && !radial && m.value("blastStyle")!=0;
            case "blastDuration","blastVisualRadius" -> blast && m.value("blastStyle")!=0;
            case "blastColor" -> blast && !radial && m.value("blastStyle")!=0 && m.value("blastTint")==1;
            case "blastDamage","blastRadius","blastBlocks","orbKnockback",
                    "impactParticles" -> blast;
            case "impactSpreadMode","impactCount" -> blast && !radial;
            case "impactSpreadRadius" -> blast && !radial && m.value("impactSpreadMode")==1;
            default -> true;
        };
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        dragging=button==0 && x<divider && y>=36;
        return super.mouseClicked(x,y,button);
    }

    private List<ModuleFields.Field> appearance() {
        return ModuleFields.forType(module.type()).stream()
                .filter(f -> OrbSection.of(f.key())==OrbSection.APPEARANCE && !f.key().equals("orbPreview"))
                .filter(f -> ModuleColors.visible(module,f.key()) && visible(module,f.key())).toList();
    }

    @Override protected void init() {
        inputs.clear();
        divider=Math.max(110,width-Math.clamp(width/2,196,310));
        rows=appearance();
        capacity=Math.max(1,(height-70)/20);
        int last=(rows.size()-1)/capacity;
        page=Math.clamp(page,0,last);
        addRenderableWidget(LifeUiStyle.button(label("back"),width-81,10,71,20,this::onClose));
        addRenderableWidget(LifeUiStyle.button(label(playing?"orb_tab_pause":"orb_tab_play"),divider-80,10,70,20,()->{
            playing=!playing;
            playbackStart=ticks;
            rebuildWidgets();
        }));
        int x=divider+8,w=width-x-12;
        int col=x+Math.round(w*.45f);
        for(int i=0;i<capacity && page*capacity+i<rows.size();i++) {
            var field=rows.get(page*capacity+i);
            var key=field.key();
            int y=36+20*i, right=width-12;
            if(field.choice()) {
                int left=col;
                boolean color=ModuleColors.color(module.type(),key);
                if(color) {
                    addRenderableWidget(LifeUiStyle.button(Component.literal("RGB"),left,y,29,18,()->pickColor(key)));
                    left+=31;
                }
                boolean custom=color && module.value(key+"Rgb")==1;
                var title=custom ? Component.literal(String.format("#%06X",ModuleColors.packed(module,key)&0xffffff))
                        : label("choice_"+field.choiceKey((int)module.value(key)));
                var button=addRenderableWidget(LifeUiStyle.button(title,left,y,right-left,18,()->cycle(field,1)));
                LifeUiStyle.reverse(button,()->cycle(field,-1));
            } else {
                var input=addRenderableWidget(new EditBox(font,col+1,y+1,right-col-2,16,label(key)));
                input.setMaxLength(9);
                input.setValue(number(module.value(key)));
                input.setResponder(value->{
                    double n;
                    try { n=Double.parseDouble(value); } catch(NumberFormatException ignored) { n=Double.NaN; }
                    boolean valid=Double.isFinite(n) && n>=field.min() && n<=field.max()
                            && (!key.endsWith("Count") || n==Math.rint(n));
                    input.setTextColor(valid ? 0xE0E0E0 : 0xff7777);
                    if(valid) change(key,n,"",true);
                });
                inputs.put(input,field);
            }
        }
        if(last>0) {
            addRenderableWidget(LifeUiStyle.button(Component.literal("â€¹"),x,height-29,35,18,()->{page--;rebuildWidgets();})).active=page>0;
            addRenderableWidget(LifeUiStyle.button(Component.literal("â€º"),width-47,height-29,35,18,()->{page++;rebuildWidgets();})).active=page<last;
        }
    }

    private static String number(double v) {
        return java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        for(var entry:inputs.entrySet()) if(entry.getKey().isMouseOver(x,y) && dy!=0) {
            var field=entry.getValue();
            double step=field.key().endsWith("Count") || field.key().equals("orbSpin") ? 1 : .05;
            double value=module.value(field.key())+Math.signum(dy)*step;
            entry.getKey().setValue(number(Math.clamp(Math.round(value*100)/100.,field.min(),field.max())));
            return true;
        }
        return super.mouseScrolled(x,y,dx,dy);
    }

    private void pickColor(String key) {
        var rgb=ModuleColors.vector(module,key);
        int current=(Math.round(rgb.x*255)<<16)|(Math.round(rgb.y*255)<<8)|Math.round(rgb.z*255);
        minecraft.setScreen(new ColorPickerScreen(this,label(key),current,current,(custom,color)->
                change(key+"Rgb",custom?1:0,((color>>16)&255)+","+((color>>8)&255)+","+(color&255),false)));
    }

    private void cycle(ModuleFields.Field field,int step) {
        String key=field.key();
        int id=field.nextChoice((int)module.value(key),step);
        if(key.equals("orbShell") && id==2) id=field.nextChoice(id,step);
        if(ModuleColors.color(module.type(),key) && module.value(key+"Rgb")==1) change(key+"Rgb",0,"",false);
        change(key,id,"",false);
        rebuildWidgets();
    }

    private void change(String key,double value,String text,boolean typing) {
        if(closing || failed || text.isEmpty() && module.value(key)==value || !module.edit(key,value,text)) return;
        style=OrbFlight.style(module);
        returned=key.startsWith("orbReturnColor");
        pending.put(key,new Edit(key,value,text));
        nextSend=ticks+(typing?5:0);
        sendNext();
    }

    // Keep the preview local and immediate. Send one edit per acknowledged menu revision.
    private void sendNext() {
        if(sent!=null || pending.isEmpty() || failed || (!closing && ticks<nextSend)) return;
        var menu=parent.getMenu();
        if(menu.graphRevision()!=revision) { fail(); return; }
        sent=pending.pollFirstEntry().getValue();
        sentAt=ticks;
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,revision,module.id(),
                "edit",sent.key(),sent.value(),sent.text()));
    }

    private void fail() {
        failed=true;
        minecraft.setScreen(parent);
        if(minecraft.player!=null) minecraft.player.displayClientMessage(label("orb_tab_changed"),true);
    }

    @Override public void onClose() {
        closing=true;
        sendNext();
        if(sent==null && pending.isEmpty()) minecraft.setScreen(parent);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        ticks++;
        if(sent!=null) {
            var menu=parent.getMenu();
            if(menu.graphRevision()==revision) {
                if(ticks-sentAt>100) fail();
                return;
            }
            var snapshot=menu.snapshot();
            var list=snapshot.getList("Modules",10);
            boolean accepted=false;
            for(int i=0;i<list.size();i++) {
                var tag=list.getCompound(i);
                if(!tag.hasUUID("Id") || !module.id().equals(tag.getUUID("Id"))) continue;
                var saved=VirtualModule.load(tag);
                accepted=Math.abs(saved.value(sent.key())-sent.value())<.00001;
                break;
            }
            if(!accepted) { fail(); return; }
            revision=menu.graphRevision();
            sent=null;
        }
        sendNext();
        if(closing && sent==null && !failed) minecraft.setScreen(parent);
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial) {
        g.fill(4,4,width-4,height-4,0xff252533);
        g.fill(10,36,divider-5,height-10,0xff101321);
        g.fill(divider,36,divider+1,height-10,0xff9770b5);
        int labelWidth=Math.round((width-divider-20)*.45f)-4;
        for(int i=0;i<capacity && page*capacity+i<rows.size();i++){
            var text=label(rows.get(page*capacity+i).key());
            float factor=Math.min(LifeUiStyle.scale(),labelWidth/(float)Math.max(1,font.width(text)));
            g.pose().pushPose();
            g.pose().translate(divider+8,45+i*20-font.lineHeight*factor/2,0);
            g.pose().scale(factor,factor,1);
            g.drawString(font,text,0,0,0xffe8def5,false);
            g.pose().popPose();
        }
        if(rows.size()>capacity) g.drawCenteredString(font,(page+1)+" / "+((rows.size()+capacity-1)/capacity),
                (divider+width)/2,height-24,0xffe8def5);
        LifeUiStyle.drawButtonLabel(g,title,10,10,divider-94,20,0xffe8def5);
        float age=ticks-playbackStart+partial;
        int charge=playing && module.value("orbCharge")==1 ? Math.min(60,(int)module.value("chargeTime")) : 0;
        boolean deflect=playing && module.value("orbDeflect")==1;
        boolean disperse=deflect && module.value("orbResponse")==2;
        boolean blast=playing && !disperse && module.value("explode")==1;
        float phase=age%(charge+(disperse ? 48 : 80)+(blast ? impact.cycleTicks() : 0));
        float flight=phase-charge;
        if(blast && flight>=80) {
            g.enableScissor(10,36,divider-5,height-10);
            try {
                impact.draw(g,flight-80,deflect,divider*.5f+2+(deflect?-1:1)*divider*.18f,
                        height*.5f+13,Math.min(divider*.29f,(height-56)*.45f));
            } finally { g.disableScissor(); }
            return;
        }
        boolean reverse=deflect && flight>=40;
        if(reverse && module.value("orbResponse")==2)return;
        int progress=deflect ? (int)Math.clamp(flight*2.5f,0,100) : 0;
        if(!playing && returned) progress=100;
        float size=(float)module.value("orbSize");
        float fraction=flight<0 ? Math.min(1,(float)module.value("orbInitial")/size) : 1;
        float scale=Math.min((divider-15)*(playing?.29f:.56f),(height-48)*.65f);
        if(style.getFloat("orbShell")==5) scale/=style.getFloat("burstLength");
        if(flight<0) scale*=fraction+(1-fraction)*phase/charge;
        float offset=flight<0 ? -1 : reverse ? 1-(flight-40)/20 : -1+flight/(deflect?20:40);
        g.enableScissor(10,36,divider-5,height-10);
        g.flush();
        var pose=g.pose();
        pose.pushPose();
        pose.translate(divider*.5f+2+(playing?offset*divider*.18f:0),height*.5f+13,scale+10);
        pose.pushPose();
        pose.scale(1,-1,1);
        var view=new org.joml.Quaternionf().rotationX(pitch).rotateY(yaw);
        pose.mulPose(view);
        var buffers=minecraft.renderBuffers().bufferSource();
        OrbVisual.draw(pose,buffers,style,age,scale,progress,view.conjugate(),OrbMesh.NEAR,null);
        pose.popPose();
        buffers.endBatch(OrbVisual.pass((int)style.getFloat("orbCore")));
        if(style.getFloat("orbShell")==5 && style.getFloat("orbCore")!=0) buffers.endBatch(RadiantOrb.BURST);
        pose.popPose();
        g.disableScissor();
    }
}
