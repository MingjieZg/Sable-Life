package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintRootFiles;
import dev.sablelife.SableLife;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.ownership.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.nio.file.*;
import java.util.*;

/** Opt-in only. Each stage runs in its own dedicated server process in a disposable instance. */
@EventBusSubscriber(modid="sablelife_tests")
public final class WildGlobalReplay {
    static final String stage=System.getProperty("sablelife.globalStage","");
    static int tick, last, samples;
    static long start, peak, total;
    static boolean done;
    static WildEncounters data;
    static ServerLevel level;
    static final String[] names={"probe_a","probe_b","probe_c"};
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static CompoundTag row(String name){
        return data.save(new CompoundTag(),level.registryAccess()).getList("Rules",10).stream().map(CompoundTag.class::cast)
            .filter(r->name.equals(r.getString("File"))).findFirst().orElseThrow();
    }
    static void local(String name,boolean enabled)throws Exception{
        var path=SableBlueprintRootFiles.path(level.getServer(),name);
        Files.createDirectories(path.getParent());
        NbtIo.writeCompressed(WildLifecycleReplay.template(level,true),path);
        data.loadBlueprint(level,"",name,true);
        data.configure(level,name,0,0,enabled?120:77,enabled,false,FactionRegistry.WILDS,
            new WildEncounters.Conditions(true,false,false,Set.of(),0),2,false,new WildEncounters.Density(1,8,24,48));
    }
    static FakePlayer editor() {
        var op=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"WildAuthor")){
            @Override public boolean canUseGameMasterBlocks(){return isCreative();}
        };
        op.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SableLife.WILD_ENCOUNTER_TOOL.get()));
        op.setGameMode(GameType.CREATIVE);
        return op;
    }
    static void send(WildEncounterMenu menu,FakePlayer op,String action,String value) {
        WildRuleInputGameTests.send(menu,op,"preset_"+action,value);
    }
    static void confirm(WildEncounterMenu menu,FakePlayer op) {
        String token=menu.snapshot().getString("PresetToken");
        check(!token.isBlank(),"Missing confirmation "+menu.snapshot().getString("Status"));
        send(menu,op,"confirm",token);
        check(!menu.snapshot().contains("PresetToken"),"Stuck confirmation");
    }
    static void publish() throws Exception {
        var op=editor();
        var menu=new WildEncounterMenu(1,op.getInventory(),op);
        op.setGameMode(GameType.SURVIVAL);
        send(menu,op,"auto_save","");
        check(!menu.snapshot().contains("PresetToken"),"Survival write");
        op.setGameMode(GameType.CREATIVE);
        send(menu,op,"page","0:3");
        send(menu,op,"auto_save","");
        confirm(menu,op);
        check(menu.snapshot().getBoolean("Automatic"),"Save failed");
        send(menu,op,"auto_update","");
        confirm(menu,op);
        send(menu,op,"save","../escape");
        check(menu.snapshot().getString("Status").equals("preset_name"),"Unsafe name");
        send(menu,op,"save","x".repeat(80));
        check(menu.snapshot().getString("Status").equals("preset_name"),"Long name");
        try {
            send(menu,op,"save","x".repeat(81));
            throw new AssertionError("Oversized request");
        }catch(io.netty.handler.codec.EncoderException expected){}
        for(int i=0;i<7;i++)send(menu,op,"save","list"+i);
        check(menu.snapshot().getInt("PresetPage")==2 && menu.snapshot().getList("Presets",8).size()==1,"Pagination");
        send(menu,op,"delete","list6");
        confirm(menu,op);
        check(menu.snapshot().getInt("PresetPage")==1 && menu.snapshot().getInt("PresetPages")==2,"Page clamp");
        send(menu,op,"update","list5");
        confirm(menu,op);
        send(menu,op,"page","0:3");
        check(menu.snapshot().getList("Presets",8).getString(0).equals("list0"),"Previous page");
        send(menu,op,"save","list0");
        check(menu.snapshot().getString("Status").equals("preset_exists"),"Overwrite");
        check(data.removeRule(level,names[2]),"Cannot remove test rule");
        send(menu,op,"save","partial");
        check(menu.snapshot().getString("Status").equals("preset_saved"),"Partial save failed");
        send(menu,op,"page","0:10");
        var beforeMerge=data.exportList();
        send(menu,op,"merge","list0");
        String cancelled=menu.snapshot().getString("PresetToken");
        check(!cancelled.isBlank() && beforeMerge.equals(data.exportList()),"Merge before confirmation");
        send(menu,op,"cancel","");
        send(menu,op,"confirm",cancelled);
        check(beforeMerge.equals(data.exportList()),"Cancelled merge applied");
        send(menu,op,"merge","list0");
        confirm(menu,op);
        check(menu.snapshot().getInt("PresetAdded")==1 && menu.snapshot().getInt("PresetSkipped")==2,"Merge");
        send(menu,op,"merge","list0");
        confirm(menu,op);
        check(menu.snapshot().getInt("PresetAdded")==0,"Duplicate merge");
        System.out.println("GLOBAL permissions, codec, save, update, paging, delete, merge PASS");
    }
    static void replaceLive() {
        var op=editor();
        var menu=new WildEncounterMenu(1,op.getInventory(),op);
        send(menu,op,"page","0:10");
        var before=Arrays.stream(names).map(WildGlobalReplay::row).toList();
        send(menu,op,"replace","partial");
        send(menu,op,"cancel","");
        check(data.configuredFiles(level).size()==3,"Cancel replaced rules");
        send(menu,op,"replace","partial");
        confirm(menu,op);
        check(data.configuredFiles(level).size()==2 && row(names[2]).getBoolean("Retired"),"Dropped active tracking");
        send(menu,op,"replace","list0");
        confirm(menu,op);
        check(before.equals(Arrays.stream(names).map(WildGlobalReplay::row).toList()),"Replace reset IDs or cooldowns");
        send(menu,op,"replace","partial");
        confirm(menu,op);
        System.out.println("GLOBAL replace and restore live tracking PASS");
    }
    static void setup() throws Exception {
        var server=level.getServer();
        data=WildEncounters.get(server);
        System.out.println("GLOBAL SOURCE "+data.getClass().getProtectionDomain().getCodeSource().getLocation());
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++) level.setChunkForced(256+x,256+z,true);
        if(stage.equals("manual")){
            var op=editor();
            var menu=new WildEncounterMenu(1,op.getInventory(),op);
            var dir=WildListFiles.directory(server,true);
            Files.writeString(dir.resolve("global.nbt"),"corrupt");
            send(menu,op,"page","0:10");
            check(menu.snapshot().getBoolean("AutomaticError"),"Global read failure hidden");
            send(menu,op,"merge","list0");
            confirm(menu,op);
            data.configure(level,names[0],0,0,77,false,false);
            send(menu,op,"merge","list0");
            confirm(menu,op);
            check(!row(names[0]).getBoolean("Enabled")&&row(names[0]).getInt("Cooldown")==77,"Merge overwrote local rule");
            send(menu,op,"replace","list0");
            data.configure(level,names[0],0,0,78,false,false);
            confirm(menu,op);
            check(row(names[0]).getInt("Cooldown")==78,"Stale confirmation accepted");
            send(menu,op,"replace","list0");
            confirm(menu,op);
            check(row(names[0]).getBoolean("Enabled")&&row(names[0]).getInt("Cooldown")==120,"Replace ignored preset");
            var before=data.exportList();
            var invalid=before.copy();
            invalid.getList("Rules",10).getCompound(1).putString("File","missing_preset_fixture");
            WildListFiles.write(dir.resolve("wild-invalid.nbt"),invalid,false);
            send(menu,op,"page","0:10");
            send(menu,op,"replace","invalid");
            confirm(menu,op);
            check(data.exportList().equals(before),"Partial replace on missing file");
            finish();return;
        }
        if(stage.equals("disable")){
            var op=editor();
            var menu=new WildEncounterMenu(1,op.getInventory(),op);
            send(menu,op,"page","0:5");
            send(menu,op,"disable","");
            confirm(menu,op);
            check(!menu.snapshot().getBoolean("Automatic")&&data.configuredFiles(level).size()==3,"Disable erased local rules");
            finish();return;
        }
        if(stage.equals("disabled")){
            check(data.configuredFiles(level).isEmpty(),"Auto still active");
            finish();return;
        }
        if(stage.equals("retired")){
            check(data.configuredFiles(level).size()==2 && row(names[2]).getBoolean("Retired"),"Auto undid replace on reload");
            var op=editor();
            var menu=new WildEncounterMenu(1,op.getInventory(),op);
            send(menu,op,"page","0:10");
            send(menu,op,"merge","list0");
            confirm(menu,op);
        }
        if(stage.equals("prepare")){
            for(String name:names)local(name,true);
            finish();return;
        }
        if(stage.equals("old")){local(names[0],false);finish();return;}
        if(stage.equals("publish")||stage.equals("base")){
            for(String name:names)local(name,true);
            if(stage.equals("publish"))publish();
        }
        check(data.configuredFiles(level).size()==3,"Rules missing "+data.configuredFiles(level));
        if(stage.equals("conflict"))check(!row(names[0]).getBoolean("Enabled")&&row(names[0]).getInt("Cooldown")==77,"Local override lost");
        if(stage.equals("reload")||stage.equals("retired")){
            last=3;
            for(String name:names)check(row(name).getList("Encounters",10).size()==1&&row(name).getLong("Next")>level.getGameTime(),"Tracking or cooldown lost");
        }else for(String name:names)check(row(name).getLong("Next")==0&&row(name).getList("Encounters",10).isEmpty(),"World state leaked");
        var player=TestActors.creative(level);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(4096.5,level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,4096,4096)+2,4096.5);
        level.addNewPlayer(player);
    }
    static void finish(){
        done=true;
        System.out.println("GLOBAL PASS "+stage+" count="+last+" peakMs="+peak/1e6+" sustainedMs="+total/1e6/Math.max(1,samples)+" n="+samples);
        level.getServer().halt(false);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void pre(ServerTickEvent.Pre event){
        if(!stage.isEmpty())start=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void post(ServerTickEvent.Post event){
        if(stage.isEmpty()||done)return;
        try{
            if(tick++==0){level=event.getServer().overworld();setup();return;}
            long elapsed=System.nanoTime()-start;
            int count=0;
            for(String name:names)count+=data.snapshot(level,name).getInt("ActiveCount");
            if(count>last){peak=Math.max(peak,elapsed);last=count;}
            if(tick>160){total+=elapsed;samples++;}
            if(tick>=280){
                check(count==(stage.equals("conflict")?2:3),"Wrong population "+count);
                for(String name:names){
                    var r=row(name);
                    check(r.getList("Encounters",10).size()==(r.getBoolean("Enabled")?1:0),"Duplicate or missing "+name);
                    System.out.println("GLOBAL ROW "+name+" "+r.getLong("Next")+" "+r.getList("Encounters",10));
                }
                if(stage.equals("reload")) replaceLive();
                finish();
            }
        }catch(Throwable e){done=true;e.printStackTrace();event.getServer().halt(false);}
    }
}
