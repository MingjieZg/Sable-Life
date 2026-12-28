package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.client.HeartDashboardScreen;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class MoveCapacityNetworkCheck {
    private static final BlockPos CORE = new BlockPos(8, 100, 8);
    private static final String ORIGINAL = "Capacity final module";
    private static final String EDITED = "Capacity last module edited";
    private static final int COUNT = Boolean.getBoolean("sablelife.graphLarge") ? HeartModules.LIMIT : 36;
    private static final String GROUP = "Capacity group";

    private static boolean verified(HeartBlockEntity heart) {
        var modules = heart.modules().all();
        if (Boolean.getBoolean("sablelife.soundLabels") && !modules.isEmpty()) {
            var sensor=modules.getFirst();
            int expected=dev.sablelife.module.SoundCategories.MIX | dev.sablelife.module.SoundCategories.PLACE
                    | dev.sablelife.module.SoundCategories.sourceBit(net.minecraft.sounds.SoundSource.BLOCKS);
            if (dev.sablelife.module.SoundCategories.mask(sensor)!=expected
                    || !sensor.text("hearBlocked").equals("mod:machine")
                    || !sensor.text("hearIds").equals("minecraft:block.anvil.land,minecraft:block.anvil.use,minecraft:entity.arrow.hit,minecraft:entity.arrow.shoot,mod:machine")) return false;
        }
        return modules.size() == COUNT && modules.getLast().moveSet().folderColor("Patrol")==1
                && modules.getLast().moveSet().get(0).folder().equals("Patrol")
                && modules.getLast().moveSet().get(4).folder().equals("Patrol")
                && modules.getLast().moveSet().get(63).actions().get(31).duration()==45 && modules.getLast().name().equals(EDITED)
                && modules.stream().allMatch(module -> module.group().equals(GROUP));
    }

    @EventBusSubscriber(modid = "sablelife_tests")
    public static final class Server {
        private static final String MODE = System.getProperty("sablelife.moveCapacityNetworkServer", "");
        private static boolean opened;
        private static int stopAt;

        @SubscribeEvent
        public static void tick(ServerTickEvent.Post event) {
            if (MODE.isEmpty()) return;
            var server = event.getServer();
            var level = server.overworld();
            if (MODE.equals("reload")) {
                if (server.getTickCount() == 100) {
                    if (!(level.getBlockEntity(CORE) instanceof HeartBlockEntity heart) || !verified(heart))
                        throw new IllegalStateException("Modules, group membership or edit missing after restart");
                    System.out.println("MOVE64_RESTART_PASS");
                    server.halt(false);
                }
                return;
            }
            if (stopAt != 0) {
                if (server.getTickCount() >= stopAt) server.halt(false);
                return;
            }
            var players = server.getPlayerList().getPlayers();
            if (players.isEmpty()) return;
            var player = players.getFirst();
            if (!opened) {
                level.setChunkForced(0, 0, true);
                level.setBlockAndUpdate(CORE.west().below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(CORE, SableLife.HEART.get().defaultBlockState());
                var heart = (HeartBlockEntity) level.getBlockEntity(CORE);
                var list = new ListTag();
                for (int i = 1; i <= COUNT; i++) {
                    var module = new VirtualModule(i==1 && Boolean.getBoolean("sablelife.soundLabels")?"sound_sensor":i==1 && Boolean.getBoolean("sablelife.choiceTest")?"linear_movement":i<=COUNT-4?"signal_logic":"move_set");
                    module.edit("name", 0, i == COUNT ? ORIGINAL : "Capacity module " + i);
                    list.add(module.save());
                }
                var data = new CompoundTag();
                data.put("Modules", list);
                heart.modules().load(data);
                var all=heart.modules().all();
                for(int i=COUNT-4;i<COUNT;i++){
                    var table=all.get(i).moveSet();
                    for(int j=0;j<64;j++){
                        if(!table.edit("add",0,"",heart.modules()))throw new AssertionError();
                        for(int k=0;k<32;k++)if(!table.edit("action_add",0,j+"|"+all.get(COUNT==36?k:(j%8)*32+k).id(),heart.modules()))throw new AssertionError();
                    }
                }
                var probe=VirtualModule.load(all.getLast().save()).moveSet();
                if(!probe.edit("folder_create",0,"Batch",heart.modules()))throw new AssertionError();
                for(var invalid:java.util.List.of("1".repeat(63),"1".repeat(65),"1".repeat(63)+"x")){
                    if(probe.edit("folder_batch",1,invalid,heart.modules()))throw new AssertionError("Invalid mask accepted");
                }
                String every="1".repeat(64);
                if(probe.edit("folder_batch",2,every,heart.modules()) || probe.edit("folder_batch",0.5,every,heart.modules())
                        || probe.moves().stream().anyMatch(move->!move.folder().isEmpty())
                        || !probe.edit("folder_batch",1,every,heart.modules())
                        || probe.moves().stream().anyMatch(move->!move.folder().equals("Batch"))
                        || probe.edit("folder_batch",1,every,heart.modules())
                        || !probe.edit("folder_batch",0,every,heart.modules())
                        || probe.moves().stream().anyMatch(move->!move.folder().isEmpty()))throw new AssertionError("Batch membership");
                System.out.println("MOVE64_BATCH_LIMITS_PASS");
                var pages=dev.sablelife.module.ModuleGraphPacket.pages(3,heart.modules().revision(),all,
                        dev.sablelife.module.ModuleConnections.links(all),dev.sablelife.module.ModuleConnections.endpoints(all),ch->false);
                var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),level.registryAccess());
                try{
                    for(var page:pages)dev.sablelife.module.ModuleGraphPacket.CODEC.encode(buffer,page);
                    System.out.println("GRAPH_SERVER modules="+COUNT+" pages="+pages.size()+" bytes="+buffer.readableBytes());
                } finally {buffer.release();}
                dev.sablelife.module.DashboardSelection.set(heart,player.getUUID(),all.getLast().id());
                heart.setChanged();
                player.setGameMode(GameType.CREATIVE);
                player.connection.teleport(CORE.getX() - 0.5, CORE.getY(), CORE.getZ() + 0.5, -90, 0);
                heart.openDashboard(player);
                opened = true;
            }
            if(level.getBlockEntity(CORE) instanceof HeartBlockEntity checked && checked.modules().all().getLast().name().equals(EDITED) && !verified(checked)){
                var set=checked.modules().all().getLast().moveSet();
                throw new AssertionError("Saved state "+set.folderNames()+" "+set.folderColor("Patrol")+" "+set.get(0).folder()+" "+set.get(4).folder()+" "+set.get(63).actions().get(31).duration()+" grouped "+checked.modules().all().stream().filter(m->m.group().equals(GROUP)).count());
            }
            if (level.getBlockEntity(CORE) instanceof HeartBlockEntity heart && verified(heart)
                    && player.containerMenu instanceof HeartDashboardMenu menu
                    && menu.snapshot().getUUID("Selected").equals(heart.modules().all().getLast().id())) {
                System.out.println("MOVE64_NETWORK_SERVER_PASS");
                stopAt = server.getTickCount() + 40;
            }
        }
    }

    @EventBusSubscriber(modid = "sablelife_tests", value = Dist.CLIENT)
    public static final class Client {
        private static final int PORT = Integer.getInteger("sablelife.moveCapacityNetworkPort", 0);
        private static int phase,graphTicks;
        private static EditBox colorInput;
        private static void rapidColors(Minecraft mc){
            colorInput=mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .max(java.util.Comparator.comparingInt(EditBox::getX)).orElseThrow();
            var colors=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b->b.active && b.getWidth()<24 && (b.getMessage().getString().isEmpty() || b.getMessage().getString().equals("✓"))).toList();
            if(colors.size()!=8)throw new AssertionError("Palette size "+colors.size());
            for(int i:new int[]{0,3,6,1,1}){
                colors.get(i).onPress();
                if(!colors.get(i).getMessage().getString().equals("✓") || !colorInput.active || !mc.screen.children().contains(colorInput))
                    throw new AssertionError("Color click rebuilt or dimmed the editor");
            }
        }
        private static void checkColorAck(Minecraft mc){
            if(!mc.screen.children().contains(colorInput) || !colorInput.active)throw new AssertionError("Color sync rebuilt editor");
            colorInput=null;
            System.out.println("FOLDER_COLOR_STABLE_PASS");
        }
        private static int languageSwitches,languageTicks;
        private static int finishTicks;
        private static boolean removed;
        private static Button folderIcon(Minecraft mc){
            return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b->b.visible && b.active && b.getMessage().getString().equals("≡")).findFirst().orElseThrow();
        }
        private static void coreFolders(Minecraft mc){
            if(mc.screen.children().stream().anyMatch(c->c instanceof Button b && b.visible && b.getMessage().getString().equals("≡")))
                throw new AssertionError("duplicate folder button");
            press(mc,"__ellipsis");
            press(mc,"inspector.sablelife.groups");
            folderIcon(mc).onPress();
        }
        private static Button option(Minecraft mc,String key){
            String label=net.minecraft.network.chat.Component.translatable("dashboard.sablelife."+key).getString();
            return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b->b.visible && (b.getMessage().getString().equals(label) ||
                    key.startsWith("hearing.") && b.getMessage().getString().startsWith(label+"  "))).findFirst()
                .orElseThrow(()->new AssertionError("missing "+key+" on "+mc.screen));
        }
        private static void clickOption(Minecraft mc,String key,int button){
            var b=option(mc,key);
            if(!b.active)throw new AssertionError("disabled "+key);
            var screen=mc.screen;
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            screen.mouseClicked(x,y,button);
            if(screen==mc.screen)screen.mouseReleased(x,y,button);
        }
        private static void press(Minecraft mc,String key){
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b->b.getMessage().getString().equals(key.equals("__ellipsis")?"…":net.minecraft.network.chat.Component.translatable(key).getString()))
                .findFirst().orElseThrow().onPress();
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            if (PORT == 0 || phase == 6) return;
            var mc = Minecraft.getInstance();
            if (phase == 0 && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                phase = 1;
                GLFW.glfwHideWindow(mc.getWindow().getWindow());
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(address),
                        new ServerData("Module capacity test", address, ServerData.Type.OTHER), false, null);
                return;
            }
            if(phase>=60 && phase<=67){
                if(mc.getOverlay()!=null || ++graphTicks<20)return;
                graphTicks=0;
                if(phase==60 || phase==62){
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("module-search-"+phase+".png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    String name=net.minecraft.network.chat.Component.translatable("dashboard.sablelife.hearing.events").getString();
                    mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b->b.visible && b.getMessage().getString().startsWith(name)).findFirst().orElseThrow().onPress();
                }else{
                    if(!mc.screen.getClass().getSimpleName().equals("SoundCategoriesScreen"))throw new AssertionError(mc.screen);
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("sound-"+phase+".png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    if(phase==61 || phase==63 || phase==64){
                        if(mc.screen.children().stream().noneMatch(child->child instanceof Button b
                                && b.getMessage().getString().startsWith("[✓] ")))throw new AssertionError("Missing selected sound checkmark");
                    }
                    if(phase==61){
                        option(mc,"hearing.all").onPress();
                        option(mc,"hearing.none").onPress();
                        option(mc,"hearing.all").onPress();
                        mc.screen.onClose();
                        mc.options.languageCode="en_us";
                        mc.getLanguageManager().setSelected("en_us");
                        mc.reloadResourcePacks();
                    }else if(phase==63){
                        option(mc,"hearing.none").onPress();
                        mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b->b.getMessage().getString().contains("Block placement")).findFirst().orElseThrow().onPress();
                        option(mc,"hearing.sources").onPress();
                        option(mc,"hearing.all").onPress();
                        option(mc,"hearing.none").onPress();
                        mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b->b.getMessage().getString().contains("Blocks")).findFirst().orElseThrow().onPress();
                    }else if(phase==64){
                        option(mc,"hearing.allow").onPress();
                    }else if(phase==65){
                        if(option(mc,"hearing.add").active)throw new AssertionError("empty whitelist");
                        var input=mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                        input.setValue("minecraft:block.anvil.land");
                        option(mc,"hearing.add").onPress();
                        var nextInput=mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                        nextInput.setValue("minecraft:block.anvil.use");
                        if(!mc.screen.keyPressed(257,0,0))throw new AssertionError("Enter ignored");
                        var paste=mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                        paste.setValue("minecraft:entity.arrow.hit, minecraft:entity.arrow.shoot, mod:machine,mod:remove");
                        option(mc,"hearing.add").onPress();
                        press(mc,"×");
                        option(mc,"hearing.deny").onPress();
                    }else if(phase==66){
                        var deny=mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                        deny.setValue("mod:machine");
                        option(mc,"hearing.add").onPress();
                        option(mc,"hearing.events").onPress();
                    }else{
                        option(mc,"hearing.sources").onPress();
                        option(mc,"back").onPress();
                    }
                }
                phase++;
                return;
            }
            if(phase>=30 && phase<=33){
                if(mc.getOverlay()!=null || ++graphTicks<8)return;
                graphTicks=0;
                if(phase%2==0){
                    clickOption(mc,"choice_move_fixed",phase==30?1:0);
                    if(!mc.screen.getClass().getSimpleName().equals("VisualEffectPickerScreen"))throw new AssertionError("picker missing "+mc.screen);
                }else{
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("choice-"+phase+".png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    option(mc,"choice_move_target");
                    option(mc,"choice_hear_point");
                    if(phase==31){
                        mc.screen.onClose();
                        mc.options.languageCode="en_us";
                        mc.getLanguageManager().setSelected("en_us");
                        mc.reloadResourcePacks();
                    }else clickOption(mc,"choice_move_world",0);
                }
                phase++;
                return;
            }
            if(phase==39 || phase>=70 && phase<=78){
                if(!mc.screen.getClass().getSimpleName().equals("FolderManagerScreen"))throw new AssertionError("Folder editor closed");
                if(++graphTicks<7)return;
                graphTicks=0;
                var folders=((HeartDashboardMenu)mc.player.containerMenu).snapshot().getList("Folders",10);
                var input=mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                if(!input.active)return;
                if(phase==39 || phase==70){
                    input.setValue(phase==39?"Extra":"Patrol");
                    option(mc,"folder_create").onPress();
                    phase=phase==39?70:71;
                    return;
                }
                if(phase==71 && folders.getCompound(2).getInt("Color")!=1){
                    if(colorInput==null)rapidColors(mc);
                    return;
                }
                if(phase==71)checkColorAck(mc);
                if(phase<=75){
                    int index=switch(phase){case 71,75 -> 2;case 72,74 -> 1;default -> 0;};
                    if(!folders.getCompound(index).getString("Name").equals("Patrol"))throw new AssertionError("Folder order "+folders);
                    if(folders.getCompound(index).getInt("Color")!=1)throw new AssertionError("Wrong folder color");
                    var up=option(mc,"folder_up");
                    var down=option(mc,"folder_down");
                    if(up.active!=(index>0)||down.active!=(index<2))throw new AssertionError("Folder bounds");
                    if(phase==73)try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("folder-reorder.png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    if(phase<75){(phase<73?up:down).onPress();phase++;return;}
                }
                if(phase==75 || phase==76){
                    var del=option(mc,"folder_delete");
                    del.onPress();
                    del.onPress();
                    phase++;
                    return;
                }
                if(folders.size()!=1||!folders.getCompound(0).getString("Name").equals("e"))throw new AssertionError("Folder cleanup");
                press(mc,"dashboard.sablelife.back");
                if(!mc.screen.getClass().getSimpleName().equals("ModuleInspectorScreen")||!folderIcon(mc).visible)
                    throw new AssertionError("Back skipped Groups");
                System.out.println("FOLDER_REORDER_BACK_PASS");
                phase=40;
                return;
            }
            if(phase==40 || phase==41 || phase==42){
                var data=((HeartDashboardMenu)mc.player.containerMenu).snapshot();
                var group=data.getList("Modules",10).getCompound(0).getString("Group");
                if(phase==41 && !group.equals("e") || phase==42 && !group.isEmpty())return;
                if(++graphTicks<5)return;
                graphTicks=0;
                var emptyFolder=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b->b.visible && b.active && b.getMessage().getString().equals("e")).toList();
                if(emptyFolder.size()!=1)throw new AssertionError("Expected one folder e at phase "+phase);
                if(phase==40)emptyFolder.getFirst().onPress();
                else if(phase==41)press(mc,"inspector.sablelife.ungroup");
                else {
                    System.out.println("EMPTY_FOLDER_PASS "+mc.options.languageCode);
                    mc.screen.onClose();
                }
                phase++;
                return;
            }
            if(phase==20 || phase==21){
                if(mc.getOverlay()!=null)return;
                var graph=(dev.sablelife.client.ModuleGraphScreen)mc.screen;
                if(graph.edgeCount()<0)return;
                int expectedEdges=graphTicks>=5 && graphTicks<8?4:(COUNT==36?128:1024);
                if(graph.edgeCount()!=expectedEdges)throw new AssertionError(graph.edgeCount());
                if(++graphTicks==4){
                    graph.mouseScrolled(graph.width/2,graph.height/2,0,1);
                    var box=graph.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                    box.setValue("#"+COUNT);
                    graph.mouseClicked(20,60,2);
                    graph.mouseDragged(32,56,2,12,-4);
                    graph.mouseReleased(32,56,2);
                }
                if(graphTicks==5){
                    var box=graph.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                    box.setValue("#1");
                    press(mc,"inspector.sablelife.graph_related");
                    press(mc,"inspector.sablelife.graph_fit");
                }
                if(graphTicks==8){
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("related-"+phase+".png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    press(mc,"inspector.sablelife.graph_reset");
                    press(mc,"inspector.sablelife.graph_all");
                    if(graph.edgeCount()!=(COUNT==36?128:1024))throw new AssertionError("Missing edges after restore");
                    System.out.println("RELATED_GRAPH_PASS "+phase);
                }
                if(phase==20 && graphTicks==9){
                    var box=graph.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                    box.setValue("#1");
                    double x=graph.width*.5+100*Math.min(1.2,(graph.width-24)/370.0),y=(graph.height+7)*.5;
                    graph.mouseClicked(x,y,0);
                    graph.mouseDragged(x,y+3200,0,0,3200);
                    graph.mouseReleased(x,y+3200,0);
                    box.setValue("#2");
                    box.setValue("#1");
                }
                if(phase==20 && graphTicks==14){
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("graph-long.png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    graph.mouseScrolled(graph.width*.5,(graph.height+7)*.5,0,3);
                }
                if(graphTicks<20)return;
                var names=java.util.List.of("contact","velocity","sound").stream()
                    .map(id -> net.minecraft.network.chat.Component.translatable("dashboard.sablelife.type_"+id+"_sensor").getString()).toList();
                var expected=phase==20 ? java.util.List.of("Contact Sensor","Velocity Sensor","Sound Sensor")
                    : java.util.List.of("接触传感器","速度感应器","声音感应器");
                if(!names.equals(expected))throw new AssertionError(names);
                System.out.println("SENSOR_NAMES_PASS "+phase+" "+names);
                try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                    image.writeToFile(mc.gameDirectory.toPath().resolve("graph-"+phase+".png"));
                } catch(java.io.IOException e){throw new AssertionError(e);}
                System.out.println("GRAPH_CLIENT_PASS "+phase+" edges="+graph.edgeCount());
                graphTicks=0;
                if(phase==21){
                    graph.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                            .findFirst().orElseThrow().setValue("#1");
                    double x=graph.width*.5+100*Math.min(1.2,(graph.width-24)/370.0),y=(graph.height+7)*.5;
                    graph.mouseClicked(x,y,0);
                    graph.mouseReleased(x,y,0);
                    graph.mouseClicked(x,y,0);
                    if(!(mc.screen instanceof HeartDashboardScreen))throw new AssertionError("double click");
                    phase=24;
                    return;
                }
                press(mc,"inspector.sablelife.graph_list");
                if(!(mc.screen instanceof dev.sablelife.client.ModuleInspectorScreen))throw new AssertionError();
                mc.screen.onClose();
                if(phase==20){
                    press(mc,"dashboard.sablelife.choice_move_set_editor");
                    phase=50;
                }else phase=13;
                return;
            }
            if(phase>=50 && phase<=54){
                if(++graphTicks<6)return;
                graphTicks=0;
                var menu=(HeartDashboardMenu)mc.player.containerMenu;
                var data=menu.snapshot().getList("Modules",10).getCompound(COUNT-1);
                var table=VirtualModule.load(data).moveSet();
                if(phase==50){
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("move-arrows.png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    var icon=folderIcon(mc);
                    for(var child:mc.screen.children())if(child instanceof Button arrow && arrow.getY()==icon.getY()+19
                            && (arrow.getMessage().getString().equals("↑") || arrow.getMessage().getString().equals("↓"))){
                        if(arrow.getWidth()!=icon.getWidth() || arrow.getMessage().getString().equals("↓") && arrow.getX()!=icon.getX())
                            throw new AssertionError("Misaligned move arrows");
                    }
                    try{
                        var click=mc.screen.getClass().getDeclaredMethod("clickRow",int.class,boolean.class,boolean.class,boolean.class);
                        click.setAccessible(true);
                        click.invoke(mc.screen,0,false,true,false);
                        click.invoke(mc.screen,2,false,true,false);
                        click.invoke(mc.screen,4,false,false,true);
                    }catch(ReflectiveOperationException e){throw new AssertionError(e);}
                    icon.onPress();
                    mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                        .filter(box->box.getX()>icon.getX())
                        .findFirst().orElseThrow().setValue("Patrol");
                    press(mc,"dashboard.sablelife.folder_create");
                }else if(phase==51){
                    if(removed && table.moves().stream().anyMatch(row->!row.folder().isEmpty()))return;
                    if(!table.folderNames().contains("Patrol"))return;
                    press(mc,"inspector.sablelife.assign");
                }else if(phase==52){
                    if(!table.get(0).folder().equals("Patrol"))return;
                    for(int i=0;i<64;i++)if(table.get(i).folder().equals("Patrol")!=(i==0 || i>=2 && i<=4))
                        throw new AssertionError("Move assignment "+i);
                    if(!removed){
                        try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                            image.writeToFile(mc.gameDirectory.toPath().resolve("move-side.png"));
                        }catch(java.io.IOException e){throw new AssertionError(e);}
                        press(mc,"inspector.sablelife.ungroup");
                        removed=true;
                        phase=51;
                        return;
                    }
                    rapidColors(mc);
                }else if(phase==53){
                    if(table.folderColor("Patrol")!=1)return;
                    if(colorInput!=null)checkColorAck(mc);
                    if(!mc.screen.getClass().getSimpleName().equals("FolderManagerScreen"))throw new AssertionError("Move folder color closed screen");
                    var checked=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b->b.active && b.getMessage().getString().equals("✓")).findFirst();
                    if(checked.isEmpty())return;
                    if(mc.getOverlay()!=null)return;
                    if(!mc.options.languageCode.equals("zh_cn")){
                        mc.options.languageCode="zh_cn";
                        mc.getLanguageManager().setSelected("zh_cn");
                        mc.reloadResourcePacks();
                        return;
                    }
                    try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                        image.writeToFile(mc.gameDirectory.toPath().resolve("move-zh.png"));
                    }catch(java.io.IOException e){throw new AssertionError(e);}
                    System.out.println("MOVE_FOLDER_COLOR_STAY_PASS");
                    press(mc,"dashboard.sablelife.back");
                    var header=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b->b.visible && b.getMessage().getString().contains("Patrol (4)")).findFirst().orElseThrow();
                    header.onPress();
                }else{
                    if(mc.screen.children().stream().noneMatch(c->c instanceof Button b && b.visible && b.getMessage().getString().contains("+ Patrol (4)")))throw new AssertionError("collapse");
                    if(mc.getOverlay()!=null)return;
                    if(!mc.options.languageCode.equals("en_us")){
                        mc.options.languageCode="en_us";
                        mc.getLanguageManager().setSelected("en_us");
                        mc.reloadResourcePacks();
                        return;
                    }
                    System.out.println("MOVE_FOLDER_UI_PASS");
                    mc.screen.onClose();
                    phase=22;
                    return;
                }
                phase++;
                return;
            }
            if(phase>=9 && phase<=12){
                if(mc.getOverlay()!=null)return;
                if(phase==9 || phase==11){
                    phase++;
                    return;
                }
                try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                    image.writeToFile(mc.gameDirectory.toPath().resolve("folder-"+phase+".png"));
                } catch(java.io.IOException e){throw new AssertionError(e);}
                if(phase==10){
                    mc.options.languageCode="zh_cn";
                    mc.getLanguageManager().setSelected("zh_cn");
                    mc.reloadResourcePacks();
                    phase=11;
                }else{
                    phase=23;
                    mc.screen.onClose();
                    if(!mc.screen.getClass().getSimpleName().equals("ModuleInspectorScreen"))throw new AssertionError("Back skipped Groups");
                    mc.screen.onClose();
                }
                return;
            }
            if (!(mc.screen instanceof HeartDashboardScreen dashboard) || mc.player == null
                    || !(mc.player.containerMenu instanceof HeartDashboardMenu menu)) return;
            var snapshot = menu.snapshot();
            var modules = snapshot.getList("Modules", 10);
            if (modules.size() != COUNT || !snapshot.getBoolean("Editable")) return;
            var last = modules.getCompound(modules.size() - 1);
            if(phase==1 && last.contains("Moves")){
                int switches=2*Math.clamp(Integer.getInteger("sablelife.dashboardLanguageRounds",0),0,30);
                if(switches>0){
                    if(mc.getOverlay()!=null || ++languageTicks<12)return;
                    languageTicks=0;
                    String expected=languageSwitches%2==0?"en_us":"zh_cn";
                    if(!mc.getLanguageManager().getSelected().equals(expected) || mc.options.forceUnicodeFont().get())
                        throw new AssertionError("Unexpected language or font");
                    System.out.println("DASHBOARD_LANGUAGE_PASS "+languageSwitches+" "+expected);
                    if(languageSwitches<switches){
                        press(mc,"language_picker.sablelife.button");
                        String label=expected.equals("en_us")?"简体中文":"English";
                        mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                                .filter(b->b.active && b.getMessage().getString().equals(label)).findFirst().orElseThrow().onPress();
                        languageSwitches++;
                        return;
                    }
                }
                if(VirtualModule.load(last).moveSet().get(63).actions().size()!=32)throw new AssertionError();
                PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,snapshot.getInt("Revision"),last.getUUID("Id"),"move_set","action_duration",2.25,"63|31"));
                phase=8;
            }else if(phase==8 && VirtualModule.load(last).moveSet().get(63).actions().get(31).duration()==45){
                press(mc,"__ellipsis");
                press(mc,"inspector.sablelife.graph");
                phase=20;
            }else if(phase==68){
                var sensor=VirtualModule.load(modules.getCompound(0));
                int expected=dev.sablelife.module.SoundCategories.MIX | dev.sablelife.module.SoundCategories.PLACE
                        | dev.sablelife.module.SoundCategories.sourceBit(net.minecraft.sounds.SoundSource.BLOCKS);
                if(dev.sablelife.module.SoundCategories.mask(sensor)!=expected)return;
                if(!sensor.text("hearIds").equals("minecraft:block.anvil.land,minecraft:block.anvil.use,minecraft:entity.arrow.hit,minecraft:entity.arrow.shoot,mod:machine"))throw new AssertionError("lost sound ID");
                String name=net.minecraft.network.chat.Component.translatable("dashboard.sablelife.hearing.combined").getString();
                mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b->b.visible && b.getMessage().getString().startsWith(name)).findFirst().orElseThrow().onPress();
                for(String mode:java.util.List.of("allow","deny")){
                    option(mc,"hearing."+mode).onPress();
                    if(mc.screen.children().stream().filter(c->c instanceof Button b && b.getMessage().getString().equals("×")).count()!=(mode.equals("allow")?5:1))
                        throw new AssertionError("List did not persist "+mode);
                }
                mc.screen.onClose();
                System.out.println("SOUND_CATEGORIES_UI_PASS");
                phase=13;
            }else if(phase==24){
                if(!snapshot.getUUID("Selected").equals(modules.getCompound(0).getUUID("Id")))return;
                boolean properties=dashboard.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                        .anyMatch(box->box.isVisible() && box.getValue().equals("Capacity module 1") && box.getX()>100);
                if(!properties)return;
                System.out.println("GRAPH_PROPERTIES_PASS #"+COUNT+" -> #1");
                phase=Boolean.getBoolean("sablelife.soundLabels")?60:Boolean.getBoolean("sablelife.choiceTest")?30:13;
            }else if(phase==34 || phase==35 || phase==36){
                var first=VirtualModule.load(modules.getCompound(0));
                if(first.value("moveAim")!=2 || ++graphTicks<4)return;
                if(phase==34){
                    option(mc,"choice_move_world");
                    clickOption(mc,"choice_move_teleport",1);
                }else if(phase==35){
                    if(first.value("linearMode")!=1)return;
                    clickOption(mc,"choice_move_travel",0);
                }else{
                    if(first.value("linearMode")!=0)return;
                    System.out.println("CHOICE_TEST_PASS");
                    phase=13;
                    return;
                }
                graphTicks=0;
                phase++;
            }else if(phase==23){
                press(mc,"__ellipsis");
                press(mc,"inspector.sablelife.graph");
                phase=21;
            }else if(phase==22){
                coreFolders(mc);
                if(!mc.screen.getClass().getSimpleName().equals("FolderManagerScreen"))throw new AssertionError(mc.screen);
                phase=9;
            }else if(phase==13){
                coreFolders(mc);
                mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                        .findFirst().orElseThrow().setValue("e");
                press(mc,"dashboard.sablelife.folder_create");
                phase=39;
            }else if(phase==43){
                PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,snapshot.getInt("Revision"),last.getUUID("Id"),"folder","create",0,GROUP));
                phase=7;
            }else if(phase==7 && snapshot.getList("Folders",10).size()==2){
                var ids = modules.stream().map(value -> ((CompoundTag) value).getUUID("Id")).toList();
                PacketDistributor.sendToServer(ModuleNetworking.Action.groupBatch(menu.containerId, snapshot.getInt("Revision"), ids, GROUP));
                phase = 2;
            } else if (phase == 2 && last.getString("Group").equals(GROUP)) {
                var search = dashboard.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                        .filter(EditBox::isVisible).min(java.util.Comparator.comparingInt(EditBox::getX)).orElseThrow();
                search.setValue(ORIGINAL);
                phase = 3;
            } else if (phase == 3) {
                var button = dashboard.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(row -> row.visible && row.active && row.getMessage().getString().contains(ORIGINAL))
                        .findFirst().orElseThrow();
                button.onPress();
                phase = 4;
            } else if (phase == 4 && snapshot.hasUUID("Selected") && last.getUUID("Id").equals(snapshot.getUUID("Selected"))) {
                var name = dashboard.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                        .filter(box -> box.isVisible() && box.getValue().equals(ORIGINAL) && box.getX() > 100)
                        .max(java.util.Comparator.comparingInt(EditBox::getX)).orElse(null);
                if (name == null) return;
                dashboard.setFocused(name);
                name.setFocused(true);
                name.setValue(EDITED);
                dashboard.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                phase = 5;
            } else if (phase == 5 && last.getString("Name").equals(EDITED)) {
                if(++finishTicks<10)return;
                phase = 6;
                System.out.println("MOVE64_NETWORK_CLIENT_PASS");
                mc.stop();
            }
        }
    }
}
