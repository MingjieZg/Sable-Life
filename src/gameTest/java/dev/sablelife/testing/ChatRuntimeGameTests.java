package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.sablelife.api.core.ChatSensorTriggeredEvent;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.neoforged.neoforge.gametest.*;
import static dev.sablelife.testing.OwnershipApiGameTests.*;

@GameTestHolder("sablelife_owner_tests")
@PrefixGameTestTemplate(false)
public final class ChatRuntimeGameTests {
    private static void channel(HeartBlockEntity core) {
        var channel=core.wireless().channel(core.wireless().add());
        channel.set(6,3);
        channel.set(0,1);
    }
    private static VirtualModule sensor(HeartBlockEntity core,String keyword,int mode) {
        var m=core.modules().add("chat_sensor");
        m.edit("chatCall",2,"");
        m.edit("chatLabel",0,"Squad A");
        m.edit("chatAudience",5,"");
        var row=m.chatRules().add();
        row.edit("keyword",0,keyword);
        row.edit("channel",1,"");
        row.edit("cooldown",0,"");
        row.edit("output",mode,"");
        return m;
    }

    @GameTest(template="combat",batch="chat_non_owners")
    public static void nonOwnersFollowCurrentOwner(GameTestHelper h) {
        var c=core(h,46);
        channel(c);
        var m=sensor(c,"hello",1);
        h.assertTrue(VirtualModule.load(m.save()).value("chatAudience")==5
                && m.edit("chatAudience",6,"") && !m.edit("chatAudience",7,"")
                && VirtualModule.load(m.save()).value("chatAudience")==6, "Audience IDs or limits changed");
        var id=UUID.randomUUID();
        var count=new int[1];
        Consumer<ChatSensorTriggeredEvent> listener=e->{
            if (e.creatureId().equals(c.creatureId())) count[0]++;
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,ChatSensorTriggeredEvent.class,listener);
        try {
            player(h,c,new GameProfile(id,"Visitor"),p->{
                c.modules().tick(c);
                String say="Squad A hello";
                ChatControl.chat(p,say);
                h.assertTrue(count[0]==1,"No owner should admit everyone in range");
                var tag=new net.minecraft.nbt.CompoundTag();
                tag.putString("OwnerName","visitor");
                c.relations().load(tag);
                ChatControl.chat(p,say);
                h.assertTrue(count[0]==1,"Legacy owner slipped through");
                tag.putUUID("OwnerUUID",id);
                tag.putString("OwnerName","FormerName");
                c.relations().load(tag);
                ChatControl.chat(p,say);
                h.assertTrue(count[0]==1,"Renamed owner slipped through");
                tag.putUUID("OwnerUUID",UUID.randomUUID());
                c.relations().load(tag);
                ChatControl.chat(p,say);
                h.assertTrue(count[0]==2,"Previous owner still excluded after transfer");
                tag.putString("OwnerUUID","bad");
                c.relations().load(tag);
                ChatControl.chat(p,say);
                h.assertTrue(count[0]==2,"Corrupt identity granted access");
                m.edit("chatAudience",5,"");
                ChatControl.chat(p,say);
                h.assertTrue(count[0]==3,"Legacy All players was narrowed");
            });
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="chat_fast_restart")
    public static void firstToggleAfterRestartTurnsOn(GameTestHelper h) {
        var c=core(h,42);
        channel(c);
        sensor(c,"lights",1);
        var limited=sensor(c,"limited",0);
        limited.chatRules().rows().getFirst().edit("cooldown",20,"");
        player(h,c,new GameProfile(UUID.randomUUID(),"ToggleGuest"),p->{
            c.modules().tick(c);
            ChatControl.chat(p,"Squad A lights");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(0)==15,"Initial toggle missing");
            c.wireless().master(false);
            c.wireless().master(true);
            h.assertTrue(c.wireless().output(0)==0,"Output survived restart");
            ChatControl.chat(p,"Squad A lights");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(0)==15,"First toggle after restart turned off an invisible latch");
            ChatControl.chat(p,"Squad A lights");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(0)==0,"Second toggle did not release");
            ChatControl.chat(p,"Squad A limited");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(0)==15,"Initial limited pulse missing");
            c.wireless().master(false);
            c.wireless().master(true);
            ChatControl.chat(p,"Squad A limited");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(0)==0,"Wireless restart bypassed chat cooldown");
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="chat_switches")
    public static void chatChannels(GameTestHelper h) {
        var c=core(h,43);
        channel(c);
        var a=sensor(c,"toggle",1);
        var b=sensor(c,"toggle",1);
        var row=a.chatRules().rows().getFirst();
        row.edit("match",2,"");
        var events=new HashSet<UUID>();
        Consumer<ChatSensorTriggeredEvent> observe=e->{
            if (c.creatureId().equals(e.creatureId())) events.add(e.eventId());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,ChatSensorTriggeredEvent.class,observe);
        try {
            player(h,c,new GameProfile(UUID.randomUUID(),"SwitchGuest"),p->{
                c.modules().tick(c);
                for (String invalid:List.of("Squad A2 toggle","toggle","SquadA toggle","Squad A","全体，toggle"))
                    ChatControl.chat(p,invalid);
                h.assertTrue(events.isEmpty(),"Bypassed address");
                ChatControl.chat(p,"squad a，TOGGLE");
                c.modules().tick(c);
                h.assertTrue(events.size()==2 && c.wireless().output(0)==15,"Double toggle or match failure");
                ChatControl.chat(p,"Squad A toggle");
                c.modules().tick(c);
                h.assertTrue(c.wireless().output(0)==0,"Toggle did not release");
                b.edit("enabled",0,"");
                row.edit("output",2,"");
                row.edit("cooldown",20,"");
                var off=a.chatRules().add();
                off.edit("keyword",0,"stop");
                off.edit("output",3,"");
                off.edit("channel",1,"");
                c.modules().changed();
                c.modules().tick(c);
                ChatControl.chat(p,"Squad A please toggle");
                ChatControl.chat(p,"Squad A please toggle");
                c.modules().tick(c);
                h.assertTrue(events.size()==5 && c.wireless().output(0)==15,"Cooldown or latch failed");
                c.wireless().programOutputs("another",Map.of(0,7));
                ChatControl.chat(p,"Squad A stop");
                c.modules().tick(c);
                h.assertTrue(c.wireless().output(0)==7,"Stop cleared unrelated signal");
                c.wireless().remove(0);
                h.assertTrue(row.channel()==0 && off.channel()==0,"Deleted channel retained");
            });
        } finally {NeoForge.EVENT_BUS.unregister(observe);}
        h.succeed();
    }

    @GameTest(template="combat",batch="chat_authority")
    public static void identityAndRange(GameTestHelper h) {
        var c=core(h,45);
        channel(c);
        var s=sensor(c,"join",0);
        var row=s.chatRules().rows().getFirst();
        row.edit("channel",0,"");
        var m=c.modules().add("change_owner");
        m.edit("trigger",0,"");
        m.edit("ownerSource",3,"");
        m.edit("ownerCooldown",0,"");
        m.chatRules().bind(s.id(),row.id());
        var id=UUID.randomUUID();
        player(h,c,new GameProfile(id,"Caller"),p->{
            s.edit("chatAudience",1,"");
            s.chatRules().addPlayer("Other",UUID.randomUUID());
            c.modules().tick(c);
            String msg="Squad A join";
            ChatControl.chat(p,msg);
            h.assertTrue(!c.relations().owner().present(),"Unlisted caller");
            var api=new ChatSensorTriggeredEvent(p.level().dimension(),c.creatureId(),s.id(),row.id(),id,0,1,15);
            NeoForge.EVENT_BUS.post(api);
            h.assertTrue(!OwnershipService.tryModule(c,m,p,false,false,0,"chat").success()
                    && !c.relations().owner().present(),"Forged event or direct request");
            s.chatRules().addPlayer("Caller",id);
            var origin=p.position();
            p.setPos(origin.add(60,0,0));
            ChatControl.chat(p,msg);
            h.assertTrue(!c.relations().owner().present(),"Out of sensor range");
            p.setPos(origin);
            s.chatRules().add().edit("keyword",0,"look");
            row.edit("name",0,"renamed");
            s.chatRules().move(row.id(),1);
            var preset=ModulePreset.portable(s.save());
            h.assertTrue(!preset.getCompound("ChatRules").contains("Players"),"Roster leaked to preset");
            ChatControl.chat(p,msg);
            h.assertTrue(c.relations().isOwner(p) && m.ownershipUsed(),"Stable chat binding");
            var saved=VirtualModule.load(m.save());
            h.assertTrue(saved.ownershipUsed() && !ModulePreset.create(saved.save()).ownershipUsed(),"Once state");
            var copy=c.modules().copy(m.id());
            h.assertTrue(copy!=null && !copy.ownershipUsed(),"Module copy reused success");
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="chat_pulse")
    public static void pulseAndBoundary(GameTestHelper h) {
        var c=core(h,46);
        channel(c);
        channel(c);
        var s=sensor(c,"go",0);
        var row=s.chatRules().rows().getFirst();
        row.edit("channel",2,"");
        row.edit("pulse",2,"");
        row.edit("match",1,"");
        row.edit("ignoreCase",0,"");
        s.edit("chatAll",1,"");
        var owner=c.modules().add("change_owner");
        player(h,c,new GameProfile(UUID.randomUUID(),"PulseCaller"),p->{
            c.modules().tick(c);
            ChatControl.chat(p,"Squad A Go");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(1)==0,"Case-sensitive prefix accepted");
            ChatControl.chat(p,"全体，go now");
            for (int i=0;i<3;i++) {
                c.modules().tick(c);
                h.assertTrue(c.wireless().output(1)==(i<2?15:0),"Pulse length "+i);
            }
            c.wireless().remove(0);
            h.assertTrue(row.channel()==1,"Channel not remapped after deletion");
            c.modules().tick(c);
            ChatControl.chat(p,"All go");
            c.modules().tick(c);
            c.modules().tick(c);
            h.assertTrue(!owner.ownershipUsed() && !c.relations().owner().present()
                    && c.wireless().output(0)>0,"An unconfigured ownership module received a live channel");
            c.modules().suspendRuntime();
            ChatControl.chat(p,"All go");
            c.modules().tick(c);
            h.assertTrue(c.wireless().output(0)==0,"Suspended listener retained signal or accepted chat");
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="owner_interact")
    public static void clickAndClear(GameTestHelper h) {
        var c=core(h,47);
        var m=c.modules().add("change_owner");
        m.edit("trigger",0,"");
        m.edit("ownerSource",1,"");
        player(h,c,new GameProfile(UUID.randomUUID(),"Visitor"),p->{
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            c.modules().tick(c);
            var pos=c.getBlockPos().east();
            var hit=new BlockHitResult(pos.getCenter(),Direction.NORTH,pos,false);
            var revoked=new RightClickBlock(p,InteractionHand.MAIN_HAND,pos,hit);
            ChatControl.interact(revoked);
            revoked.setCanceled(true);
            c.modules().tick(c);
            h.assertTrue(!c.relations().owner().present(),"Cancelled click");
            NeoForge.EVENT_BUS.post(new RightClickBlock(p,InteractionHand.MAIN_HAND,pos,hit));
            c.modules().tick(c);
            h.assertTrue(c.relations().isOwner(p),"Missing interaction");
            var release=c.modules().add("change_owner");
            release.edit("ownerReplace",1,"");
            release.edit("ownerAction",1,"");
            release.edit("trigger",0,"");
            c.modules().tick(c);
            h.assertTrue(c.relations().isOwner(p),"Implicit clear");
            channel(c);
            release.edit("trigger",2,"");
            release.edit("channel",1,"");
            c.wireless().programOutputs("test",Map.of(0,15));
            c.modules().tick(c);
            h.assertTrue(!c.relations().owner().present() && release.ownershipUsed(),"Explicit clear");
            var set=c.modules().add("change_owner");
            set.edit("trigger",0,"");
            set.edit("ownerSource",4,"");
            set.edit("ownerPlayer",0,"Visitor");
            c.modules().tick(c);
            h.assertTrue(c.relations().isOwner(p),"Specified player");
        });
        h.succeed();
    }
}
