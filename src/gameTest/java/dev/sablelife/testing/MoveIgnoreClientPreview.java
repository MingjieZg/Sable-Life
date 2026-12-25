package dev.sablelife.testing;

import java.util.*;
import dev.sablelife.client.*;
import dev.sablelife.module.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Exercises the real selector, timing and condition screens with a local menu snapshot. */
@EventBusSubscriber(modid = "sablelife_tests", value = Dist.CLIENT)
public final class MoveIgnoreClientPreview {
    private static final boolean CONTROL = Boolean.getBoolean("sablelife.moveIgnoreRedstone");
    private static final String[] GATES = {"move_auto_ignore","move_require","move_ignore","move_absent"};
    private static final String[] MODES = {"move_all_checks", "move_no_checks", "move_reactions"};
    private static final String[] PAGES = {"selector", "timing", "phaseUpper", "dispatchTargetGate", "ground_tools", "obstacle_tools"};
    private static Screen panel;
    private static int ticks, index;
    private static java.util.concurrent.CompletableFuture<Void> reload;

    private static final class Host extends Screen {
        Host() { super(Component.empty()); }
        @Override protected void init() { panel.init(minecraft, width, height); }
        @Override public void render(GuiGraphics graphics, int x, int y, float partial) {
            panel.render(graphics, -100, -100, partial);
        }
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        var f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static int mode() { return index / PAGES.length % MODES.length; }
    private static String page() { return PAGES[index % PAGES.length]; }
    private static int group() { return index / (PAGES.length * MODES.length) % GATES.length; }
    private static boolean secondPass() { return index >= PAGES.length * MODES.length * GATES.length; }

    private static void build(Minecraft mc) throws ReflectiveOperationException {
        mc.options.guiScale().set(group() + 1);
        mc.resizeDisplay();
        if (LifeUiStyle.density() != group()) LifeUiStyle.cycle(group() - LifeUiStyle.density());
        var modules = new HeartModules();
        var table = modules.add("move_set");
        var output = modules.add("wireless_redstone");
        var set = table.moveSet();
        set.edit("add", 0, "", modules);
        set.edit("action_add", 0, "0|" + output.id(), modules);
        for (var key : List.of("selection_mode", "dispatchObstacle", "dispatchDamage", "dispatchDamageScope",
                "dispatchTargetGate", "lineOfSight", "dispatchInterrupt")) {
            if (!set.edit(key, 1, "0", modules)) throw new AssertionError(key);
        }
        set.edit("dispatchMotion", 6, "0", modules);
        if (page().equals("dispatchTargetGate")) {
            for (var key : List.of("dispatchTargetGate","dispatchMotion","dispatchObstacle","dispatchDamage"))
                set.edit(key,0,"0",modules);
        } else if (mode()==0) set.edit("dispatchTargetGate",group(),"0",modules);
        table.edit("ignoreConditions", mode(), "");
        var data = modules.save();
        var rows = data.getList("Modules", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) rows.getCompound(i).putString("Status", "valid");
        data.putBoolean("Ready", true);
        data.putBoolean("ControlCore", CONTROL);
        data.putBoolean("Editable", true);
        data.putUUID("Selected", table.id());
        var inv = new Inventory(null);
        var menu = new HeartDashboardMenu(1, inv);
        var paper = new ItemStack(Items.PAPER);
        paper.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        menu.getSlot(0).set(paper);
        var moves = new MoveSetScreen(menu, inv, Component.empty(), table.id());
        if (page().equals("selector")) panel = new HeartDashboardScreen(menu, inv, Component.empty());
        else if (page().equals("timing")) panel = moves;
        else {
            var type = Class.forName("dev.sablelife.client.MoveSetConditionsScreen");
            var constructor = type.getDeclaredConstructor(MoveSetScreen.class, HeartDashboardMenu.class,
                    Inventory.class, UUID.class, UUID.class);
            constructor.setAccessible(true);
            panel = (Screen) constructor.newInstance(moves, menu, inv, table.id(), set.get(0).config().id());
            var show = type.getDeclaredMethod("showRowOnOpen", String.class);
            show.setAccessible(true);
            show.invoke(panel, page());
        }
        mc.setScreen(new Host());
        if (panel == moves) ((Button) field(moves, "tabRules")).onPress();
    }

    @SuppressWarnings("unchecked")
    private static void check() throws ReflectiveOperationException {
        if (page().equals("selector") || page().equals("timing")) {
            boolean selector = page().equals("selector");
            var fields = (List<ModuleFields.Field>) field(panel, selector ? "parameters" : "ruleFields");
            var choices = (List<Button>) field(panel, selector ? "choices" : "ruleChoices");
            String key = selector ? "ignoreConditions" : "dispatchInterrupt";
            int row = fields.stream().map(ModuleFields.Field::key).toList().indexOf(key);
            if (row < 0 || row >= choices.size()) throw new AssertionError("Missing " + key);
            Button button = choices.get(row);
            if (!button.visible || button.active != (selector || mode() != 1)) throw new AssertionError(key);
            if (selector) {
                String expected = Component.translatable("dashboard.sablelife.choice_" + (CONTROL && mode()==2 ? "move_ignore" : MODES[mode()])).getString();
                if (expected.startsWith("dashboard.") || !button.getMessage().getString().contains(expected))
                    throw new AssertionError(button.getMessage().getString() + " expected " + expected);
            }
        } else {
            boolean auto = page().equals("dispatchTargetGate");
            boolean first = page().equals("phaseUpper") || auto;
            boolean editable = first ? mode() == 0 : mode() != 1;
            boolean found = false;
            for (var row : (List<?>) field(panel, "ruleRows")) {
                var key = ((ModuleFields.Field) field(row, "field")).key();
                if (first || List.of("dispatchMotion", "dispatchSignalChannel", "dispatchResult",
                        "dispatchObstacle", "dispatchDamage").contains(key)) {
                    var control = (AbstractWidget) field(row, "choice");
                    if (control == null) control = (AbstractWidget) field(row, "input");
                    boolean enabled = editable;
                    if (first && mode()==0) {
                        if (key.equals("dispatchTargetGate")) {
                            String expected = Component.translatable("dashboard.sablelife.choice_"+(auto ? "move_auto_require" : GATES[group()])).getString();
                            if (expected.startsWith("dashboard.") || !control.getMessage().getString().equals(expected))
                                throw new AssertionError("Missing mode "+expected);
                        } else if (!key.startsWith("phase") && !key.equals("dispatchStageLimit")) {
                            enabled = auto || group()==1 || group()==3 && !key.equals("inheritMoveTarget");
                        }
                    }
                    if (CONTROL && (key.startsWith("phase") || key.equals("dispatchStageLimit") || key.equals("dispatchDamage"))) enabled = false;
                    if (control.active != enabled) throw new AssertionError(key);
                    found = true;
                }
            }
            for (var row : (List<?>) field(panel, "markRows")) {
                if (((Button) field(row, "mark")).active != (editable && !(CONTROL && field(row, "kind").equals("damage")))) throw new AssertionError(field(row, "kind"));
                found = true;
            }
            if (!found) throw new AssertionError("Missing page " + page());
        }
        for (var child : panel.children()) {
            if (child instanceof AbstractWidget w && w.visible && (w.getX() < 0 || w.getY() < 0
                    || w.getX() + w.getWidth() > panel.width || w.getY() + w.getHeight() > panel.height))
                throw new AssertionError("Outside viewport " + w.getMessage().getString());
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("sablelife.moveIgnorePreview")) return;
        var mc = Minecraft.getInstance();
        if (mc.screen == null || mc.getOverlay() != null || reload != null && !reload.isDone()) return;
        if (ticks == 0) {
            String locale = (group() % 2 == 0) != secondPass() ? "en_us" : "zh_cn";
            if (!mc.getLanguageManager().getSelected().equals(locale)) {
                mc.getLanguageManager().setSelected(locale);
                mc.options.languageCode = locale;
                reload = mc.reloadResourcePacks();
                return;
            }
            System.out.println("MOVE_IGNORE_UI " + locale + " " + group() + " " + mode() + " " + page());
            build(mc);
        }
        if (++ticks == 6) {
            check();
            if (mode() == 2 || mode()==0 && (page().equals("phaseUpper") || page().equals("dispatchTargetGate"))) {
                var dir = mc.gameDirectory.toPath().resolve("screenshots");
                java.nio.file.Files.createDirectories(dir);
                try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    image.writeToFile(dir.resolve((mode()==0 ? "move-gate-" : "move-ignore-") + group() + "-" + page() + (secondPass() ? "-alternate" : "") + ".png"));
                }
            }
            ticks = 0;
            if (++index == PAGES.length * MODES.length * GATES.length * 2) {
                System.out.println("MOVE_IGNORE_UI_PASS all three table modes and four target modes in both English and Chinese, four scales");
                mc.stop();
            }
        }
    }
}
