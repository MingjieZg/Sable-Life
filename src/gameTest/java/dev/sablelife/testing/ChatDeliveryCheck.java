package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.client.HeartDashboardScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class ChatDeliveryCheck {
    private static boolean started,built;
    private static int ticks;
    private static volatile int matched,cancelled;
    private static volatile boolean joined;
    @SubscribeEvent public static void cancelled(net.neoforged.neoforge.event.ServerChatEvent event) {
        if (Boolean.getBoolean("sablelife.chatDelivery") && event.getRawText().equals("Pilot cancel")) {
            cancelled++;
            event.setCanceled(true);
        }
    }
    @SubscribeEvent public static void matched(dev.sablelife.api.core.ChatSensorTriggeredEvent event) {
        if (Boolean.getBoolean("sablelife.chatDelivery")) matched++;
    }
    @SubscribeEvent public static void joined(dev.sablelife.api.core.OwnerChangedEvent event) {
        if (Boolean.getBoolean("sablelife.chatDelivery")) joined=true;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("sablelife.chatDelivery")) return;
        var mc=Minecraft.getInstance();
        if (!started) {
            if (mc.getOverlay()!=null || mc.screen==null) return;
            started=true;
            mc.options.pauseOnLostFocus=false;
            mc.options.tutorialStep=net.minecraft.client.tutorial.TutorialSteps.NONE;
            mc.options.framerateLimit().set(120);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("delivery-"+System.currentTimeMillis(),
                    new LevelSettings("Chat authoring",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1234,false,false),access->access.registryOrThrow(Registries.WORLD_PRESET)
                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
            return;
        }
        var server=mc.getSingleplayerServer();
        if (mc.level==null || mc.player==null || server==null || mc.getOverlay()!=null) return;
        if (!built) {
            built=true;
            server.execute(()->{
                var world=server.overworld();
                var player=server.getPlayerList().getPlayers().getFirst();
                player.getAbilities().flying=true;
                player.onUpdateAbilities();
                player.teleportTo(world,.5,79.5,5,180,4);
                for (int x=-8;x<=8;x++) for (int z=-6;z<=8;z++)
                    world.setBlockAndUpdate(new BlockPos(x,78,z),Blocks.SMOOTH_STONE.defaultBlockState());
                var p=new BlockPos(0,79,0);
                world.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
                world.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
                world.setBlockAndUpdate(p.west(),Blocks.IRON_BLOCK.defaultBlockState());
                var b=SubLevelAssemblyHelper.assembleBlocks(world,p,List.of(p,p.east(),p.west()),new BoundingBox3i(-1,79,0,1,79,0));
                var heart=(HeartBlockEntity)world.getBlockEntity(b.getPlot().getCenterBlock());
                var sensor=heart.modules().add("chat_sensor");
                sensor.edit("chatCall",2,"");
                sensor.edit("chatLabel",0,"Pilot");
                sensor.edit("chatAudience",5,"");
                var reject=sensor.chatRules().add();
                reject.edit("keyword",0,"cancel");
                var row=sensor.chatRules().add();
                row.edit("keyword",0,"join");
                var owner=heart.modules().add("change_owner");
                owner.edit("trigger",0,"");
                owner.edit("ownerSource",3,"");
                owner.chatRules().bind(sensor.id(),row.id());
                heart.modules().changed();
                heart.tryActivate(player);
            });
            return;
        }
        var net=mc.getConnection();
        switch (++ticks) {
            case 45 -> net.sendChat("Pilot cancel");
            case 56 -> net.sendCommand("say Pilot join");
            case 70 -> net.sendChat("Pilot2 join");
            case 88 -> {
                if (matched!=0 || joined || cancelled!=1)
                    throw new AssertionError("Chat filter failed "+matched+"/"+cancelled+"/"+joined);
                net.sendChat("Pilot，join");
            }
            case 135 -> {
                if (!joined || matched!=1)
                    throw new AssertionError("Chat delivery failed "+matched+"/"+joined);
                System.out.println("CHAT_DELIVERY_PASS cancelled, command, prefix, real chat, ownership");
                mc.stop();
            }
        }
    }
}
