package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.sablelife.SableLife;
import dev.sablelife.client.CoreRelationsScreen;
import dev.sablelife.client.HeartSettingsScreen;
import dev.sablelife.heart.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.List;
import java.util.UUID;

@EventBusSubscriber(modid = "sablelife_tests", value = Dist.CLIENT)
public final class FactionAssignmentClientCheck {
    private static int step, ticks, wait, languageIndex;
    private static final List<String> LANGUAGES = List.of("en_us", "zh_cn", "ru_ru");
    private static final String CHECK = "sablelife.factionAssignmentCheck";

    private static void open(MinecraftServer server) {
        var level = server.overworld();
        var player = server.getPlayerList().getPlayers().getFirst();
        var pos = new BlockPos(0, -60, 0);
        player.teleportTo(level, 0, -60, 2, 180, 0);
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        var core = (HeartBlockEntity)level.getBlockEntity(pos);
        var guest = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Visitor"));
        var registry = FactionRegistry.get(server);
        registry.createBlueprintFaction(guest, source("PlayerGroup"), "PlayerGroup", false, false, false);
        core.relations().blueprintFaction(source("TestGroup"));
        core.openSettings(player, 0);
    }

    private static BlueprintFaction source(String name) {
        return new BlueprintFaction(UUID.randomUUID(), UUID.randomUUID(), name, true, false, false, false, List.of());
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("relations.sablelife." + key, args).getString();
    }

    private static Button find(String text) {
        for (var widget : Minecraft.getInstance().screen.children())
            if (widget instanceof Button b && b.visible && b.getMessage().getString().contains(text)) return b;
        return null;
    }

    private static void press(String text) {
        var button = find(text);
        if (button == null || !button.active) throw new AssertionError("Missing action " + text + " at step " + step);
        button.onPress();
    }

    private static void check(Minecraft mc) throws Exception {
        if (!(mc.screen instanceof CoreRelationsScreen) || find(tr("bp_open_bound")) != null
                || find(tr("bp_open_pending_named", "TestGroup")) != null || find(tr("create")) == null
                || find(tr("delete")) == null || find(tr("created_by_server")) == null
                || find(tr("created_by", "Visitor")) == null) throw new AssertionError("Incorrect faction header or creator");
        var file = mc.gameDirectory.toPath().resolve("assigned-" + mc.options.languageCode + ".png");
        try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { shot.writeToFile(file); }
        System.out.println("FACTION_UI_PASS " + mc.options.languageCode);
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
                mc.createWorldOpenFlows().createFreshLevel("faction-ui-" + System.currentTimeMillis(),
                        new LevelSettings("Isolated faction test", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                                true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1234, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), mc.screen);
            }
            case 1 -> {
                if (mc.level == null || mc.player == null || mc.screen != null) return;
                var server = mc.getSingleplayerServer();
                server.execute(() -> open(server));
            }
            case 2 -> {
                if (!(mc.screen instanceof HeartSettingsScreen)) return;
                press(tr("title"));
            }
            case 3 -> press(tr("bp_open_pending_named", "TestGroup"));
            case 4 -> press(tr("bp_create"));
            case 5 -> {
                if (find(tr("bp_create_confirm")).getTooltip() == null) throw new AssertionError("Admin hint missing");
                press(tr("bp_create_confirm"));
            }
            case 6 -> {
                var menu = (HeartSettingsMenu)mc.player.containerMenu;
                if (!menu.snapshot().getCompound("BlueprintFactionView").hasUUID("Bound")) return;
                mc.screen.onClose();
            }
            case 7 -> {
                if (mc.screen instanceof dev.sablelife.client.LanguagePickerScreen) return;
                if (!mc.options.languageCode.equals(LANGUAGES.get(languageIndex % LANGUAGES.size())))
                    throw new AssertionError("Language did not change");
                check(mc);
                if (++languageIndex < 3 * LANGUAGES.size()) {
                    String next = LANGUAGES.get(languageIndex % LANGUAGES.size());
                    if (languageIndex < LANGUAGES.size()) {
                        // Exercise a resource reload with the faction screen still visible.
                        mc.getLanguageManager().setSelected(next);
                        mc.options.languageCode = next;
                        mc.reloadResourcePacks();
                    } else {
                        mc.setScreen(new dev.sablelife.client.LanguagePickerScreen(mc.screen));
                        press(mc.getLanguageManager().getLanguages().get(next).name());
                    }
                    wait = 8;
                    return;
                }
                press("TestGroup");
            }
            case 8 -> { press(tr("bp_existing")); press(tr("bp_unbind")); mc.stop(); }
        }
        step++;
        wait = 8;
    }
}
