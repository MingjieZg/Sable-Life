package dev.sablelife.client;

import dev.sablelife.module.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Local camera and node positions only. No graph edits are sent to the server. */
public final class ModuleGraphScreen extends AbstractContainerScreen<HeartDashboardMenu> {
    private static final int W=132,H=32,TOP=36,FOOT=29;
    private static final int IN=0xffffd36b,OUT=0xff83caff,SELF=0xff84ecc0,LOST=0xffff7379;
    private final HeartDashboardScreen dashboard;
    private final ModuleInspectorScreen inspector;
    private final UUID origin;
    private static class Box {
        UUID uuid;
        String name,type;
        int stripe;
        boolean disabled;
        double x,y,fullX,fullY;
    }
    private final Map<Integer,Box> boxes=new LinkedHashMap<>();
    private final List<Box> modules=new ArrayList<>();
    private ModuleGraph graph,fullGraph;
    private double fullOx,fullOy,fullZoom;
    private net.minecraft.client.gui.components.Button relatedButton;
    private EditBox search;
    private int revision,received,ticks,selected,match;
    private byte[] data;
    private boolean failed,pan;
    private Integer drag,lastClick;
    private long clicked;
    private Set<Integer> before=Set.of(),after=Set.of();
    private double ox,oy,zoom=1;
    private ModuleGraph.Edge hovered;
    private int detailPage;

    ModuleGraphScreen(HeartDashboardScreen dashboard,ModuleInspectorScreen inspector,UUID origin){
        super(dashboard.getMenu(),Minecraft.getInstance().player.getInventory(),tr("graph"));
        this.dashboard=dashboard;
        this.inspector=inspector;
        this.origin=origin;
    }
    private static Component tr(String key,Object...args){return Component.translatable("inspector.sablelife."+key,args);}
    @Override protected void init(){
        imageWidth=width;
        imageHeight=height;
        super.init();
        String old=search==null?"":search.getValue();
        int button=Math.min(84,width/6);
        search=addRenderableWidget(new EditBox(font,10,9,width-button*4-38,18,tr("graph_search")));
        search.setHint(tr("graph_search"));
        search.setValue(old);
        search.setResponder(s->{match=0;if(!s.isBlank())locate();});
        String[] keys={"graph_fit","graph_related","graph_reset","graph_list"};
        Runnable[] actions={this::fit,this::toggleRelated,this::reset,()->minecraft.setScreen(inspector)};
        for(int i=0;i<keys.length;i++){
            var control=addRenderableWidget(LifeUiStyle.button(tr(keys[i]),width-8-(keys.length-i)*(button+4),9,button,18,actions[i]));
            if(i==1){
                relatedButton=control;
                control.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("graph_related_help")));
            }
        }
        search.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("graph_help")));
        request();
    }
    private void request(){
        var snapshot=menu.snapshot();
        revision=snapshot.getInt("Revision");
        graph=fullGraph=null;
        relatedButton.setMessage(tr("graph_related"));
        relatedButton.active=false;
        hovered=null;
        drag=lastClick=null;
        pan=false;
        failed=false;
        data=null;
        ticks=received=0;
        boxes.clear();
        modules.clear();
        selected=0;
        for(var tag:snapshot.getList("Modules",10)){
            var row=(net.minecraft.nbt.CompoundTag)tag;
            Box box=new Box();
            box.uuid=row.getUUID("Id");
            if(box.uuid.equals(origin))selected=modules.size();
            String type=row.getString("Type");
            box.type=Component.translatable("dashboard.sablelife.type_"+type).getString();
            box.name=row.getString("Name").isBlank()?box.type:row.getString("Name");
            box.stripe=ModuleCategory.of(type).color;
            box.disabled=!row.getBoolean("Enabled");
            modules.add(box);
        }
        dashboard.inspectAction("graph",origin,0,"");
    }
    @Override protected void containerTick(){
        super.containerTick();
        if(menu.graphRevision()!=revision){request();return;}
        if(graph==null && !failed && ++ticks%30==0){
            if(ticks>=120)failed=true;
            else dashboard.inspectAction("graph",origin,0,"");
        }
    }
    public static void receive(ModuleGraphPacket p){
        if(Minecraft.getInstance().screen instanceof ModuleGraphScreen s && s.menu.containerId==p.container()
                && s.revision==p.revision() && s.graph==null)s.accept(p);
    }
    public int edgeCount(){return graph==null?-1:graph.edges.size();}
    private void accept(ModuleGraphPacket p){
        if(p.total()==0){failed=true;return;}
        if(p.offset()==0){data=new byte[p.total()];received=0;}
        if(data==null || data.length!=p.total() || received!=p.offset())return;
        System.arraycopy(p.bytes(),0,data,received,p.bytes().length);
        received+=p.bytes().length;
        if(received!=data.length)return;
        try {
            graph=ModuleGraph.read(data,modules.size());
            for(var node:graph.nodes.values()){
                Box box;
                if(node.channel()>0){
                    box=new Box();
                    box.name=tr("channel").getString()+" "+node.channel();
                    box.type=node.external()?tr("graph_external").getString():tr("channels").getString();
                    box.stripe=0xffc395fa;
                } else if(node.id>=modules.size()){
                    box=new Box();
                    box.name=tr("missing").getString();
                    box.type="#"+(node.id-modules.size()+1);
                    box.stripe=LOST;
                } else box=modules.get(node.id);
                boxes.put(node.id,box);
            }
            if(boxes.isEmpty())return;
            relatedButton.active=true;
            reset();
            select(selected);
            if(!search.getValue().isBlank())locate();
            else if(zoom<0.55)focus();
        } catch(RuntimeException ex){
            com.mojang.logging.LogUtils.getLogger().warn("Unable to read module graph",ex);
            graph=null;
            failed=true;
        } finally {data=null;}
    }
    private void toggleRelated(){
        if(graph==null || !boxes.containsKey(selected))return;
        hovered=null;
        drag=lastClick=null;
        pan=false;
        match=detailPage=0;
        if(fullGraph==null){
            fullGraph=graph;
            fullOx=ox;fullOy=oy;fullZoom=zoom;
            for(Box box:boxes.values()){box.fullX=box.x;box.fullY=box.y;}
            graph=fullGraph.related(selected);
            reset();
        }else{
            graph=fullGraph;
            fullGraph=null;
            ox=fullOx;oy=fullOy;zoom=fullZoom;
            for(Box box:boxes.values()){box.x=box.fullX;box.y=box.fullY;}
        }
        select(selected);
        relatedButton.setMessage(tr(fullGraph==null?"graph_related":"graph_all"));
        search.setTextColor(0xffeeeeee);
    }
    private void reset(){
        if(graph==null)return;
        for(var node:graph.nodes.values()){
            Box b=boxes.get(node.id);
            b.x=node.column*214;
            b.y=node.row*25;
        }
        fit();
    }
    private void fit(){
        if(graph==null || graph.nodes.isEmpty())return;
        double l=Double.MAX_VALUE,t=l,r=-l,b=-l;
        for(int id:graph.nodes.keySet()){
            Box box=boxes.get(id);
            l=Math.min(l,box.x);r=Math.max(r,box.x+W);
            t=Math.min(t,box.y);b=Math.max(b,box.y+H);
        }
        zoom=Math.min(1.25,Math.min((width-34)/(r-l),(height-TOP-FOOT-24)/(b-t)));
        center((l+r)/2,(t+b)/2);
    }
    private void center(double x,double y){
        ox=width*.5-x*zoom;
        oy=(height+TOP-FOOT)*.5-y*zoom;
    }
    private void focus(){
        Box b=boxes.get(selected);
        if(b!=null){
            zoom=Math.min(1.2,(width-24)/370.0);
            double shift=before.size()==1 && after.size()>1?100:after.size()==1 && before.size()>1?-100:0;
            center(b.x+W*.5+shift,b.y+H*.5);
        }
    }
    private void locate(){
        String q=search.getValue().strip().toLowerCase(Locale.ROOT);
        if(graph==null || q.isBlank())return;
        var hits=new ArrayList<Integer>();
        graph.nodes.keySet().forEach(id->{
            Box b=boxes.get(id);
            if((b.name+" "+b.type).toLowerCase(Locale.ROOT).contains(q) || b.uuid!=null && q.equals("#"+(id+1)))hits.add(id);
        });
        if(!hits.isEmpty()){select(hits.get(match++%hits.size()));focus();}
        search.setTextColor(hits.isEmpty()?LOST:0xffeeeeee);
    }
    private void select(int id){
        selected=id;
        before=graph.reach(id,false);
        after=graph.reach(id,true);
    }
    private boolean canvas(double y){return y>=TOP && y<height-FOOT;}
    private Integer hit(double x,double y){
        if(!canvas(y))return null;
        double u=(x-ox)/zoom,v=(y-oy)/zoom;
        for(var e:boxes.entrySet()){
            if(!graph.nodes.containsKey(e.getKey()))continue;
            Box b=e.getValue();
            if(u>=b.x && u<b.x+W && v>=b.y && v<b.y+H)return e.getKey();
        }
        return null;
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(!canvas(y) || graph==null)return super.mouseClicked(x,y,button);
        setFocused(null);
        drag=button==0?hit(x,y):null;
        pan=button==2 || button==0 && drag==null;
        if(drag!=null){
            select(drag);
            long now=net.minecraft.Util.getMillis();
            if(drag.equals(lastClick) && now-clicked<300 && boxes.get(drag).uuid!=null){
                dashboard.openGraphProperties(boxes.get(drag).uuid);
            }
            clicked=now;
        }
        lastClick=drag;
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        drag=null;pan=false;
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(pan){ox+=dx;oy+=dy;return true;}
        if(drag!=null && boxes.containsKey(drag)){
            Box b=boxes.get(drag);
            b.x+=dx/zoom;b.y+=dy/zoom;
            lastClick=null;
            return true;
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double amount){
        if(!canvas(y) || graph==null)return super.mouseScrolled(x,y,horizontal,amount);
        if(hasShiftDown() && hovered!=null){
            detailPage=Math.floorMod(detailPage-(int)Math.signum(amount),(hovered.reasons.size()+5)/6);
            return true;
        }
        double z=Math.clamp(zoom*Math.pow(1.18,amount),0.00001,3.0);
        ox=x-(x-ox)*z/zoom;oy=y-(y-oy)*z/zoom;zoom=z;
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_F && hasControlDown()){setFocused(search);search.setFocused(true);return true;}
        if(search.isFocused() && key!=GLFW.GLFW_KEY_ESCAPE){
            if(key==GLFW.GLFW_KEY_ENTER)locate();
            else search.keyPressed(key,scan,mods);
            return true;
        }
        if(key==GLFW.GLFW_KEY_HOME){fit();return true;}
        if(key==GLFW.GLFW_KEY_F){focus();return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public void onClose(){minecraft.setScreen(inspector);}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    private int tint(int id){
        if(id>=modules.size())return LOST;
        if(id==selected)return SELF;
        if(before.contains(id))return IN;
        if(after.contains(id))return OUT;
        return 0xff66677b;
    }
    private int edgeColor(ModuleGraph.Edge e){
        if(e.to>=modules.size())return LOST;
        if(e.from==selected)return OUT;
        if(e.to==selected)return IN;
        if(before.contains(e.from)&&before.contains(e.to))return IN;
        if(after.contains(e.from)&&after.contains(e.to))return OUT;
        return 0xff44465c;
    }
    private double best;
    private void wire(GuiGraphics g,ModuleGraph.Edge e,int mx,int my,int color){
        Box a=boxes.get(e.from),b=boxes.get(e.to);
        double x=ox+(a.x+W)*zoom,y=oy+(a.y+H*.5)*zoom;
        double end=ox+b.x*zoom,ey=oy+(b.y+H*.5)*zoom;
        boolean reverse=end<=x;
        double lift=reverse?68*zoom:0;
        if(Math.max(x,end)+40*zoom<0 || Math.min(x,end)-40*zoom>width
                || Math.max(y,ey)<TOP || Math.min(y,ey)-lift>height-FOOT)return;
        // Keep both ports horizontal even when a long span makes the last chord nearly vertical.
        double arrow=zoom>.32?Math.min(6,zoom*5):0;
        double lead=arrow*1.8;
        double startX=x+lead, finishX=end-lead;
        double bend=reverse?42*zoom:Math.max(0,finishX-startX)*.52;
        int steps=zoom<.2?4:Math.abs(ey-y)>240?32:18;
        double px=x,py=y;
        var pose=g.pose().last().pose();
        var out=g.bufferSource().getBuffer(RenderType.gui());
        for(int i=0;i<=steps+1;i++){
            double nx,ny;
            if(i==0){nx=startX;ny=y;}
            else if(i>steps){nx=end-arrow*.7;ny=ey;}
            else{
                double t=(double)i/steps;
                // More samples near the two tight turns, without scaling work with drag distance.
                t=t*t*(3-2*t);
                double s=1-t;
                nx=s*s*s*startX+3*s*s*t*(startX+bend)+3*s*t*t*(finishX-bend)+t*t*t*finishX;
                ny=s*s*s*y+3*s*s*t*(y-lift)+3*s*t*t*(ey-lift)+t*t*t*ey;
            }
            double dx=nx-px,dy=ny-py,len2=dx*dx+dy*dy;
            if(len2>0 && (color!=LOST || i==0 || i==steps || i%2==1)){
                double u=Math.clamp(((mx-px)*dx+(my-py)*dy)/len2,0,1);
                double hx=px+u*dx-mx,hy=py+u*dy-my;
                if(hx*hx+hy*hy<best){best=hx*hx+hy*hy;hovered=e;}
                double scale=(e==hovered?1.45:.7)/Math.sqrt(len2);
                float ax=(float)(dy*scale),ay=(float)(-dx*scale);
                out.addVertex(pose,(float)px+ax,(float)py+ay,0).setColor(color);
                out.addVertex(pose,(float)px-ax,(float)py-ay,0).setColor(color);
                out.addVertex(pose,(float)nx-ax,(float)ny-ay,0).setColor(color);
                out.addVertex(pose,(float)nx+ax,(float)ny+ay,0).setColor(color);
            }
            px=nx;py=ny;
        }
        if(arrow>0){
            float r=(float)arrow;
            out.addVertex(pose,(float)end-r,(float)ey-r*.75f,0).setColor(color);
            out.addVertex(pose,(float)end-r,(float)ey+r*.75f,0).setColor(color);
            out.addVertex(pose,(float)end,(float)ey,0).setColor(color);
            out.addVertex(pose,(float)end,(float)ey,0).setColor(color);
        }
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        g.fill(0,0,width,height,0xff242632);
        g.fill(0,TOP,width,height-FOOT,0xff151621);
        if(graph==null){
            g.drawCenteredString(font,tr(failed?"graph_failed":"graph_loading"),width/2,height/2,0xffeeddee);
            return;
        }
        g.enableScissor(0,TOP,width,height-FOOT);
        var old=hovered;
        hovered=null;best=16;
        // Render unrelated wires underneath the selected path. At high fan-out they
        // would obscure the path, so retain their nodes and reveal links on selection.
        if(graph.edges.size()<=512 || zoom<.28){
            for(var edge:graph.edges)if(edgeColor(edge)==0xff44465c)wire(g,edge,mx,my,0xff44465c);
        }
        for(var edge:graph.edges){
            int color=edgeColor(edge);
            if(color!=0xff44465c)wire(g,edge,mx,my,color);
        }
        g.flush();
        if(hovered!=old)detailPage=0;
        for(var entry:boxes.entrySet()){
            int id=entry.getKey();
            if(!graph.nodes.containsKey(id))continue;
            Box b=entry.getValue();
            double x=ox+b.x*zoom,y=oy+b.y*zoom;
            if(x+W*zoom<0 || x>width || y+H*zoom<TOP || y>height-FOOT)continue;
            int color=tint(id);
            if(zoom<.28){
                g.fill((int)x,(int)y,(int)(x+W*zoom)+1,(int)(y+H*zoom)+1,color);
                continue;
            }
            g.pose().pushPose();
            g.pose().translate(x,y,0);
            g.pose().scale((float)zoom,(float)zoom,1);
            g.fill(0,0,W,H,color);
            g.fill(1,1,W-1,H-1,id==selected?0xff203837:0xff282937);
            g.fill(2,3,5,H-3,b.stripe);
            int text=color==0xff66677b || b.disabled?0xffa2a1ad:0xfffaf6ff;
            g.drawString(font,font.plainSubstrByWidth(b.name,W-14),9,5,text,false);
            String sub=b.uuid==null?b.type:"#"+(id+1)+"  "+b.type;
            g.drawString(font,font.plainSubstrByWidth(sub,W-14),9,18,color==0xff66677b?0xff9694aa:color,false);
            g.pose().popPose();
        }
        g.disableScissor();
        int x=10;
        for(String key:List.of("used_by","graph_selected","uses","missing")){
            var label=tr(key);
            if(x+font.width(label)>width-48)break;
            g.drawString(font,label,x,height-18,switch(key){case "used_by"->IN;case "uses"->OUT;case "missing"->LOST;default->SELF;},false);
            x+=font.width(label)+14;
        }
        g.drawString(font,Math.round(zoom*100)+"%",width-40,height-18,0xffededff,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        super.render(g,mx,my,partial);
        if(graph==null || !canvas(my) || pan || drag!=null)return;
        Integer id=hit(mx,my);
        List<Component> lines=new ArrayList<>();
        if(id!=null){
            Box b=boxes.get(id);
            lines.add(Component.literal(b.name));
            lines.add(Component.literal(b.type));
            var n=graph.nodes.get(id);
            lines.add(tr("graph_counts",n.incoming.size(),n.outgoing.size()));
            if(b.uuid!=null)lines.add(tr("graph_jump"));
        } else if(hovered!=null){
            lines.add(Component.literal(boxes.get(hovered.from).name+" → "+boxes.get(hovered.to).name));
            var list=hovered.reasons;
            for(int i=detailPage*6;i<Math.min(list.size(),detailPage*6+6);i++){
                var r=list.get(i);
                if(r.move()>=0){
                    StringJoiner actions=new StringJoiner(",");
                    for(int j=0;j<32;j++)if((r.actionMask()&(1<<j))!=0)actions.add(Integer.toString(j+1));
                    lines.add(tr("graph_action",r.move()+1,r.detail(),actions.toString()));
                }else if(r.kind().equals("channel"))lines.add(tr("channel").copy().append(" "+graph.nodes.get(Math.min(hovered.from,hovered.to)).channel()));
                else lines.add(tr("link_"+r.kind()).copy().append(" "+r.detail()));
            }
            if(list.size()>6)lines.add(tr("graph_more",detailPage+1,(list.size()+5)/6));
        }
        if(!lines.isEmpty()){
            var wrapped=new ArrayList<net.minecraft.util.FormattedCharSequence>();
            for(var line:lines)wrapped.addAll(font.split(line,Math.min(320,width-32)));
            g.renderTooltip(font,wrapped,mx,my);
        }
    }
}
