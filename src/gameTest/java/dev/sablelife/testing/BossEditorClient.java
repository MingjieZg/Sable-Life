package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.client.HeartDashboardScreen;
import dev.sablelife.client.HeartSettingsScreen;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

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
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import dev.sablelife.client.BossAppearanceScreen;
import dev.sablelife.boss.BossDesign;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class BossEditorClient {
    private static boolean started,built;

    private static final List<HeartBlockEntity> hearts=new ArrayList<>();
    private static volatile boolean ready;
    private static int step,language,delay,age;
    private static final java.nio.file.Path pack=java.nio.file.Path.of("resourcepacks","boss-test");
    private static final java.nio.file.Path jade=pack.resolve("assets/copper/textures/sablelife/bossbar/jade.png");
    private static byte[] intact;
    private static java.util.concurrent.CompletableFuture<Void> reload;
    private static void checkPack(Minecraft mc,boolean expected)throws Exception {
        var skin=draft(mc.screen).normal();
        var method=Class.forName("dev.sablelife.client.BossPainter").getDeclaredMethod("available",BossDesign.Skin.class);
        method.setAccessible(true);
        if((boolean)method.invoke(null,skin)!=expected)throw new AssertionError("Texture availability "+expected);
    }
    private static final String[] langs={"en_us","zh_cn","ru_ru"};
    private static void click(Screen screen,Button b,int mouse) throws Exception {
        if(!b.active||!b.visible)throw new AssertionError("Unavailable "+b.getMessage().getString());
        double x=b.getX()+b.getWidth()/2.0,y=b.getY()+b.getHeight()/2.0;
        if(!screen.mouseClicked(x,y,mouse))throw new AssertionError("No click "+b.getMessage());
        screen.mouseReleased(x,y,mouse);
        // Larger choice sets open a picker. Exercise the adjacent option through its real button.
        var picker=Minecraft.getInstance().screen;
        if (picker!=null && picker!=screen && picker.getClass().getSimpleName().equals("VisualEffectPickerScreen")) {
            var options=(java.util.List<?>)read(picker.getClass(),picker,"options");
            int selected=(int)read(picker.getClass(),picker,"selected");
            var next=(net.minecraft.network.chat.Component)options.get(Math.floorMod(selected+(mouse==1?-1:1),options.size()));
            var option=picker.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(candidate->candidate.getMessage().getString().equals(next.getString())).findFirst()
                    .orElseThrow(()->new AssertionError("Missing option "+next));
            click(picker,option,0);
            if (Minecraft.getInstance().screen!=screen) throw new AssertionError("Picker did not return to editor");
        }
    }
    private static Button button(Screen screen,String key)throws Exception {
        return (Button)((Map<?,?>)read(BossAppearanceScreen.class,screen,"controls")).get(key);
    }
    private static void tap(Screen screen,String key)throws Exception {click(screen,button(screen,key),0);}
    private static BossDesign draft(Screen screen)throws Exception{
        return (BossDesign)read(BossAppearanceScreen.class,screen,"draft");
    }
    private static Object read(Class<?> type,Object obj,String field) throws ReflectiveOperationException {
        var f=type.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(obj);
    }
    private static net.minecraft.client.gui.components.EditBox input(Screen screen){
        return screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
            .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow();
    }
    private static void color(Screen screen,String field,int rgb)throws Exception{
        tap(screen,field);
        var picker=Minecraft.getInstance().screen;
        if(!(picker instanceof dev.sablelife.client.ColorPickerScreen))throw new AssertionError("RGB screen");
        var precise=picker.children().stream().filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();
        click(picker,precise,0);
        var boxes=picker.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
            .map(net.minecraft.client.gui.components.EditBox.class::cast).toList();
        for(int i=0;i<3;i++)boxes.get(i).setValue(""+(rgb>>(16-i*8)&255));
        click(picker,(Button)read(picker.getClass(),picker,"confirm"),0);
        if(Minecraft.getInstance().screen!=screen || draft(screen).normal().get(BossDesign.Option.valueOf(field))!=rgb)
            throw new AssertionError("Color picker "+field);
    }
    private static void testPresets(Screen screen)throws Exception {
        var value=draft(screen);
        String key="Test-"+System.currentTimeMillis();
        input(screen).setValue(key);
        tap(screen,"store");
        input(screen).setValue(key+"-2");
        tap(screen,"duplicatePreset");
        input(screen).setValue(key+"-3");
        tap(screen,"rename");
        if(!read(BossAppearanceScreen.class,screen,"preset").equals(key+"-3"))throw new AssertionError("Library rename");
        tap(screen,"animation");tap(screen,"reset");tap(screen,"presets");
        tap(screen,"load");
        if(!value.equals(draft(screen)))throw new AssertionError("Lost phases applying preset");
        tap(screen,"delete");tap(screen,"delete");
        if(!read(BossAppearanceScreen.class,screen,"preset").equals(key))throw new AssertionError("Library selection");
        tap(screen,"delete");tap(screen,"delete");
        if(!value.equals(draft(screen)) || button(screen,"load").active)throw new AssertionError("Applied preset linked");
    }
    @SubscribeEvent
    public static void tooltips(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event){
        if(step!=70 || !(event.getScreen() instanceof BossAppearanceScreen screen))return;
        var mc=Minecraft.getInstance();
        event.getGuiGraphics().renderTooltip(mc.font,SableLife.INSPECTION_TOOL.get().getDefaultInstance(),8,screen.height-78);
        event.getGuiGraphics().renderTooltip(mc.font,SableLife.WILD_ENCOUNTER_TOOL.get().getDefaultInstance(),8,screen.height-32);
    }
    private static void screenshot(Minecraft mc,String id) throws Exception {
        var dir=mc.gameDirectory.toPath().resolve("screenshots");
        java.nio.file.Files.createDirectories(dir);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            if(id.endsWith("-basic") || id.endsWith("-vanilla") || id.endsWith("-minimal") || id.matches(".*-(capsule|box|bevel|diamond|arc)-[01]")) {
                var panel=mc.screen;
                int top=(int)read(BossAppearanceScreen.class,panel,"top");
                double scale=mc.getWindow().getGuiScale();
                int count=0;
                for(int y=(int)((top+26)*scale);y<(top+63)*scale;y++)
                    for(int x=image.getWidth()/2-(int)(120*scale);x<image.getWidth()/2;x++) {
                        int pixel=image.getPixelRGBA(x,y);
                        if((pixel&255)>125 && (pixel>>8&255)<115)count++;
                    }
                if(count<30)throw new AssertionError("No red health fill in "+id+" count="+count);
            }
            image.writeToFile(dir.resolve("boss-"+id+"-"+dev.sablelife.client.LifeUiStyle.density()+".png"));
        }
    }

    // Run only against an isolated copy of a 558 BossEditorClient save.
    @SubscribeEvent public static void upgrade(ClientTickEvent.Post event) {
        if(!"nameUpgrade".equals(System.getProperty("sablelife.bossTest")))return;
        var mc=Minecraft.getInstance();
        if(++age>2000)throw new AssertionError("Legacy boss save timeout "+step);
        if(mc.getOverlay()!=null)return;
        if(step==0 || step==2){
            if(mc.screen==null || step==2 && !(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen))return;
            mc.options.pauseOnLostFocus=false;
            step++;
            delay=100;
            mc.createWorldOpenFlows().openWorld("legacy-boss",()->mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
            return;
        }
        var server=mc.getSingleplayerServer();
        if(server==null || mc.level==null || mc.player==null || mc.screen!=null || --delay>0)return;
        var colors=server.submit(()->{
            var result=new ArrayList<String>();
            for(var heart:dev.sablelife.ownership.LoadedCoreIndex.all(server.overworld())){
                var tag=heart.saveCustomOnly(server.registryAccess());
                var raw=tag.getString(dev.sablelife.boss.BossPresentation.TAG);
                if(raw.isEmpty())continue;
                var bar=BossDesign.decode(raw);
                if(bar.normal().get(BossDesign.Option.nameColor)==0xa2fff4){
                    if(!bar.normal().on(BossDesign.Option.nameMode) || !bar.select(60,100).on(BossDesign.Option.nameMode))
                        throw new AssertionError("Legacy RGB lost");
                    result.add(bar.encode());
                    heart.setChanged();
                }
            }
            Collections.sort(result);
            return result;
        }).join();
        if(colors.size()!=2)throw new AssertionError("Expected two legacy RGB bars, found "+colors.size());
        if(step==1){
            original=colors;
            System.out.println("BOSS_UPGRADE old colors passed");
            step++;
            mc.level.disconnect();
            mc.disconnect(new net.minecraft.client.gui.screens.TitleScreen());
        }else{
            if(!original.equals(colors))throw new AssertionError("Reload changed legacy designs");
            System.out.println("BOSS_UPGRADE save and reload passed");
            mc.stop();
        }
    }
    private static List<String> original;

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        boolean saveState = "saveState".equals(System.getProperty("sablelife.bossTest"));
        if (!saveState && !"ui".equals(System.getProperty("sablelife.bossTest"))) return;
        var mc=Minecraft.getInstance();
        if (!started) {
            if (mc.getOverlay()!=null || mc.screen==null) return;
            started=true;
            mc.options.pauseOnLostFocus=false;
            mc.options.tutorialStep=net.minecraft.client.tutorial.TutorialSteps.NONE;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(120);
            mc.options.renderDistance().set(6);
            mc.options.simulationDistance().set(5);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("boss-ui-"+System.currentTimeMillis(),
                    new LevelSettings("Boss UI",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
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
                long before=System.nanoTime();
                for(int i=0;i<4;i++) {
                    var p=new BlockPos(-6+4*i,79,0);
                    world.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
                    world.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
                    world.setBlockAndUpdate(p.west(),Blocks.IRON_BLOCK.defaultBlockState());
                    var b=SubLevelAssemblyHelper.assembleBlocks(world,p,List.of(p,p.east(),p.west()),
                            new BoundingBox3i(p.getX()-1,79,0,p.getX()+1,79,0));
                    var heart=(HeartBlockEntity)world.getBlockEntity(b.getPlot().getCenterBlock());
                    if(!heart.editCore(player,"bossbar",1,"")) throw new AssertionError("Boss bar unavailable");
                    var tag=net.minecraft.world.item.Items.NAME_TAG.getDefaultInstance();
                    tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("&bSable &6&lLife"));
                    if(!heart.setCreatureName(player,tag))throw new AssertionError("Name rejected");
                    heart.tryActivate(player);
                    hearts.add(heart);
                }
                ready=true;
            });
            return;
        }
        if(reload!=null){if(!reload.isDone())return;reload.join();reload=null;}
        if(++age>2800)throw new AssertionError("Timeout "+step+" "+mc.screen);
        if(!ready || --delay>0)return;
        var player=server.getPlayerList().getPlayers().getFirst();
        var screen=mc.screen;
        String lang=langs[Math.min(2,language)];
        delay=9;
        switch(step){
            case 0 -> {
                if(!mc.getLanguageManager().getSelected().equals(lang)){
                    mc.options.languageCode=lang;
                    mc.getLanguageManager().setSelected(lang);
                    reload=mc.reloadResourcePacks();
                    delay=32;
                    return;
                }
                while(dev.sablelife.client.LifeUiStyle.density()!=new int[]{0,3,1}[language])
                    dev.sablelife.client.LifeUiStyle.cycle(1);
                mc.options.guiScale().set(language==1?3:2);
                mc.resizeDisplay();
                server.execute(()->hearts.get(language).openSettings(player,1));
            }
            case 1 -> {
                if(!(screen instanceof HeartSettingsScreen))return;
                screenshot(mc,lang+"-main");
                click(screen,(Button)read(HeartSettingsScreen.class,screen,"bossAppearance"),0);
            }
            case 2 -> {
                if(!(screen instanceof BossAppearanceScreen))throw new AssertionError("Editor missing");
                if (saveState) {
                    if (button(screen,"save").active) throw new AssertionError("Unchanged draft");
                    tap(screen,"animation");
                    for (int i=0;i<12;i++) {
                        click(screen,button(screen,"nameMode"),i%2);
                        if (button(screen,"save").active != (i%2==0))
                            throw new AssertionError("Apply state immediately after toggle "+i);
                    }
                    tap(screen,"flash");
                    for (int i=0;i<4;i++) {
                        tap(screen,"basic");
                        if (!button(screen,"save").active) throw new AssertionError("Apply blink on basic");
                        tap(screen,"animation");
                        if (!button(screen,"save").active) throw new AssertionError("Apply blink on animation");
                    }
                    tap(screen,"basic");
                    var field=screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                            .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow();
                    String initial=field.getValue();
                    field.setValue("");
                    if (button(screen,"save").active) throw new AssertionError("Invalid input allowed");
                    field.setValue(initial);
                    if (!button(screen,"save").active) throw new AssertionError("Correction did not restore Apply");
                    tap(screen,"save");
                    tap(screen,"animation");
                    if (button(screen,"save").active) throw new AssertionError("Apply during pending save");
                    step=9;
                    break;
                }
                screenshot(mc,lang+"-vanilla");
                click(screen,button(screen,"style"),1);
                if(draft(screen).normal().get(BossDesign.Option.style)!=5)throw new AssertionError("Backward");
            }
            case 3 -> {
                screenshot(mc,lang+"-fallback");
                for(int i=0;i<2;i++)tap(screen,"style");
                if(draft(screen).normal().get(BossDesign.Option.style)!=4)throw new AssertionError("Forward");
            }
            case 4 -> {
                screenshot(mc,lang+"-basic");
                if(button(screen,"vanillaColor").active)throw new AssertionError("Disabled color field active");
                var width=screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                    .map(net.minecraft.client.gui.components.EditBox.class::cast)
                    .filter(box->box.getValue().equals("182")).findFirst().orElseThrow();
                width.setValue("360");
                screen.mouseScrolled(width.getX()+1,width.getY()+1,0,1);
                if(!width.getValue().equals("360"))throw new AssertionError("Wheel upper bound");
                width.setValue("182");
                screen.mouseScrolled(width.getX()+1,width.getY()+1,0,-1);
                if(!width.getValue().equals("181"))throw new AssertionError("Wheel step");
                width.setValue("182");
                color(screen,"health",0xe03232);
                color(screen,"background",0x342231);
                color(screen,"frame",0xfff9ef);
                tap(screen,"animation");
                if(draft(screen).normal().on(BossDesign.Option.nameMode))throw new AssertionError("Default mode");
                step=69;
            }
            case 70 -> {
                screenshot(mc,lang+"-follow");
                click(screen,button(screen,"nameMode"),1);
                tap(screen,"nameMode");
                if(draft(screen).normal().on(BossDesign.Option.nameMode))throw new AssertionError("Name mode wrap");
                tap(screen,"nameMode");
                color(screen,"nameColor",0xa2fff4);
                step=4;
                color(screen,"trailColor",0xffbd54);
                tap(screen,"flash");
                tap(screen,"trail");tap(screen,"display");tap(screen,"display");tap(screen,"smooth");
                tap(screen,"hit");
            }
            case 5 -> {
                screenshot(mc,lang+"-animation");
                tap(screen,"layers");
            }
            case 6 -> {
                screenshot(mc,lang+"-layers");
                tap(screen,"browse");
                step=60;
            }
            case 61 -> {
                screenshot(mc,lang+"-picker");
                screen.onClose();
            }
            case 62 -> {
                step=6;
                click(screen,button(screen,"layer"),1);
                input(screen).setValue("bad:../path");
                tap(screen,"refresh");
                if(!draft(screen).normal().layers().isEmpty())throw new AssertionError("Bad path accepted");
                input(screen).setValue("example:test");tap(screen,"refresh");
                if(!draft(screen).normal().layers().containsKey("icon"))throw new AssertionError("Layer previous");
                tap(screen,"removeLayer");
                tap(screen,"layer");
                tap(screen,"phases");tap(screen,"add");
            }
            case 7 -> {
                screenshot(mc,lang+"-phase");
                tap(screen,"copy");
                if(draft(screen).phases().size()!=1)throw new AssertionError("Duplicate threshold");
                input(screen).setValue("24");tap(screen,"copy");
                input(screen).setValue("25");tap(screen,"move");
                if(draft(screen).phases().size()!=2 || draft(screen).phases().getFirst().at()!=25)
                    throw new AssertionError("Phase threshold");
                tap(screen,"deletePhase");tap(screen,"phase60");
                tap(screen,"animation");
                click(screen,button(screen,"nameMode"),1);
                tap(screen,"basic");
                if(draft(screen).select(60,100).get(BossDesign.Option.style)!=4)throw new AssertionError("Minimal");
            }
            case 8 -> {
                screenshot(mc,lang+"-minimal");
                tap(screen,"style");
                step=49;
            }
            case 50,51,52,53,54,55,56,57,58,59 -> {
                var skin=draft(screen).select(60,100);
                int shape=BossDesign.CAPSULE+(step-50)/2;
                if(skin.get(BossDesign.Option.style)!=shape || skin.get(BossDesign.Option.edge)!=step%2)
                    throw new AssertionError("Shape or edge cycle "+step);
                screenshot(mc,lang+"-"+BossDesign.STYLES.get(shape)+"-"+step%2);
                if(step%2==0) click(screen,button(screen,"edge"),1);
                else if(step<59){
                    tap(screen,"edge");
                    tap(screen,"style");
                } else {
                    for(int i=0;i<new int[]{4,2,0}[language];i++) click(screen,button(screen,"style"),1);
                    tap(screen,"layers");
                    var picker=button(screen,"layer");
                    if(picker.active || picker.mouseClicked(picker.getX()+1,picker.getY()+1,1))
                        throw new AssertionError("Geometric layers must stay on icon");
                    tap(screen,"presets");
                    step=8;
                }
            }
            case 9 -> {
                screenshot(mc,lang+"-presets");
                testPresets(screen);
                tap(screen,"animation");
                step=29;
            }
            case 30 -> {
                tap(screen,"save");step=9;
            }
            case 10 -> {
                if(!draft(screen).equals(read(BossAppearanceScreen.class,screen,"saved")))return;
                tap(screen,"back");
            }
            case 11 -> {
                if(!(screen instanceof HeartSettingsScreen) || (int)read(HeartSettingsScreen.class,screen,"page")!=1)
                    throw new AssertionError("Return page");
                mc.player.closeContainer();
            }
            case 12 -> {
                screenshot(mc,lang+"-live");
                var views=(Map<?,?>)read(dev.sablelife.client.BossOverlayClient.class,null,"VIEWS");
                if (saveState) {
                    System.out.println("BOSS_APPLY "+lang+" passed");
                    if (++language<langs.length) step=-1;
                    else mc.stop();
                    break;
                }
                if(views.size()!=language+1)throw new AssertionError("Overlay count "+views.size());
                System.out.println("BOSS_EDITOR "+lang+" passed. Custom bars "+views.size());
                if(++language<langs.length)step=-1;
                else server.execute(()->{for(var heart:hearts)heart.health().hurt(heart.health().maximum()*.6F);});
            }
            case 13 -> {
                screenshot(mc,"live-low");
                server.execute(()->{for(var heart:hearts)heart.health().heal(heart.health().maximum());});
            }
            case 14 -> {
                screenshot(mc,"live-healed");
                server.execute(()->{for(var heart:hearts)heart.editCore(player,"bossbar",0,"");});
            }
            case 15 -> {
                if(!((Map<?,?>)read(dev.sablelife.client.BossOverlayClient.class,null,"VIEWS")).isEmpty())
                    throw new AssertionError("Stale view");
                System.out.println("BOSS_EDITOR cleanup passed");
                server.execute(()->hearts.getFirst().openSettings(player,1));
            }
            case 16 -> {
                if(!(screen instanceof HeartSettingsScreen))return;
                click(screen,(Button)read(HeartSettingsScreen.class,screen,"bossAppearance"),0);
                var f=BossAppearanceScreen.class.getDeclaredField("draft"); f.setAccessible(true);
                f.set(mc.screen,BossDesign.decode(java.nio.file.Files.readString(java.nio.file.Path.of("copper.json"))));
                tap(mc.screen,"basic");
                var repo=mc.getResourcePackRepository();
                if(repo.getSelectedIds().contains("file/boss-test")) {
                    repo.removePack("file/boss-test");
                    reload=mc.reloadResourcePacks();
                }
            }
            case 17 -> {
                checkPack(mc,false);
                screenshot(mc,"absent");
                var repo=mc.getResourcePackRepository();
                var extra=pack.resolveSibling("boss-extra");
                var blue=extra.resolve("assets/other/textures/sablelife/bossbar/blue.png");
                var theme=pack.resolve("assets/copper/sablelife/bossbars/demo.json");
                java.nio.file.Files.createDirectories(blue.getParent());
                java.nio.file.Files.createDirectories(theme.getParent());
                java.nio.file.Files.copy(pack.resolve("pack.mcmeta"),extra.resolve("pack.mcmeta"),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                java.nio.file.Files.copy(jade,blue,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                java.nio.file.Files.copy(java.nio.file.Path.of("copper.json"),theme,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                repo.reload();
                if(!repo.addPack("file/boss-extra"))throw new AssertionError("Extra pack not found");
                if(!repo.addPack("file/boss-test")) throw new AssertionError("Test pack not found");
                reload=mc.reloadResourcePacks();
            }
            case 18 -> {
                checkPack(mc,true);
                screenshot(mc,"copper");
                tap(screen,"restore");
                if(draft(screen).custom())throw new AssertionError("Restore");
                tap(screen,"layers");
                tap(screen,"browse");
                input(mc.screen).setValue("other:blue");
                step=62;
            }
            case 63 -> {
                screenshot(mc,"extra-texture");
                click(screen,(Button)read(screen.getClass(),screen,"apply"),0);
                if(draft(mc.screen).normal().layers().values().stream().noneMatch(l->l.id().equals("other:blue")))
                    throw new AssertionError("Extra pack texture");
                tap(mc.screen,"themes");
                input(mc.screen).setValue("copper:demo");
            }
            case 64 -> {
                screenshot(mc,"pack-theme");
                click(screen,(Button)read(screen.getClass(),screen,"apply"),0);
                checkPack(mc,true);
                System.out.println("BOSS_PICKER restore, search, second pack and theme passed");
                step=18;
                intact=java.nio.file.Files.readAllBytes(jade);
                java.nio.file.Files.write(jade,new byte[]{0,1,2});
                reload=mc.reloadResourcePacks();
            }
            case 19 -> {
                checkPack(mc,false);
                screenshot(mc,"corrupt");
                try(var huge=new com.mojang.blaze3d.platform.NativeImage(513,2,false)){
                    huge.writeToFile(jade);
                }
                step=39;reload=mc.reloadResourcePacks();
            }
            case 40 -> {
                checkPack(mc,false);
                java.nio.file.Files.write(jade,intact);
                step=19;reload=mc.reloadResourcePacks();
                System.out.println("BOSS_PACK oversize rejected");
            }
            case 20 -> {
                checkPack(mc,true);
                screenshot(mc,"restored");
                System.out.println("BOSS_PACK missing, present, corrupt, restored passed");
                tap(screen,"save");
            }
            case 21 -> {
                if(!draft(screen).equals(read(BossAppearanceScreen.class,screen,"saved")))return;
                tap(screen,"back");
                mc.player.closeContainer();
                server.execute(()->hearts.getFirst().editCore(player,"bossbar",1,""));
            }
            case 22 -> {
                screenshot(mc,"copper-live");
                mc.stop();
            }
        }
        step++;
    }
}
