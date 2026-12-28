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
public final class SpriteClientCheck {
    private static boolean started,built;
    private static final boolean POWER_CHECK = Boolean.getBoolean("sablelife.anchorInputPreview");
    private static int step,ticks,example;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("sablelife.spritePreview")) return;
        var mc=Minecraft.getInstance();
        if (!started) {
            if (mc.getOverlay()!=null || mc.screen==null) return;
            started=true;
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            if (Boolean.getBoolean("sablelife.patternShaders")) {
                var iris=Class.forName("net.irisshaders.iris.Iris");
                var config=iris.getMethod("getIrisConfig").invoke(null);
                config.getClass().getMethod("setShaderPackName",String.class).invoke(config,"ComplementaryReimagined_r5.8.1.zip");
                config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,true);
                config.getClass().getMethod("save").invoke(config);
                iris.getMethod("reload").invoke(null);
            }
            mc.options.pauseOnLostFocus=false;
            mc.options.tutorialStep=net.minecraft.client.tutorial.TutorialSteps.NONE;
            if (Boolean.getBoolean("sablelife.heatUncapped")) {
                mc.options.enableVsync().set(false);
                mc.options.framerateLimit().set(260);
            } else mc.options.framerateLimit().set(120);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("sprite-"+System.currentTimeMillis(),
                    new LevelSettings("Sprite authoring",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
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
                // Straight seams make the refracted area visible against an otherwise flat sky.
                for (int x=-6;x<=6;x++) for (int y=79;y<=84;y++)
                    world.setBlockAndUpdate(new BlockPos(x,y,-3),
                        (x%2==0 ? Blocks.DEEPSLATE_TILES : Blocks.IRON_BLOCK).defaultBlockState());
                var p=new BlockPos(0,79,0);
                world.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
                world.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
                world.setBlockAndUpdate(p.west(),Blocks.IRON_BLOCK.defaultBlockState());
                var b=SubLevelAssemblyHelper.assembleBlocks(world,p,List.of(p,p.east(),p.west()),new BoundingBox3i(-1,79,0,1,79,0));
                var heart=(HeartBlockEntity)world.getBlockEntity(b.getPlot().getCenterBlock());
                var m=heart.modules().add("visual_shockwave");
                m.anchors(List.of(ModuleAnchor.create(heart,heart.getBlockPos().east(),Direction.SOUTH)));
                m.edit("shockPattern",10,"");
                m.edit("shockShakeEnabled",0,"");
                m.edit("shockZoomEnabled",0,"");
                m.edit("visualColor",5,"");
                m.edit("spriteSize",.9,"");
                m.edit("spriteAnimation",1,"");
                m.edit("trigger",POWER_CHECK ? 1 : 0,"");
                heart.modules().changed();
                core=heart;
                heart.openDashboard(player);
            });
            return;
        }
        if(step==20 && Boolean.getBoolean("sablelife.heatBenchmark") && benchmark(mc,server)) return;
        if (++ticks>1800) throw new AssertionError("Sprite UI timeout "+step);
        if (step==0 && !(mc.screen instanceof HeartDashboardScreen)) return;
        if (mc.screen instanceof dev.sablelife.client.LanguagePickerScreen) return;
        if (ticks%14!=0) return;
        var ui=mc.screen;
        var dash=ui instanceof HeartDashboardScreen d ? d : null;
        if (POWER_CHECK) {
            if (step == 1) {
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayers().getFirst();
                    if (!MarkingSessions.select(player,core.getBlockPos().west(),Direction.SOUTH))
                        throw new AssertionError("Independent input selection failed");
                });
                step++;
                return;
            }
            if (dash == null) return;
            var input = (Button)member(dash,"powerMark");
            var preview = (Button)member(dash,"powerPreview");
            var trigger = (Button)member(dash,"trigger");
            if (!input.visible || !preview.visible || !preview.active || input.getY()!=trigger.getY()
                    || input.getX()<=trigger.getX()+trigger.getWidth() || preview.getX()<=input.getX()+input.getWidth())
                throw new AssertionError("Power control layout or preview unavailable at "+step);
            switch (step++) {
                case 0 -> {
                    capture(mc,"power-default");
                    click(dash,input,0);
                }
                case 2 -> {
                    if (!module().customPower()) throw new AssertionError("Independent input not saved");
                    capture(mc,"power-custom");
                    language(mc,"zh_cn",3);
                }
                case 3 -> {
                    capture(mc,"power-zh");
                    click(dash,input,1);
                }
                case 4 -> {
                    if (module().customPower()) throw new AssertionError("Right-click did not restore default");
                    capture(mc,"power-reset");
                    language(mc,"ru_ru",2);
                }
                case 5 -> {
                    capture(mc,"power-ru");
                    System.out.println("ANCHOR_INPUT_CLIENT_PASS");
                    mc.stop();
                }
            }
            return;
        }
        if (step==3 && heatVisit==0 && !checkedEnglishHeat) {
            field(dash,"shockPattern",0);
            heatVisit=1;
            return;
        }
        if (heatVisit!=0 && (step==3 || step==10)) {
            switch(heatVisit) {
                case 1 -> selectPattern(ui,11);
                case 2 -> {
                    int i=slot(dash,"heatDepth");
                    var box=(EditBox)((List<?>)member(dash,"fields")).get(i);
                    box.setValue("5.75");
                    click(dash,(Button)((List<?>)member(dash,"applyButtons")).get(i),0);
                }
                case 3 -> {
                    if(module().value("heatDepth")!=5.75) throw new AssertionError("Heat depth edit");
                    slot(dash,"heatWidth");
                    slot(dash,"heatHeight");
                    slot(dash,"heatDepth");
                }
                case 4 -> {
                    capture(mc,step==3?"dimensions-en":"dimensions-zh");
                    field(dash,"shockPattern",0);
                }
                case 5 -> selectPattern(ui,10);
            }
            if (++heatVisit>5)heatVisit=0;
            if(step==3 && heatVisit==0)checkedEnglishHeat=true;
            return;
        }
        if (step==10 && !checkedChinesePicker) {
            if (dash!=null) {
                capture(mc,"xyz-zh");
                field(dash,"shockPattern",0);
                return;
            }
            var options=(Map<?,?>)member(ui,"cells");
            var heat=options.entrySet().stream().filter(e->e.getValue().equals(11)).findFirst().orElseThrow();
            Button button=(Button)heat.getKey();
            if (!button.getMessage().getString().contains("热浪")) throw new AssertionError("Missing Chinese heat label");
            if ((int)member(ui,"previewIndex")!=11) {
                mc.setLastInputType(net.minecraft.client.InputType.KEYBOARD_TAB);
                ui.setFocused(button);
                return;
            }
            capture(mc,"heat-zh");
            heatVisit=1;
            checkedChinesePicker=true;
            return;
        }
        if (step==2 && example<=12) {
            if (example>0) {
                if ((int)member(ui,"previewIndex")!=example-1 || module().value("shockPattern")!=10)
                    throw new AssertionError("Preview focus or selection "+example);
                capture(mc,"effect-"+(example-1));
            }
            if (example<12) {
                var cells=(Map<?,?>)member(ui,"cells");
                int target=example;
                var choice=cells.entrySet().stream().filter(e->e.getValue().equals(target)).findFirst();
                if (choice.isEmpty()) {
                    click(ui,find(ui,example==0?"‹":"›"),0);
                    return;
                }
                mc.setLastInputType(net.minecraft.client.InputType.KEYBOARD_TAB);
                ui.setFocused((Button)choice.get().getKey());
                example++;
                return;
            }
            example++;
        }
        if (step==3 && checkedEnglishHeat && shakeStep<3 && dash!=null) {
            var keys=((List<?>)member(dash,"parameters")).stream().map(f->((ModuleFields.Field)f).key()).toList();
            if (keys.contains("spriteSize") || keys.contains("spriteHeight")) throw new AssertionError("Duplicate sprite dimensions");
            for (String key : List.of("shockShake","shockShakeTime","shockShakeFrequency"))
                if (keys.contains(key)!=(shakeStep==1)) throw new AssertionError("Shake visibility "+key+" at "+shakeStep);
            slot(dash,"shockShakeEnabled");
            if (shakeStep==1 || shakeStep==2) capture(mc,shakeStep==1?"shake-on":"shake-off");
            if (shakeStep++ < 2) {
                field(dash,"shockShakeEnabled",shakeStep==1?0:1);
                return;
            }
        }
        if (step==4 && pickerStep<10) {
            switch(pickerStep++) {
                case 0 -> {
                    var ids=(List<?>)member(ui,"catalog");
                    if (!ids.subList(0,4).equals(dev.sablelife.module.SpriteVisual.BUILTINS)) throw new AssertionError("Built-in order");
                    capture(mc,"builtins");
                    var w=(EditBox)member(ui,"widthInput");
                    var h=(EditBox)member(ui,"heightInput");
                    for (String invalid : List.of("", "0", "8.01", "NaN")) {
                        h.setValue(invalid);
                        if (((Button)member(ui,"apply")).active) throw new AssertionError("Invalid height");
                    }
                    String selected=(String)member(ui,"selected");
                    click(ui,(Button)member(ui,"resetSize"),0);
                    if (!w.getValue().equals("0.4") || !h.getValue().equals("0.4")
                            || !selected.equals(member(ui,"selected")) || !((Button)member(ui,"apply")).active
                            || module().value("spriteSize")!=.9) throw new AssertionError("Reset must only update the preview");
                    h.setValue("0.50");
                    ui.mouseScrolled(h.getX()+3,h.getY()+3,0,-1);
                    w.setValue("0.75");
                    if ((double)member(ui,"spriteHeight")!=.45 || module().value("spriteSize")!=.9)
                        throw new AssertionError("Preview draft");

                }
                case 1 -> {
                    click(ui,(Button)member(ui,"next"),0);
                    click(ui,(Button)member(ui,"previous"),0);
                    var box=(EditBox)member(ui,"search");
                    box.setValue("no_such_id_99999");
                    if (((Button)member(ui,"apply")).active) throw new AssertionError("Empty list selectable");
                    box.setValue("HEART");
                    click(ui,find(ui,"minecraft:heart"),0);
                }
                case 2 -> {
                    capture(mc,"library-en");
                    click(ui,(Button)member(ui,"apply"),0);
                }
                case 3 -> {
                    if (!module().text("spriteId").equals("minecraft:heart")) throw new AssertionError("Vanilla selection");
                    if (module().value("spriteSize")!=.75 || module().value("spriteHeight")!=.45)
                        throw new AssertionError("Library dimensions not committed");
                    browse(dash);
                }
                case 4 -> pack(mc,true,false);
                case 5 -> {
                    ((EditBox)member(ui,"search")).setValue("demo:eye");
                    if ((int)member(ui,"frames")<=1) throw new AssertionError("Missing animated sprite");
                }
                case 6 -> {
                    ((EditBox)member(ui,"widthInput")).setValue("0.9");
                    capture(mc,"library-eye");
                    click(ui,(Button)member(ui,"apply"),0);
                }
                case 7 -> {
                    if (!module().text("spriteId").equals("demo:eye")) throw new AssertionError("Pack selection");
                    pack(mc,false,false);
                }
                case 8 -> {
                    int row=slot(dash,"spriteId");
                    ((EditBox)((List<?>)member(dash,"fields")).get(row)).setValue("minecraft:flame");
                    click(ui,(Button)((List<?>)member(dash,"applyButtons")).get(row),0);
                }
                case 9 -> {
                    if (!module().text("spriteId").equals("minecraft:flame")) throw new AssertionError("Manual edit");
                }
            }
            return;
        }
        if ((step==9 || step==12) && libraryLanguage<step) {
            if (dash!=null) browse(dash);
            else {
                capture(mc,step==9?"library-zh":"library-ru");
                ((EditBox)member(ui,"widthInput")).setValue("3");
                click(ui,(Button)member(ui,"resetSize"),0);
                ui.onClose();
                libraryLanguage=step;
            }
            return;
        }
        if ((step==9 || step==12) && !"demo:eye".equals(module().text("spriteId")))
            throw new AssertionError("Cancel overwrote unavailable texture");
        System.out.println("SPRITE_STEP "+step);
        switch(step++) {
            case 0 -> {if (!mc.getLanguageManager().getSelected().equals("en_us")) language(mc,"en_us",2);}
            case 1 -> field(dash,"shockPattern",0);
            case 2 -> {
                capture(mc,"picker");
                var button=ui.children().stream().filter(b -> b instanceof Button btn && btn.getMessage().getString().contains("Particle Sprite")).findFirst().orElseThrow();
                click(ui,(Button)button,0);
            }
            case 3 -> field(dash,"spriteTexture",1);
            case 4 -> {
                int i=slot(dash,"spriteId");
                var box=(EditBox)((List<?>)member(dash,"fields")).get(i);
                box.setValue("demo:eye");
                click(ui,(Button)((List<?>)member(dash,"applyButtons")).get(i),0);
            }
            case 5 -> {
                if (!module().text("spriteId").equals("demo:eye")) throw new AssertionError("ID edit did not arrive");
                capture(mc,"en");
                field(dash,"spriteTexture",0);
            }
            case 6 -> {
                ((EditBox)member(ui,"search")).setValue("sablelife:light_ring");
                ((EditBox)member(ui,"heightInput")).setValue("0.35");
                click(ui,(Button)member(ui,"apply"),0);
            }
            case 7 -> {
                if (module().value("spriteTexture")!=1) throw new AssertionError("Ring selection");
                int i=slot(dash,"spriteId");
                ((EditBox)((List<?>)member(dash,"fields")).get(i)).setValue("demo:eye");
                click(ui,(Button)((List<?>)member(dash,"applyButtons")).get(i),0);
            }
            case 8 -> {
                if (module().value("spriteHeight")!=.35 || module().value("spriteSize")!=.9)
                    throw new AssertionError("Texture editor did not preserve independent dimensions");
                language(mc,"zh_cn",3);
            }
            case 9 -> {
                if (module().value("spriteSize")!=.9 || module().value("spriteHeight")!=.35)
                    throw new AssertionError("Independent dimensions lost");
                capture(mc,"zh");
                slot(dash,"spriteRoll");
            }
            case 10 -> language(mc,"ru_ru",2);
            case 11 -> slot(dash,"spriteId");
            case 12 -> {
                capture(mc,"ru");
                ui.onClose();
                mc.options.hideGui=true;
                server.execute(()->{
                    if (!ModuleShockwave.preview(server.getPlayerList().getPlayers().getFirst(),core,module()))
                        throw new AssertionError("Preview rejected");
                });
            }
            case 13 -> {checkSheet(false); capture(mc,"missing");pack(mc,true,true);}
            case 14 -> {checkSheet(false);pack(mc,true,false);}
            case 15 -> {
                checkSheet(true);
                server.execute(()->{
                    var heat=core.modules().add("visual_shockwave");
                    heat.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
                    heat.edit("shockPattern",11,"");
                    heat.edit("shockZoomEnabled",0,"");
                    heat.edit("shockShakeEnabled",0,"");
                    heat.edit("trigger",0,"");
                    heat.edit("shockDistortion",.9,"");
                    heat.edit("heatWidth",4,"");
                    heat.edit("heatHeight",2.5,"");
                    heat.edit("heatDepth",.75,"");
                    var ring=core.modules().add("visual_shockwave");
                    ring.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().west(),Direction.SOUTH)));
                    ring.edit("trigger",0,"");
                    ring.edit("shockPattern",10,"");
                    ring.edit("shockZoomEnabled",0,"");
                    ring.edit("shockShakeEnabled",0,"");
                    ring.edit("spriteTexture",1,"");
                    ring.edit("spriteFacing",1,"");
                    ring.edit("spriteZ",.18,"");
                    ring.edit("spriteSize",.7,"");
                    ring.edit("spriteRoll",45,"");
                    ring.edit("spriteOpacity",.85,"");
                    ring.edit("spriteBright",0,"");
                    core.modules().changed();
                    core.tryActivate(server.getPlayerList().getPlayers().getFirst());
                    if (!core.operational()) throw new AssertionError("Activation failed");
                });
            }
            case 16 -> capture(mc,"pack");
            case 17 -> pack(mc,false,false);
            case 18 -> {checkSheet(false); pack(mc,true,false);}
            case 19 -> checkSheet(true);
            case 20 -> {
                if (!core.operational()) throw new AssertionError("Lost core");
                var active=Class.forName("dev.sablelife.client.SpriteVisualClient").getDeclaredField("active");
                active.setAccessible(true);
                if (((Map<?,?>)active.get(null)).values().stream().noneMatch(e ->
                        ((SpriteVisual)member(e,"sprite")).size()==.9F && (float)member(e,"height")==.35F))
                    throw new AssertionError("Live rectangle did not reach the renderer");
                var rendered=Class.forName("dev.sablelife.client.HeatHazeRenderer").getDeclaredField("renderedSheets");
                rendered.setAccessible(true);
                if (rendered.getLong(null)==0) throw new AssertionError("Heat did not draw");
                capture(mc,"restored");
                server.execute(()->{
                    var body=(dev.ryanhcode.sable.sublevel.ServerSubLevel)module().anchors().getFirst().body(core);
                    dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(server.overworld()).getPipeline().teleport(
                            body,new org.joml.Vector3d(body.logicalPose().position()).add(1,0,0),new org.joml.Quaterniond().rotateY(.62));
                });
            }
            case 21 -> {
                capture(mc,"moved");
                server.execute(()->{for(var m:core.modules().all())m.edit("enabled",0,"");core.modules().changed();});
            }
            case 28 -> {
                var f=Class.forName("dev.sablelife.client.SpriteVisualClient").getDeclaredField("active");
                f.setAccessible(true);
                var heat=Class.forName("dev.sablelife.client.HeatHazeRenderer").getDeclaredField("active");
                heat.setAccessible(true);
                if (!((Map<?,?>)heat.get(null)).isEmpty()) throw new AssertionError("Heat remained after close");
                if(!((Map<?,?>)f.get(null)).isEmpty()) throw new AssertionError("Sprite remained after close");
                if (Boolean.getBoolean("sablelife.patternShaders")) {
                    var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    if(!(boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)))
                        throw new AssertionError("Inactive shader");
                }
                System.out.println("SPRITE_CLIENT_PASS");
                mc.stop();
            }
        }
    }

    private static int trial=-1,elapsed;
    private static long lastFrame,draws;
    private static final List<Long> frameNanos=new ArrayList<>();
    private static final int[] sizes={0,32,32,0};
    @SubscribeEvent public static void measure(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if(lastFrame==0)return;
        long now=System.nanoTime();
        frameNanos.add(now-lastFrame);
        lastFrame=now;
    }

    private static boolean benchmark(Minecraft mc,net.minecraft.server.MinecraftServer server) throws Exception {
        if(trial>=sizes.length)return false;
        if(elapsed==0) {
            trial++;
            int size=trial<sizes.length?sizes[trial]:0;
            server.execute(()->{
                var heat=core.modules().all().stream().filter(m->m.value("shockPattern")==11).findFirst().orElseThrow();
                heat.edit("heatWidth",size==0?4:size,"");
                heat.edit("heatHeight",size==0?2.5:size,"");
                heat.edit("heatDepth",size==0?.75:size,"");
                heat.edit("shockDistortion",size==0 && trial<sizes.length?0:.9,"");
                core.modules().changed();
            });
            if(trial>=sizes.length)return false;
        }
        elapsed++;
        if(elapsed==35 && sizes[trial]>0)capture(mc,"volume-"+trial);
        if(elapsed==60 || elapsed==220) {
            var f=Class.forName("dev.sablelife.client.HeatHazeRenderer").getDeclaredField("renderedSheets");
            f.setAccessible(true);
            if(elapsed==60) {
                draws=f.getLong(null);
                frameNanos.clear();
                lastFrame=System.nanoTime();
            } else {
                lastFrame=0;
                long count=f.getLong(null)-draws;
                if ((sizes[trial]>0)!=(count>0)) throw new AssertionError("Unexpected heat draws "+count);
                Collections.sort(frameNanos);
                double mean=frameNanos.stream().mapToLong(Long::longValue).average().orElseThrow()/1e6;
                System.out.printf(Locale.ROOT,"HEAT_PERF trial=%d size=%d resolution=%dx%d frames=%d draws=%d fps=%.2f mean=%.3f p95=%.3f mspt=%.3f%n",
                        trial,sizes[trial],mc.getWindow().getWidth(),mc.getWindow().getHeight(),frameNanos.size(),count,
                        1000/mean,mean,frameNanos.get((int)(frameNanos.size()*.95))/1e6,server.getAverageTickTimeNanos()/1e6);
                elapsed=0;
            }
        }
        return true;
    }

    private static volatile HeartBlockEntity core;
    private static VirtualModule module(){return core.modules().all().getFirst();}
    private static void checkSheet(boolean expected)throws Exception{
        var f=Class.forName("dev.sablelife.client.SpriteTextures").getDeclaredField("cache");
        f.setAccessible(true);
        var cache=(Map<?,?>)f.get(null);
        if (!(cache.get("demo:eye") instanceof Optional<?> sheet) || sheet.isPresent()!=expected
                || !(cache.get(SpriteVisual.DOT) instanceof Optional<?> dot) || dot.isEmpty())
            throw new AssertionError("Pack state "+cache.keySet()+" expected "+expected);
    }
    private static void pack(Minecraft mc,boolean use,boolean broken)throws Exception{
        var source=java.nio.file.Path.of(System.getProperty("sablelife.spriteExample"));
        var folder=mc.gameDirectory.toPath().resolve("resourcepacks/sprite-test");
        for(String k:List.of("pack.mcmeta","assets/demo/textures/sablelife/sprites/eye.png")){
            var out=folder.resolve(k);
            java.nio.file.Files.createDirectories(out.getParent());
            if (broken && k.endsWith(".png")) java.nio.file.Files.writeString(out,"invalid");
            else java.nio.file.Files.copy(source.resolve(k),out,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        var repository=mc.getResourcePackRepository();
        repository.reload();
        if(use) repository.addPack("file/sprite-test");
        else repository.removePack("file/sprite-test");
        mc.reloadResourcePacks();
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

    private static int heatVisit;
    private static boolean checkedChinesePicker,checkedEnglishHeat;
    private static void selectPattern(Screen ui,int id) {
        var cells=(Map<?,?>)member(ui,"cells");
        var cell=cells.entrySet().stream().filter(e->e.getValue().equals(id)).findFirst().orElseThrow();
        click(ui,(Button)cell.getKey(),0);
    }
    private static int pickerStep,libraryLanguage,shakeStep;
    private static void browse(HeartDashboardScreen screen) throws Exception {
        int i=slot(screen,"spriteId");
        click(screen,(Button)((List<?>)member(screen,"choices")).get(i),0);
    }

    private static void field(HeartDashboardScreen screen,String key,int mouse) throws Exception {
        int idx=slot(screen,key);
        click(screen,(Button)((List<?>)member(screen,"choices")).get(idx),mouse);
    }

    private static int slot(HeartDashboardScreen screen,String key) throws Exception {
        var fields=(List<?>)member(screen,"parameters");
        for (int i=0;i<fields.size();i++) if (((ModuleFields.Field)fields.get(i)).key().equals(key)) {
            int slots=(int)member(screen,"parameterSlots");
            int page=(int)member(screen,"parameterPage");
            if (page!=i/slots) {
                var change=HeartDashboardScreen.class.getDeclaredMethod("changeParameterPage",int.class);
                change.setAccessible(true);
                change.invoke(screen,i/slots-page);
            }
            return i%slots;
        }
        throw new AssertionError("Missing field "+key);
    }

    private static void language(Minecraft mc,String name,int scale) {
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
        var picker=new dev.sablelife.client.LanguagePickerScreen(mc.screen);
        mc.setScreen(picker);
        var codes=(List<?>)member(picker,"codes");
        click(picker,(Button)((List<?>)member(picker,"buttons")).get(codes.indexOf(name)),0);
    }

    private static void capture(Minecraft mc,String id) throws Exception {
        var screen=mc.screen;
        if(screen!=null) for (var child:screen.children()) if (child instanceof AbstractWidget w && w.visible) {
            String text=w.getMessage().getString();
            if (text.contains("dashboard.sablelife.") || text.contains("chatedit.sablelife."))
                throw new AssertionError("Missing translation "+text);
            if (w.getX()<0 || w.getY()<0 || w.getX()+w.getWidth()>screen.width || w.getY()+w.getHeight()>screen.height)
                throw new AssertionError("Outside screen "+text);
        }
        var dir=mc.gameDirectory.toPath().resolve("screenshots");
        java.nio.file.Files.createDirectories(dir);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(dir.resolve("sprite-"+id+".png")); }
    }
}
