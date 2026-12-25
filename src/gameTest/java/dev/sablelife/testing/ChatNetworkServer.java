package dev.sablelife.testing;

import dev.sablelife.api.core.ChatSensorTriggeredEvent;
import dev.sablelife.api.core.OwnerChangedEvent;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleArena;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid="sablelife_tests")
public final class ChatNetworkServer {
    private static HeartBlockEntity core;
    private static int age, tick, messages, matches, changes;
    private static boolean running() {return "chatNetwork".equals(System.getProperty("sablelife.bossServer"));}
    @SubscribeEvent public static void message(ServerChatEvent e) {
        if (running()) messages++;
    }
    @SubscribeEvent public static void matched(ChatSensorTriggeredEvent e) {
        if (running()) matches++;
    }
    @SubscribeEvent public static void changed(OwnerChangedEvent e) {
        if (running()) changes++;
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (!running()) return;
        var server=event.getServer();
        if (++age>5400) throw new AssertionError("Client connection timeout");
        var world=server.overworld();
        var a=server.getPlayerList().getPlayerByName("ChatCheckA");
        var b=server.getPlayerList().getPlayerByName("ChatCheckB");
        if (a==null || b==null) return;
        if (++tick==1) {
            world.setChunkForced(0,0,true);
            core=ReleaseNetworkServer.make(world,new BlockPos(6,99,6),false);
            for (var p:java.util.List.of(a,b)) {
                p.setGameMode(GameType.CREATIVE);
                p.connection.teleport(6,102,6,0,0);
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
            }
        }
        if (tick==70) {
            core=(HeartBlockEntity)world.getBlockEntity(core.getBlockPos());
            var s=core.modules().add("chat_sensor");
            s.edit("chatAudience",1,"");
            s.chatRules().addPlayer(a.getGameProfile().getName(),a.getUUID());
            var join=s.chatRules().add();
            join.edit("keyword",0,"join");
            var o=core.modules().add("change_owner");
            o.edit("trigger",0,"");
            o.edit("ownerSource",3,"");
            o.chatRules().bind(s.id(),join.id());
            var orders=core.modules().add("chat_sensor");
            orders.chatRules().add().edit("keyword",0,"report");
            for (var module:java.util.List.of(s,orders)) {
                module.edit("chatCall",2,"");
                module.edit("chatLabel",0,"Pilot");
            }
            core.modules().changed();
            core.tryActivate(a);
            var center=ModuleArena.corePosition(core);
            for (var p:java.util.List.of(a,b)) {
                p.setGameMode(GameType.SURVIVAL);
                p.connection.teleport(center.x,center.y+2,center.z+(p==a?2:1),0,0);
                if (p.hasPermissions(2)) throw new AssertionError("Test must use ordinary users");
            }
        }
        if (tick==120) b.sendSystemMessage(Component.literal("SL_TEST_JOIN"));
        if (tick==160) {
            if (messages!=1 || matches!=0 || core.relations().owner().present()) throw new AssertionError("Roster rejection "+messages+"/"+matches);
            a.sendSystemMessage(Component.literal("SL_TEST_JOIN"));
        }
        if (tick==200) {
            if (messages!=2 || matches!=1 || changes!=1 || !core.relations().isOwner(a))
                throw new AssertionError("Wrong recipient "+messages+"/"+matches+"/"+changes+" "+core.operational()+" "+ModuleArena.corePosition(core).distanceTo(a.position()));
            b.sendSystemMessage(Component.literal("SL_TEST_ORDER"));
        }
        if (tick==240) {
            if (messages!=3 || matches!=1) throw new AssertionError("Non-owner order accepted");
            a.sendSystemMessage(Component.literal("SL_TEST_ORDER"));
        }
        if (tick==280) {
            if (messages!=4 || matches!=2 || changes!=1 || !core.relations().isOwner(a))
                throw new AssertionError("Lost owner or extra events");
            System.out.println("CHAT_NET_PASS two survival clients, four messages, two matches, one owner");
            server.halt(false);
        }
    }
}
