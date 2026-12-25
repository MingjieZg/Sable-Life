package dev.sablelife.testing;

import dev.sablelife.module.*;
import dev.sablelife.client.HeartDashboardScreen;
import dev.sablelife.client.LightSourceClient;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import foundry.veil.api.client.registry.LightTypeRegistry;
import foundry.veil.api.client.render.VeilRenderSystem;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.List;

@EventBusSubscriber(modid = "sablelife_tests", value = Dist.CLIENT)
public final class LightTimerClientCheck {
    private static int step, ticks, wait, languageIndex;
    private static final List<String> LANGUAGES = List.of("en_us", "zh_cn", "ru_ru");
    private static final String CHECK = "sablelife.lightTimerCheck";

    private static HeartBlockEntity core;
    private static VirtualModule lamp, mine;
    private static int mode;
    private static long begin;
    private static boolean red, blue, dark;
    private static int castRed = Integer.MIN_VALUE;

    // Iris uses the depth pass instead of Veil light handles. Sample the ground below the marker.
    private static int redCast(Minecraft mc, String name) throws Exception {
        try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(mc.gameDirectory.toPath().resolve(name+".png"));
            int sum = 0, count = 0;
            for (int x = shot.getWidth()*42/100; x < shot.getWidth()*48/100; x+=2)
                for (int y = shot.getHeight()*65/100; y < shot.getHeight()*73/100; y+=2) {
                    int pixel = shot.getPixelRGBA(x,y);
                    sum += (pixel & 255) - ((pixel >> 8) & 255);
                    count++;
                }
            return sum/count;
        }
    }

    private static void open(MinecraftServer server, boolean sensor) {
        var level = server.overworld();
        var player = server.getPlayerList().getPlayers().getFirst();
        if (core == null) {
            player.teleportTo(level, .5, -60, 4.5, 180, 16);
            level.setDayTime(18000);
            var pos = new BlockPos(0,-60,0);
            level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
            var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), new BoundingBox3i(0,-60,0,0,-60,0));
            core = (HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
            lamp = core.modules().add(VirtualModule.LIGHT_SOURCE);
            lamp.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.SOUTH)));
            lamp.edit("lightColor",0,"");
            lamp.edit("lightBrightness",15,"");
            lamp.edit("lightBlinkPeriod",20,"");
            lamp.edit("lightTimeline",0,"ff0000,10,20;0000ff,10,20");
            mine = core.modules().add(VirtualModule.SENSOR_MINE);
        }
        lamp.edit("lightMode",mode,"");
        core.modules().changed();
        DashboardSelection.set(core,player.getUUID(),(sensor ? mine : lamp).id());
        core.openDashboard(player);
    }

    private static Object field(HeartDashboardScreen screen, String key) throws Exception {
        var field = HeartDashboardScreen.class.getDeclaredField(key);
        field.setAccessible(true);
        return field.get(screen);
    }

    private static Button timer(HeartDashboardScreen screen) throws Exception {
        var fields = ((List<?>)field(screen,"parameters")).stream().map(f -> ((ModuleFields.Field)f).key()).toList();
        int index = fields.indexOf("mineDetonateOnExpiry");
        if (index < 1 || index != fields.indexOf("mineLifetime")+1) throw new AssertionError(fields);
        int slots = (int)field(screen,"parameterSlots");
        var page = HeartDashboardScreen.class.getDeclaredField("parameterPage");
        page.setAccessible(true);
        page.setInt(screen,index/slots);
        var sync = HeartDashboardScreen.class.getDeclaredMethod("sync");
        sync.setAccessible(true);
        sync.invoke(screen);
        var button = (Button)((List<?>)field(screen,"choices")).get(index%slots);
        if (!button.visible || !button.active) throw new AssertionError("Inactive timer");
        return button;
    }

    private static void shot(Minecraft mc, String name) throws Exception {
        try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(mc.gameDirectory.toPath().resolve(name+".png"));
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean(CHECK)) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || wait-- > 0) return;
        if (++ticks > 600) throw new AssertionError("Timeout step " + step + " " + mc.screen);
        switch (step) {
            case 0 -> {
                if (mc.screen == null) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("light-ui-" + System.currentTimeMillis(),
                        new LevelSettings("Isolated light test", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                                true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1234, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), mc.screen);
            }
            case 1 -> {
                if (mc.level == null || mc.player == null || mc.screen != null) return;
                var server = mc.getSingleplayerServer();
                server.execute(() -> open(server,false));
            }
            case 2 -> {
                if (!(mc.screen instanceof HeartDashboardScreen screen)) return;
                var preview = (Button)field(screen,"preview");
                if (!preview.active) return;
                begin = mc.level.getGameTime();
                red = blue = dark = false;
                preview.onPress();
                wait = 1;
                step++;
                return;
            }
            case 3 -> {
                long age = mc.level.getGameTime()-begin;
                if (Boolean.getBoolean("sablelife.lightTimerShader")) {
                    if (age >= 45 && castRed == Integer.MIN_VALUE) castRed = redCast(mc,"during");
                    if (age < 120) return;
                    int after = redCast(mc,"after");
                    if (castRed < after + 5) throw new AssertionError("Missing cast "+castRed+" after "+after);
                    System.out.println("LIGHT_SHADER_PASS red-green="+castRed+" after="+after);
                    mc.stop();
                    return;
                }
                var lights = VeilRenderSystem.renderer().getLightRenderer().getLights(LightTypeRegistry.POINT.get());
                if (lights.size()>1) throw new AssertionError("Duplicated live light");
                if (age < 90) {
                    LightSourceClient.receive(new LightSourceState(mc.level.dimension().location(),lamp.id(),null,
                            new Vec3(.5,-59.5,1.1),begin,15,8,0,0x00ff00,20,true,LightTimeline.DEFAULT));
                    if (lights.isEmpty()) return;
                    var light = lights.iterator().next().getLightData();
                    int rgb = light.getColor().rgb() & 0xffffff;
                    if (light.getBrightness()==0) dark=true;
                    else if ((rgb>>16)>180 && (rgb&255)<95) {
                        if (!red) shot(mc,"red"+mode);
                        red=true;
                    } else if ((rgb&255)>185 && (rgb>>16)<85) {
                        if (!blue) shot(mc,"blue"+mode);
                        blue=true;
                    }
                    return;
                }
                if (age < 115) return;
                if (!red || mode==1 && !dark || mode==2 && !blue || lights.size()!=1
                        || (lights.iterator().next().getLightData().getColor().rgb() & 0xffffff)!=0x00ff00)
                    throw new AssertionError("Preview "+mode+" red="+red+" blue="+blue+" dark="+dark+" lights="+lights.size());
                System.out.println("LIGHT_PREVIEW_PASS mode="+mode);
                LightSourceClient.receive(LightSourceState.stopped(mc.level.dimension().location(),lamp.id()));
                var server = mc.getSingleplayerServer();
                mode++;
                server.execute(() -> open(server,mode>=3));
                if (mode<3) step=1;
            }
            case 4 -> {
                if (!(mc.screen instanceof HeartDashboardScreen screen)) return;
                timer(screen);
            }
            case 5 -> {
                var button = timer((HeartDashboardScreen)mc.screen);
                shot(mc,mc.options.languageCode);
                button.onPress();
            }
            case 6 -> {
                if (mine.value("mineDetonateOnExpiry") != (languageIndex+1)%2) return;
                System.out.println("MINE_TIMER_PASS "+mc.options.languageCode);
                if (++languageIndex == LANGUAGES.size()) {
                    mc.stop();
                    return;
                }
                var next = LANGUAGES.get(languageIndex);
                mc.getLanguageManager().setSelected(next);
                mc.options.languageCode = next;
                mc.reloadResourcePacks();
                step=3;
            }
        }
        step++;
        wait = 8;
    }
}
