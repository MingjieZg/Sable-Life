package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.client.HeartDashboardScreen;
import dev.sablelife.client.MobModelClient;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class MobModelClientCheck {
    private static boolean started,built,preview;
    private static volatile HeartBlockEntity core;
    private static volatile boolean edited;
    private static int ticks, page, tab, language, soundCount;
    private static final Set<String> checkedFields = new HashSet<>();
    @SubscribeEvent public static void sound(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        if (Boolean.getBoolean("sablelife.mobModelPreview") && event.getSound()!=null
                && event.getSound().getLocation().toString().equals("minecraft:entity.iron_golem.hurt")) soundCount++;
    }
    private static Map<Integer,net.minecraft.world.entity.LivingEntity> models() throws Exception {
        var result=new HashMap<Integer,net.minecraft.world.entity.LivingEntity>();
        var views=(Map<?,?>)read(MobModelClient.class,null,"views");
        for(var v:views.values()) {
            var row=(net.minecraft.nbt.CompoundTag)read(v.getClass(),v,"data");
            var model=(net.minecraft.world.entity.LivingEntity)read(v.getClass(),v,"model");
            if (model==null || model.level().getEntity(model.getId())!=null)
                throw new AssertionError("Mannequin spawned or missing");
            result.put(row.getInt("Kind"),model);
            if (row.getInt("Kind")==1 && row.getFloat("PilotFraction")!=.6f)
                throw new AssertionError("Expected damaged pilot, got "+row);
        }
        return result;
    }
    private static final String[] languages = {"en_us","zh_cn","ru_ru"};

    private static void selectModel(Minecraft mc, HeartDashboardScreen dashboard, ModuleFields.Field field, int current, int target) {
        var picker = mc.screen;
        if (picker == null || picker == dashboard) throw new AssertionError("Model picker did not open");
        AbstractWidget choice = null;
        for (int id = 0; id < field.choices().size(); id++) {
            String name = Component.translatable("dashboard.sablelife.choice_" + field.choiceKey(id)).getString();
            String label = id == current ? "✓ " + name : name;
            var row = picker.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                    .filter(w -> w.visible && w.active && label.equals(w.getMessage().getString()))
                    .findFirst().orElseThrow(() -> new AssertionError("Missing model choice " + label));
            if (id == target) choice = row;
        }
        if (choice == null) throw new AssertionError("Missing model index " + target);
        int x = choice.getX() + choice.getWidth() / 2, y = choice.getY() + choice.getHeight() / 2;
        if (!picker.mouseClicked(x, y, 0)) throw new AssertionError("Could not select model " + target);
        picker.mouseReleased(x, y, 0);
        if (mc.screen != dashboard) throw new AssertionError("Model picker did not return to properties");
    }

    private static Object read(Class<?> type,Object obj,String field) throws ReflectiveOperationException {
        var f=type.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(obj);
    }
    private static void screenshot(Minecraft mc,String id) throws Exception {
        var dir=mc.gameDirectory.toPath().resolve("screenshots");
        java.nio.file.Files.createDirectories(dir);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(dir.resolve("pilot-"+id+".png"));
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("sablelife.mobModelPreview")) return;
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
            mc.createWorldOpenFlows().createFreshLevel("pilots-"+System.currentTimeMillis(),
                    new LevelSettings("Mob Model check",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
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
                heart.tryActivate(player);
                for (int i=0;i<3;i++) {
                    var m=heart.modules().add(VirtualModule.MOB_MODEL);
                    m.anchors(List.of(ModuleAnchor.create(heart,heart.getBlockPos().offset(i-1,0,0),Direction.UP)));
                    m.edit("modelMob",0,List.of("minecraft:villager","minecraft:cow","minecraft:zombie").get(i));
                    if (i==2) {
                        m.edit("modelScaleX",.85,"");
                        m.edit("modelScaleY",.85,"");
                        m.edit("modelScaleZ",.85,"");
                    }
                    m.edit("modelSeated",i==1?0:1,"");
                    m.edit("modelTrack",1,"");
                    m.edit("facingCreative",1,"");
                    m.edit("pilotBox",1,"");
                    m.edit("displayRotY",i==1?20:0,"");
                }
                heart.modules().changed();
                core=heart;
            });
            return;
        }
        if (++ticks>700) throw new AssertionError("Preview timeout "+mc.screen);
        if (core==null) return;
        if (ticks==60) {
            // Simulate a server with an entity type this client does not have.
            var views=(Map<?,?>)read(MobModelClient.class,null,"views");
            var view=views.values().iterator().next();
            var row=((net.minecraft.nbt.CompoundTag)read(view.getClass(),view,"data")).copy();
            row.putUUID("Id",UUID.randomUUID());
            row.putString("Model","absent:pilot");
            var data=new net.minecraft.nbt.CompoundTag();
            data.put("MobPreview",row);
            var receive=MobModelClient.class.getDeclaredMethod("receive",ItemDisplayPacket.class);
            receive.setAccessible(true);
            receive.invoke(null,new ItemDisplayPacket(core.getBlockPos(),core.creatureId(),data));
        }
        if (ticks==85) {
            var failed=(Set<?>)read(MobModelClient.class,null,"failed");
            if (!failed.equals(Set.of("absent:pilot"))) throw new AssertionError("Failure isolation "+failed);
            var views=(Map<?,?>)read(MobModelClient.class,null,"views");
            if (views.size()!=3) throw new AssertionError("Unexpected model count "+views.size());
            boolean tracking=false, seated=false;
            for (var view:views.values()) {
                var mob=(net.minecraft.world.entity.Mob)read(view.getClass(),view,"model");
                if (mob==null || mc.level.getEntity(mob.getId())!=null) throw new AssertionError("Model missing or spawned");
                tracking |= Math.abs(mob.yHeadRot)>1;
                seated |= mob.isPassenger();
            }
            if (!tracking || !seated) throw new AssertionError("Missing tracking or seat "+tracking+" "+seated);
            screenshot(mc,"world");
            server.execute(()->{
                var list=core.modules().all();
                var pilot=list.get(1);
                list.getFirst().edit("modelRegion",2,"");
                list.getFirst().edit("modelProfession",6,"");
                pilot.edit("modelKind",1,"");
                list.get(2).edit("modelKind",2,"");
                for(var m:list) m.edit("pilotBar",1,"");
                if(!pilot.edit("hitboxSound",0,"minecraft:entity.iron_golem.hurt")) throw new AssertionError("Sound edit failed");
                core.modules().changed();
                var boxes=core.modules().damageBoxes;
                var box=boxes.entities().stream().filter(b->b.moduleId().equals(pilot.id())).findFirst().orElseThrow();
                var source=server.overworld().damageSources().generic();
                box.hurt(source,8);
                box.hurt(source,8);
                boxes.flush(core);
                boxes.flush(core);
            });
        }
        if(ticks==117) {
            var actors=models();
            var villager=((net.minecraft.world.entity.npc.Villager)actors.get(0)).getVillagerData();
            var steve=(net.minecraft.client.player.RemotePlayer)actors.get(1);
            var alex=(net.minecraft.client.player.RemotePlayer)actors.get(2);
            if(villager.getType()!=net.minecraft.world.entity.npc.VillagerType.DESERT
                    || villager.getProfession()!=net.minecraft.world.entity.npc.VillagerProfession.FARMER
                    || !steve.getSkin().texture().getPath().endsWith("/wide/steve.png")
                    || !alex.getSkin().texture().getPath().endsWith("/slim/alex.png")
                    || !alex.isPassenger() || soundCount!=1) throw new AssertionError("Pilot appearance "+villager+" "+steve.getSkin()+" "+alex.getSkin()+" seated="+alex.isPassenger()+" hit sounds="+soundCount);
            screenshot(mc,"players");
            System.out.println("PILOT_VIEWS desert farmer, Steve, seated Alex, 60% pilot HP, one sound passed");
            server.execute(()->{
                var list=core.modules().all();
                list.getFirst().edit("modelKind",3,"");
                list.getFirst().edit("modelSkinName",0,server.getPlayerList().getPlayers().getFirst().getGameProfile().getName());
                list.get(1).edit("modelKind",4,"");
                list.get(1).edit("modelSkinId",0,"sablelife_tests:check");
                list.get(2).edit("modelKind",5,"");
                list.get(2).edit("modelSkinId",0,"absent:missing");
                core.modules().changed();
            });
        }
        // Keep the same live mannequins through a resource-pack reload.
        if(ticks==125) mc.reloadResourcePacks();
        if(ticks==150) {
            var actors=models();
            var named=(net.minecraft.client.player.RemotePlayer)actors.get(3);
            var custom=(net.minecraft.client.player.RemotePlayer)actors.get(4);
            var fallback=(net.minecraft.client.player.RemotePlayer)actors.get(5);
            if (!custom.getSkin().texture().getPath().startsWith("dynamic/pilot/")
                    || !(mc.getTextureManager().getTexture(custom.getSkin().texture())
                            instanceof net.minecraft.client.renderer.texture.DynamicTexture)
                    || !fallback.getSkin().texture().getPath().endsWith("/slim/alex.png")
                    || !named.getSkin().texture().equals(mc.player.getSkin().texture()))
                throw new AssertionError("Skin lookup "+custom.getSkin()+" "+fallback.getSkin()+" "+named.getSkin());
            screenshot(mc,"skins");
            System.out.println("PILOT_SKINS local player, custom 64x64 and missing pack fallback passed after reload");
            server.execute(()->{
                var list=core.modules().all();
                for (var m:list) m.edit("modelKind",0,"");
                var normal=core.modules().add("entity_hitbox");
                normal.anchors(list.getFirst().anchors());
                normal.edit("hitboxSound",0,"minecraft:entity.iron_golem.hurt");
                core.modules().changed();
                var boxes=core.modules().damageBoxes;
                boxes.tick(core);
                var box=boxes.entities().stream().filter(b->b.moduleId().equals(normal.id())).findFirst().orElseThrow();
                box.hurt(server.overworld().damageSources().generic(),1);
                boxes.flush(core);
            });
        }
        if(ticks==177) {
            if (soundCount!=2) throw new AssertionError("Expected entity hit sound, got "+soundCount);
            System.out.println("PILOT_SOUNDS independent regular hitbox audio passed");
            server.execute(()->{
                var player=server.getPlayerList().getPlayers().getFirst();
                core.resetForCreative(player);
                core.openDashboard(player);
            });
        }
        if (preview) {
            var views=(Map<?,?>)read(MobModelClient.class,null,"views");
            for (var view : views.values()) {
                if (read(view.getClass(),view,"model") instanceof net.minecraft.world.entity.monster.Skeleton) {
                    screenshot(mc,"preview");
                    System.out.println("MOB_MODEL_CLIENT_PASS detached models, seat, tracking, live menu edit, three languages, preview");
                    mc.stop();
                    return;
                }
            }
            return;
        }
        if (ticks<188 || !(mc.screen instanceof HeartDashboardScreen ui)) return;
        var menu=ui.getMenu();
        if (ticks==202 || ticks==226) {
            var rows=(List<?>)read(HeartDashboardScreen.class,ui,"parameters");
            if (!((ModuleFields.Field)rows.getFirst()).key().equals("modelKind")) throw new AssertionError("Model mode row");
            String expected=ticks==202 ? "modelMob":"modelSkinId";
            if (rows.stream().noneMatch(row->((ModuleFields.Field)row).key().equals(expected))) throw new AssertionError("Expected "+expected);
            screenshot(mc,ticks==202?"villager-options":"skin-options");
            var button=(AbstractWidget)((List<?>)read(HeartDashboardScreen.class,ui,"choices")).getFirst();
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            int mouse=ticks==202 ? 1 : 0;
            if(!ui.mouseClicked(x,y,mouse)) throw new AssertionError("Model selector click failed");
            ui.mouseReleased(x,y,mouse);
            var field = (ModuleFields.Field) rows.getFirst();
            selectModel(mc, ui, field, ticks==202 ? ModelAppearance.MOB : ModelAppearance.SLIM,
                    ticks==202 ? ModelAppearance.SLIM : ModelAppearance.MOB);
        }
        if (ticks==214) {
            var edit=(net.minecraft.client.gui.components.EditBox)((List<?>)read(HeartDashboardScreen.class,ui,"fields")).get(1);
            if (!edit.visible) throw new AssertionError("Pack skin field missing");
            edit.setValue("sablelife_tests:check");
            var apply=(AbstractWidget)((List<?>)read(HeartDashboardScreen.class,ui,"applyButtons")).get(1);
            int x=apply.getX()+3,y=apply.getY()+3;
            if(!ui.mouseClicked(x,y,0)) throw new AssertionError("Skin apply failed");
            ui.mouseReleased(x,y,0);
        }
        if (ticks==238) {
            var rows=(List<?>)read(HeartDashboardScreen.class,ui,"parameters");
            if (rows.stream().noneMatch(row->((ModuleFields.Field)row).key().equals("modelRegion"))) throw new AssertionError("Mob options did not return");
            System.out.println("PILOT_UI right and left click, all model choices and selection return passed");
            var tag=menu.snapshot();
            var id=tag.getList("Modules",10).getCompound(0).getUUID("Id");
            PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,tag.getInt("Revision"),id,
                    "edit","modelMob",0,"minecraft:skeleton"));
        }
        if (ticks==258) server.execute(()->{
            var model=core.modules().all().getFirst();
            edited=model.text("modelMob").equals("minecraft:skeleton") && model.text("modelSkinId").equals("sablelife_tests:check");
        });
        if (ticks<276 || ticks%12!=0) return;
        if (!edited) throw new AssertionError("Dashboard edit did not reach the server");
        for (var child:ui.children()) if (child instanceof AbstractWidget w && w.visible) {
            if (w.getMessage().getString().contains("dashboard.sablelife.")) throw new AssertionError("Untranslated "+w.getMessage());
            if (w.getX()<0 || w.getY()<0 || w.getX()+w.getWidth()>ui.width || w.getY()+w.getHeight()>ui.height)
                throw new AssertionError("Out of bounds "+w.getMessage());
        }
        var tooltip=new ArrayList<net.minecraft.network.chat.Component>();
        var tool=SableLife.OVERRIDE_TOOL.get();
        tool.appendHoverText(tool.getDefaultInstance(),net.minecraft.world.item.Item.TooltipContext.EMPTY,
                tooltip,net.minecraft.world.item.TooltipFlag.NORMAL);
        if(tooltip.size()<4 || tooltip.stream().anyMatch(line->line.getString().startsWith("tooltip.sablelife.")))
            throw new AssertionError("Override tooltip missing");
        screenshot(mc,languages[language]+"-"+tab+"-"+page);
        int slots=(int)read(HeartDashboardScreen.class,ui,"parameterSlots");
        var fields=(List<?>)read(HeartDashboardScreen.class,ui,"parameters");
        int size=fields.size();
        if (size==0) throw new AssertionError("Empty model tab "+tab);
        for (var row:fields) checkedFields.add(((ModuleFields.Field)row).key());
        var change=HeartDashboardScreen.class.getDeclaredMethod("changeParameterPage",int.class);
        change.setAccessible(true);
        if (++page*slots<size) {change.invoke(ui,1);return;}
        page=0;
        change.invoke(ui,-100);
        var tabs=(List<?>)read(HeartDashboardScreen.class,ui,"visibleTabs");
        var select=HeartDashboardScreen.class.getDeclaredMethod("selectPropertyTab",int.class);
        select.setAccessible(true);
        if (++tab<tabs.size()) {select.invoke(ui,tab);return;}
        if (checkedFields.size()<24) throw new AssertionError("Missing model fields "+checkedFields);
        checkedFields.clear();
        tab=0;
        select.invoke(ui,tab);
        if (++language==languages.length) {
            var tag = menu.snapshot();
            var id = tag.getList("Modules",10).getCompound(0).getUUID("Id");
            PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,tag.getInt("Revision"),id,
                    "preview","",0,""));
            preview=true;
            mc.player.closeContainer();
            return;
        }
        mc.options.guiScale().set(language==1?3:2);
        mc.resizeDisplay();
        mc.getLanguageManager().setSelected(languages[language]);
        mc.options.languageCode=languages[language];
        mc.reloadResourcePacks();
    }
}
