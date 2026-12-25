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
public final class ChatClientCheck {
    private static boolean started,built;
    private static int step=-9,ticks;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("sablelife.chatPreview")) return;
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
            mc.createWorldOpenFlows().createFreshLevel("chat-"+System.currentTimeMillis(),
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
                sensor.edit("chatLabel",0,"Wolf");
                sensor.edit("chatAudience",2,"");
                sensor.chatRules().addPlayer("Archer",null);
                var row=sensor.chatRules().add();
                row.edit("name",0,"Wolf");
                row.edit("keyword",0,"join me");
                var owner=heart.modules().add("change_owner");
                owner.edit("ownerSource",3,"");
                heart.modules().changed();
                heart.openDashboard(player);
            });
            return;
        }
        if (++ticks>1300) throw new AssertionError("Chat UI timeout at step "+step);
        if (step<=0 && !(mc.screen instanceof HeartDashboardScreen)) return;
        if (ticks%12!=0) return;
        var ui=mc.screen;
        if (ui==null) throw new AssertionError("Lost screen at step "+step);
        System.out.println("CHAT_UI_STEP "+step+" "+ui.getClass().getSimpleName());
        switch(step++) {
            // Start at Owner and selected players. Wrap backwards to Non-owners, then restore.
            case -9, -8, -7 -> field((HeartDashboardScreen)ui,"chatAudience",1);
            case -6, -5, -4 -> {
                var data=((HeartDashboardScreen)ui).getMenu().snapshot().getList("Modules",10).getCompound(0);
                if (VirtualModule.load(data).value("chatAudience")!=6) throw new AssertionError("Non-owners not saved");
                find(ui,net.minecraft.network.chat.Component.translatable("dashboard.sablelife.choice_chat_non_owners").getString());
                capture(mc,"non-owners-"+mc.getLanguageManager().getSelected());
                if (step==-5) language(mc,"zh_cn",3);
                if (step==-4) language(mc,"ru_ru",2);
            }
            case -3, -2, -1 -> field((HeartDashboardScreen)ui,"chatAudience",0);
            case 0 -> {
                var data=((HeartDashboardScreen)ui).getMenu().snapshot().getList("Modules",10).getCompound(0);
                if (VirtualModule.load(data).value("chatAudience")!=2) throw new AssertionError("Forward wrap failed");
                if(!mc.getLanguageManager().getSelected().equals("en_us")) language(mc,"en_us",2);
            }
            case 1 -> {
                capture(mc,"sensor-en");
                field((HeartDashboardScreen)ui,"chatRules",0);
            }
            case 2 -> click(ui,find(ui,"+"),0);
            case 3 -> {
                var form=member(ui,"form");
                ((EditBox)member(form,"word")).setValue("stay");
                ((EditBox)member(form,"name")).setValue("Wolf");
                var out=(Button)member(form,"output");
                if(out.active || out.mouseClicked(out.getX()+2,out.getY()+2,1)) throw new AssertionError("Event only output changed");
                var channel=(EditBox)member(form,"channel");
                ui.mouseScrolled(channel.getX()+3,channel.getY()+3,0,1);
                if(!channel.getValue().equals("1") || !out.active) throw new AssertionError("Channel wheel failed");
                click(ui,out,1);
                if ((int)member(form,"mode")!=3 || ((EditBox)member(form,"strength")).active)
                    throw new AssertionError("Reverse wrapping failed");
                click(ui,out,0);
                if ((int)member(form,"mode")!=0) throw new AssertionError("Forward wrapping failed");
                var pulse=(EditBox)member(form,"pulse");
                ui.mouseScrolled(pulse.getX()+3,pulse.getY()+3,0,-1);
                if (!pulse.getValue().equals("0.95")) throw new AssertionError("Pulse wheel "+pulse.getValue());
                pulse.setValue("600.05");
                if (((Button)member(form,"save")).active) throw new AssertionError("Invalid time accepted");
                pulse.setValue("0.95");
            }
            case 4 -> { capture(mc,"form-en"); click(ui,(Button)member(member(ui,"form"),"save"),0); }
            case 5 -> {
                var rows=((VirtualModule)member(ui,"module")).chatRules().rows();
                if(rows.size()!=2 || rows.get(1).pulse()!=19 || !rows.get(1).keyword().equals("stay"))
                    throw new AssertionError("Chat edit did not reach server");
                language(mc,"zh_cn",3);
            }
            case 6 -> { capture(mc,"rules-zh"); click(ui,find(ui,"2. Wolf"),0); }
            case 7 -> { capture(mc,"form-zh"); ui.onClose(); }
            case 8 -> ui.onClose();
            case 9 -> {
                var dash=(HeartDashboardScreen)ui;
                capture(mc,"sensor-zh");
                field(dash,"chatPlayers",0);
            }
            case 10 -> ((EditBox)member(ui,"search")).setValue("SablePilot");
            case 11 -> ui.keyPressed(257,0,0);
            case 12 -> {
                if(((VirtualModule)member(ui,"module")).chatRules().players().size()!=2) throw new AssertionError("Roster add");
                ((EditBox)member(ui,"search")).setValue("");
            }
            case 13 -> {
                capture(mc,"roster-zh");
                var enabled=ui.children().stream().filter(b->b instanceof Button btn && btn.getMessage().getString().startsWith("+  ")).findFirst().orElseThrow();
                click(ui,(Button)enabled,0);
            }
            case 14 -> {
                var list=((VirtualModule)member(ui,"module")).chatRules().players();
                if(list.size()!=3 || !mc.player.getUUID().equals(list.getLast().id())) throw new AssertionError("Online roster identity");
                ui.onClose();
            }
            case 15 -> click(ui,(Button)((List<?>)member((HeartDashboardScreen)ui,"rows")).get(1),0);
            case 16 -> {
                capture(mc,"ownership-zh");
                field((HeartDashboardScreen)ui,"chatBinding",0);
            }
            case 17 -> {
                var sensor=ui.children().stream().filter(b->b instanceof Button btn && btn.getY()==((int)member(ui,"top")+55)).findFirst().orElseThrow();
                click(ui,(Button)sensor,0);
            }
            case 18 -> click(ui,find(ui,"1. Wolf"),0);
            case 19 -> {
                var owner=(VirtualModule)member(ui,"module");
                if(owner.chatRules().ruleId()==null || !((net.minecraft.nbt.CompoundTag)member(ui,"snapshot")).getBoolean("ChatLinked"))
                    throw new AssertionError("Chat binding missing");
                capture(mc,"binding-zh");
                ui.onClose();
            }
            case 20 -> field((HeartDashboardScreen)ui,"ownerAction",0);
            case 21 -> field((HeartDashboardScreen)ui,"ownerFaction",1);
            case 22 -> {
                var active=((HeartDashboardScreen)ui).getMenu().snapshot().getList("Modules",10).getCompound(1);
                if (VirtualModule.load(active).value("ownerFaction")!=1) throw new AssertionError("Clear used inheritance");
                field((HeartDashboardScreen)ui,"ownerFaction",0);
            }
            case 23 -> field((HeartDashboardScreen)ui,"ownerAction",1);
            case 24 -> language(mc,"ru_ru",2);
            case 25 -> { capture(mc,"ownership-ru"); field((HeartDashboardScreen)ui,"chatBinding",0); }
            case 26 -> { capture(mc,"binding-ru"); ui.onClose(); }
            case 27 -> click(ui,(Button)((List<?>)member((HeartDashboardScreen)ui,"rows")).getFirst(),0);
            case 28 -> field((HeartDashboardScreen)ui,"chatRules",0);
            case 29 -> click(ui,find(ui,"1. Wolf"),0);
            case 30 -> {
                capture(mc,"form-ru");
                ui.onClose();
            }
            case 31 -> click(ui,find(ui,"×"),0);
            case 32 -> {
                var rules=((VirtualModule)member(ui,"module")).chatRules().rows();
                if (rules.size()!=1 || !rules.getFirst().keyword().equals("stay")) throw new AssertionError("Rule deletion");
                ui.onClose();
            }
            case 33 -> click(ui,(Button)((List<?>)member((HeartDashboardScreen)ui,"rows")).get(1),0);
            case 34 -> {
                var dash=(HeartDashboardScreen)ui;
                if (dash.getMenu().snapshot().getBoolean("ChatLinked"))
                    throw new AssertionError("Deleted rule still bound");
                String broken=net.minecraft.network.chat.Component.translatable("chatedit.sablelife.broken").getString();
                find(ui,broken);
                capture(mc,"broken-ru");
                var values=((List<?>)member(dash,"fields")).stream().map(EditBox.class::cast).filter(b -> b.visible)
                        .map(EditBox::getValue).toList();
                if (!values.contains("8") || !values.contains("0") || values.contains("0.00"))
                    throw new AssertionError("Radius or channel is fractional "+values);
                field(dash,"chatBinding",0);
            }
            case 35 -> { capture(mc,"broken-picker-ru"); ui.onClose(); }
            case 36 -> field((HeartDashboardScreen)ui,"ownerFaction",1);
            case 37 -> {
                var active=((HeartDashboardScreen)ui).getMenu().snapshot().getList("Modules",10).getCompound(1);
                if (VirtualModule.load(active).value("ownerFaction")!=2) throw new AssertionError("Inheritance unavailable when setting owner");
                capture(mc,"inherit-ru");
                field((HeartDashboardScreen)ui,"ownerAction",0);
            }
            case 38 -> {
                var active=((HeartDashboardScreen)ui).getMenu().snapshot().getList("Modules",10).getCompound(1);
                if (VirtualModule.load(active).value("ownerFaction")!=0) throw new AssertionError("Clear retained inheritance");
                capture(mc,"clear-ru");
                click(ui,(Button)((List<?>)member((HeartDashboardScreen)ui,"rows")).getFirst(),0);
            }
            case 39 -> {
                var fields=(List<?>)member(ui,"fields");
                var buttons=(List<?>)member(ui,"applyButtons");
                var box=fields.stream().map(EditBox.class::cast).filter(b->b.visible && b.getValue().equals("Wolf"))
                        .findFirst().orElseThrow();
                box.setValue("");
                click(ui,(Button)buttons.get(fields.indexOf(box)),0);
            }
            case 40 -> {
                find(ui,net.minecraft.network.chat.Component.translatable("chatedit.sablelife.needs_prefix").getString());
                capture(mc,"empty-prefix-ru");
                System.out.println("CHAT_UI_PASS 3 languages, GUI scales 2/3, authoring, roster, binding and deletion, faction inheritance and clear, numeric units, missing prefix, wheel bounds and disabled controls");
                mc.stop();
            }
            default -> throw new AssertionError("Unknown step");
        }
    }

    private static Object member(Object obj,String name) {
        try {
            var f=obj.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(obj);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static Button find(Screen ui,String prefix) {
        return ui.children().stream().filter(b->b instanceof Button btn && btn.getMessage().getString().startsWith(prefix))
                .map(Button.class::cast).findFirst().orElseThrow(()->new AssertionError("Missing "+prefix));
    }

    private static void click(Screen ui,AbstractWidget button,int mouse) {
        int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
        if(!button.active || !button.visible || !ui.mouseClicked(x,y,mouse))
            throw new AssertionError("Failed click "+button.getMessage().getString());
        ui.mouseReleased(x,y,mouse);
    }

    private static void field(HeartDashboardScreen screen,String key,int mouse) throws Exception {
        var fields=(List<?>)member(screen,"parameters");
        for (int i=0;i<fields.size();i++) if (((ModuleFields.Field)fields.get(i)).key().equals(key)) {
            int slots=(int)member(screen,"parameterSlots");
            int page=(int)member(screen,"parameterPage");
            if (page!=i/slots) {
                var change=HeartDashboardScreen.class.getDeclaredMethod("changeParameterPage",int.class);
                change.setAccessible(true);
                change.invoke(screen,i/slots-page);
            }
            click(screen,(Button)((List<?>)member(screen,"choices")).get(i%slots),mouse);
            return;
        }
        throw new AssertionError("Missing field "+key);
    }

    private static void language(Minecraft mc,String name,int scale) {
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
        mc.getLanguageManager().setSelected(name);
        mc.options.languageCode=name;
        mc.reloadResourcePacks();
    }

    private static void capture(Minecraft mc,String id) throws Exception {
        var screen=mc.screen;
        for (var child:screen.children()) if (child instanceof AbstractWidget w && w.visible) {
            String text=w.getMessage().getString();
            if (text.contains("dashboard.sablelife.") || text.contains("chatedit.sablelife."))
                throw new AssertionError("Missing translation "+text);
            if (w.getX()<0 || w.getY()<0 || w.getX()+w.getWidth()>screen.width || w.getY()+w.getHeight()>screen.height)
                throw new AssertionError("Outside screen "+text);
        }
        var dir=mc.gameDirectory.toPath().resolve("screenshots");
        java.nio.file.Files.createDirectories(dir);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(dir.resolve("chat-"+id+".png")); }
    }
}
