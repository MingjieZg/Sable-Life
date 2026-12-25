package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.sablelife.attack.ModuleArrow;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import io.netty.buffer.Unpooled;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import java.util.*;
@GameTestHolder("sablelife_move64_tests")
@PrefixGameTestTemplate(false)
public final class MoveCapacityGameTests {
    @GameTest(template="combat",timeoutTicks=200)
    public static void graphStress(GameTestHelper h){
        var modules=new ArrayList<VirtualModule>();
        for(int i=0;i<1024;i++)modules.add(new VirtualModule(i<32?"move_set":"signal_logic"));
        var links=new ArrayList<ModuleConnections.Link>();
        for(int i=0;i<32;i++)for(int m=0;m<64;m++)for(int a=0;a<32;a++)
            links.add(new ModuleConnections.Link(modules.get(i).id(),modules.get(32+a).id(),"move","Test "+m,m));
        for(int i=64;i<1000;i++)links.add(new ModuleConnections.Link(modules.get(i).id(),modules.get(i==999?64:i+1).id(),"sound","",-1));
        links.add(new ModuleConnections.Link(modules.get(32).id(),UUID.randomUUID(),"hit","",-1));
        var endpoints=List.of(new ModuleConnections.Endpoint(modules.get(1000).id(),4,false,true,"sensor"),
                new ModuleConnections.Endpoint(modules.get(1001).id(),4,false,false,"trigger"),
                new ModuleConnections.Endpoint(modules.get(1002).id(),4,true,false,"trigger"));
        var pages=ModuleGraphPacket.pages(3,12,modules,links,endpoints,ch->false);
        var data=new byte[pages.getFirst().total()];
        int bytes=0,max=0;
        for(var p:pages){
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
            try {
                ModuleGraphPacket.CODEC.encode(buf,p);
                max=Math.max(max,buf.readableBytes());
                bytes+=buf.readableBytes();
                var q=ModuleGraphPacket.CODEC.decode(buf);
                System.arraycopy(q.bytes(),0,data,q.offset(),q.bytes().length);
                h.assertTrue(!buf.isReadable() && q.container()==3 && q.revision()==12,"graph codec");
            }finally{buf.release();}
        }
        var graph=ModuleGraph.read(data,1024);
        h.assertTrue(graph.edges.size()==1024+936+1+3 && graph.nodes.size()==1027,"merged edges, missing and channel nodes");
        h.assertTrue(graph.reach(64,true).size()==936 && graph.reach(64,false).size()==936,"feedback loop");
        h.assertTrue(graph.reach(1000,true).equals(Set.of(1000,-9,1001)) && graph.nodes.get(1023).isolated(),"channel separation");
        h.assertTrue(graph.edges.get(31).reasons.get(63).actionMask()==Integer.MIN_VALUE,"last action");
        h.assertTrue(graph.reach(32,false).size()==33 && graph.reach(0,true).size()==34,"both directions");
        h.assertTrue(pages.size()>1 && max<65536,"page size");
        System.out.println("GRAPH_STRESS bytes="+bytes+" max="+max+" pages="+pages.size()+" edges="+graph.edges.size());
        h.succeed();
    }

    @GameTest(template="combat")
    public static void moveFolders(GameTestHelper h){
        var modules=new HeartModules();
        var table=new VirtualModule("move_set");
        var set=table.moveSet();
        h.assertTrue(set.edit("add",0,"",modules) && set.edit("folder_create",0,"Walk",modules),"empty folder");
        h.assertTrue(!set.edit("folder_create",0,"Walk",modules) && !set.edit("folder_create",0,"x".repeat(33),modules),"invalid names");
        h.assertTrue(set.edit("folder_assign",0,"Walk",modules) && set.edit("add_in",0,"Walk",modules),"membership");
        h.assertTrue(set.edit("duplicate",0,"0",modules) && set.get(1).folder().equals("Walk"),"copy inherits");
        var order=set.moves().stream().map(m->m.config().id()).toList();
        h.assertTrue(set.edit("folder_item",0,"down",modules) && set.get(0).displayOrder()==1,"display order");
        h.assertTrue(set.edit("folder_color",0,"4",modules) && set.edit("folder_rename",0,"Patrol",modules),"color and rename");
        h.assertTrue(!set.edit("folder_color",0,"8",modules) && !set.edit("folder_assign",1,"Missing",modules),"invalid request");
        var copy=VirtualModule.load(table.save()).moveSet();
        h.assertTrue(copy.folderColor("Patrol")==4 && (FolderLayout.COLORS[4]>>>24)==255 && copy.get(0).displayOrder()==1,"round trip");
        h.assertTrue(copy.edit("folder_delete",0,"",modules) && copy.moves().stream().allMatch(m->m.folder().isEmpty()),"retain moves");
        h.assertTrue(copy.moves().stream().map(m->m.config().id()).toList().equals(order),"unchanged execution order");
        h.succeed();
    }

    private static HeartBlockEntity fixture(GameTestHelper h) {
        var level=h.getLevel();var p=h.absolutePos(new BlockPos(4,6,4));level.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
        var body=SubLevelAssemblyHelper.assembleBlocks(level,p,List.of(p,p.east()),new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY(),p.getZ()));
        var heart=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        var pig=EntityType.PIG.create(level);pig.setNoAi(true);pig.setNoGravity(true);pig.setPos(SableBodyProbe.toWorld(level,heart.getBlockPos().getCenter()).add(0,0,3));level.addFreshEntity(pig);
        return heart;
    }

    @GameTest(template="combat",timeoutTicks=360)
    public static void fullTables(GameTestHelper h){
        var heart=fixture(h);
        var modules=heart.modules();
        var player=FakePlayerFactory.getMinecraft(h.getLevel());
        player.setGameMode(GameType.CREATIVE);
        player.setPos(ModuleArena.corePosition(heart).add(0,1,2));
        var targets=new ArrayList<VirtualModule>();
        for(int i=0;i<32;i++)targets.add(modules.add("signal_logic"));
        for(int group=0;group<4;group++){
            var module=modules.add("move_set");
            var table=module.moveSet();
            for(int i=0;i<64;i++){
                h.assertTrue(table.edit("add",0,"",modules),"move "+i);
                var rule=table.get(i).config();
                rule.edit("name",0,"多阶段测试 "+i);
                for(var field:ModuleFields.moveRules()) rule.edit(field.key(),rule.value(field.key()),"");
                rule.edit("dispatchTargetGate",1,"");
                rule.edit("dispatchDamageWindow",80,"");
                rule.edit("dispatchCooldown",2,"");
                for(var target:targets)h.assertTrue(table.edit("action_add",0,i+"|"+target.id(),modules),"action");
                h.assertTrue(!table.edit("action_add",0,i+"|"+targets.getFirst().id(),modules),"33 actions");
            }
            h.assertTrue(!table.edit("add",0,"",modules) && !table.edit("duplicate",0,"0",modules),"65 moves");
            DashboardSelection.set(heart,player.getUUID(),module.id());
            var menu=new HeartDashboardMenu(4,player.getInventory(),heart);
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
            try{
                var packet=new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(4,1,0,menu.getSlot(0).getItem());
                var codec=net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket.STREAM_CODEC;
                codec.encode(buf,packet);
                int size=buf.readableBytes();
                var tag=codec.decode(buf).getItem().get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag();
                System.out.println("MOVE64 tables="+(group+1)+" slotBytes="+size+" nbtCost="+tag.sizeInBytes()+" editable="+tag.getBoolean("Editable"));
                var row=tag.getList("Modules",10).getCompound(32+group);
                h.assertTrue(size<1600000 && !buf.isReadable() && tag.getBoolean("Editable")
                    && VirtualModule.load(row).moveSet().get(63).actions().size()==32,"slot too large or missing data");
            }finally{buf.release();}
        }
        targets.forEach(m->m.edit("enabled",0,""));
        var badMenu=new HeartDashboardMenu(5,player.getInventory(),heart);
        var bad=badMenu.snapshot();
        System.out.println("MOVE64 broken cost="+bad.sizeInBytes()+" editable="+bad.getBoolean("Editable"));
        h.assertTrue(bad.getBoolean("Editable") && VirtualModule.load(bad.getList("Modules",10).getCompound(35)).moveSet().get(63).actions().get(31).module().equals(targets.getLast().id()),"broken refs blocked repair");
        targets.forEach(m->m.edit("enabled",1,""));
        var loaded=new HeartModules();
        loaded.load(modules.save());
        h.assertTrue(loaded.all().size()==36 && loaded.all().getLast().moveSet().get(63).actions().size()==32,"save and load");
        heart.tryActivate(player);
        var samples=new ArrayList<Long>();
        h.onEachTick(()->{
            if(h.getTick()<20)return;
            var server=h.getLevel().getServer();
            var times=server.getTickTimesNanos();
            samples.add(times[Math.floorMod(server.getTickCount()-1,times.length)]);
            if(samples.size()==120){
                Collections.sort(samples);
                System.out.println("MOVE64 active="+heart.operational()+" mean="+samples.stream().mapToLong(v->v).average().orElseThrow()/1e6+" p95="+samples.get(113)/1e6);
                h.assertTrue(heart.operational(),"not active");
                h.succeed();
            }
        });
    }

    @GameTest(template="combat",batch="folder_actions")
    public static void folderActions(GameTestHelper h){
        var heart=fixture(h);
        var player=FakePlayerFactory.getMinecraft(h.getLevel());
        player.setGameMode(GameType.CREATIVE);
        player.setPos(ModuleArena.corePosition(heart).add(0,1,2));
        var modules=heart.modules();
        var a=modules.add("move_set");var b=modules.add("move_set");
        var menu=new HeartDashboardMenu(1,player.getInventory(),heart);
        int rev=modules.revision();
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try{
            var request=new ModuleNetworking.Action(1,rev,a.id(),"folder","create",0,"机动");
            ModuleNetworking.Action.CODEC.encode(buf,request);
            System.out.println("MOVE64 requestBytes="+buf.readableBytes());
            var r=ModuleNetworking.Action.CODEC.decode(buf);
            h.assertTrue(menu.action(player,r.revision(),r.module(),r.operation(),r.key(),r.value(),r.text()),"create");
        }finally{buf.release();}
        h.assertTrue(!menu.action(player,rev,a.id(),"folder","delete",0,""),"stale revision");
        h.assertTrue(!menu.action(player,modules.revision(),a.id(),"folder","create",0,"x".repeat(33)),"name bound");
        for(var m:List.of(a,b))h.assertTrue(menu.action(player,modules.revision(),m.id(),"group","",0,"机动"),"assign");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","item",1,""),"move");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","color",0,"5"),"color");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","rename",0,"Patrol"),"rename");
        var saved=modules.save();
        var copy=new HeartModules();copy.load(saved);
        var layout=new FolderLayout();layout.load(saved);
        var rows=layout.rows(copy.all(),copy.all(),Set.of(),false);
        h.assertTrue(rows.get(1).module().id().equals(b.id())&&copy.all().getFirst().id().equals(a.id())&&layout.color("Patrol")==5,"order and color");
        h.assertTrue(layout.rows(copy.all(),copy.all(),Set.of("Patrol"),false).size()==1 && layout.rows(copy.all(),copy.all(),Set.of("Patrol"),true).size()==3,"collapse and search");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","delete",0,"")&&modules.all().size()==2&&a.group().isEmpty(),"delete");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","create",0,"Engine"),"create empty");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"add","move_set",0,"Engine")&&modules.all().getLast().group().equals("Engine"),"add in folder");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","create",0,"B"),"second");
        h.assertTrue(menu.action(player,modules.revision(),a.id(),"folder","up",1,""),"swap folders");
        layout.load(modules.save());
        h.assertTrue(layout.names(modules.all()).equals(List.of("B","Engine")),"folder order");
        h.assertTrue(!menu.action(player,modules.revision(),a.id(),"folder","rename",1,"B"),"duplicate");
        player.setGameMode(GameType.SPECTATOR);
        try{h.assertTrue(!menu.action(player,modules.revision(),a.id(),"folder","delete",0,""),"permissions");}
        finally{player.setGameMode(GameType.CREATIVE);}
        h.succeed();
    }
}
