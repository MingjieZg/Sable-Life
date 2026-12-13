package dev.sablelife.testing;

import dev.sablelife.client.*;
import dev.sablelife.module.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;

final class AltitudeDashboardPreview extends Screen {
    private static final boolean STEP = Boolean.getBoolean("sablelife.stepPreview");
    private static final boolean ELASTIC = Boolean.getBoolean("sablelife.elasticPreview");
    private static final int CASES = STEP || ELASTIC ? 4 : 16;
    private Screen parts;
    private static int index, frames;
    private static CompletableFuture<Void> loading;
    private HeartDashboardScreen panel;
    private AltitudeDashboardPreview() { super(Component.empty()); }

    static void tick(Minecraft mc) throws Exception {
        if (mc.getOverlay()!=null || mc.screen==null || loading!=null && !loading.isDone()) return;
        if (frames==0) {
            String lang=index<CASES ? "zh_cn" : index<2*CASES ? "en_us" : "ru_ru";
            if (!mc.getLanguageManager().getSelected().equals(lang)) {
                mc.getLanguageManager().setSelected(lang);
                mc.options.languageCode=lang;
                loading=mc.reloadResourcePacks();
                return;
            }
            mc.options.guiScale().set(index%3==2 ? 3 : 2);
            while (LifeUiStyle.density()!=index%4) LifeUiStyle.cycle();
            mc.resizeDisplay();
            mc.setScreen(new AltitudeDashboardPreview());
        }
        if (++frames!=12) return;
        var folder=mc.gameDirectory.toPath().resolve("screenshots");
        Files.createDirectories(folder);
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(folder.resolve((ELASTIC ? "elastic-" : STEP ? "step-" : "altitude-")+index+".png"));
        }
        frames=0;
        if (++index==3*CASES) {
            System.out.println(ELASTIC ? "ELASTIC_UI_PASS zh_cn en_us ru_ru" : STEP ? "STEP_UI_PASS zh_cn en_us ru_ru" : "ALT_FACING_UI_PASS zh_cn en_us ru_ru");
            mc.stop();
        }
    }

    @Override protected void init() {
        var modules=new HeartModules();
        int test=index%CASES;
        var m=modules.add(ELASTIC ? (test==3 ? "particles" : "hover_anchor") : STEP ? VirtualModule.STEP_ASSIST : switch (test) {
            case 4,5 -> "contact_sensor";
            case 7,8,9 -> "auto_facing";
            case 10,11 -> "navigation";
            case 12,13 -> "gyroscope";
            case 14,15 -> "hover_anchor";
            default -> VirtualModule.ALTITUDE;
        });
        if (ELASTIC && test<3) {
            m.edit("hoverMode",test==0 ? 0 : 1,"");
            m.edit("hoverPitch",test==2 ? 0 : 1,"");
            m.edit("hoverRoll",test==2 ? 0 : 1,"");
            m.edit("hoverAngle",15,"");
        }
        if (test==11) m.edit("horizontalTracking",0,"");
        if (test==13) m.edit("gyroPitch",0,"");
        if (test==15) {
            for (var axis : java.util.List.of("hoverX","hoverY","hoverZ")) m.edit(axis,0,"");
            m.edit("hoverPitch",1,"");
            m.edit("hoverRoll",1,"");
        }
        if (test==2 || test==3) m.edit("altMode",test==3 ? 3 : 1,"");
        if (test==8 || test==9) m.edit("facingHorizontal",0,"");
        if (test==8) m.edit("facingVertical",1,"");
        m.edit("altAhead",1,"");
        m.edit("altBob",1,"");
        m.edit("contactMethod",1,"");
        m.edit("rayOutput",2,"");
        if (STEP) {
            m.edit("stepScope",test==0?0:1,"");
            m.edit("stepLift",test==0?0:1,"");
            m.anchors(java.util.stream.IntStream.range(0,32).mapToObj(i -> new ModuleAnchor(java.util.UUID.randomUUID(),
                    net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.DOWN)).toList());
        }
        var tag=modules.save();
        tag.putBoolean("Ready",true);
        tag.putBoolean("Editable",true);
        tag.putUUID("Selected",m.id());
        var row = tag.getList("Modules",10).getCompound(0);
        row.putString("Status","valid");
        if (STEP && test==1) row.getCompound("Settings").remove("stepExtra");
        if (test==6) row.getCompound("Settings").putDouble("altMode",0);
        if (test>=7) row.putString("FacingState",test==9 ? "axes_off" : "idle");
        var inv=new Inventory(null);
        var menu=new HeartDashboardMenu(1,inv);
        var stack=new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        menu.getSlot(0).set(stack);
        panel=new HeartDashboardScreen(menu,inv,title);
        panel.init(minecraft,width,height);
        try {
            var page=HeartDashboardScreen.class.getDeclaredField("parameterPage");
            page.setAccessible(true);
            page.setInt(panel,!STEP && (test==1||test==5)?1:0);
            var sync=HeartDashboardScreen.class.getDeclaredMethod("sync");
            sync.setAccessible(true);
            sync.invoke(panel);
            if (ELASTIC || STEP) {
                var parameters=HeartDashboardScreen.class.getDeclaredField("parameters");
                parameters.setAccessible(true);
                var fields=HeartDashboardScreen.class.getDeclaredField("fields");
                fields.setAccessible(true);
                var boxes=(java.util.List<?>)fields.get(panel);
                var keys=((java.util.List<?>)parameters.get(panel)).stream().map(o->((ModuleFields.Field)o).key()).toList();
                if (STEP) {
                    int extra = keys.indexOf("stepExtra");
                    if (extra < 1 || extra != keys.indexOf("stepHeight")+1 || extra >= boxes.size())
                        throw new AssertionError("Missing or misplaced extra lift height");
                    var box = (net.minecraft.client.gui.components.EditBox) boxes.get(extra);
                    if (!box.visible || !box.active || Double.parseDouble(box.getValue()) != (test==1 ? .035 : .2))
                        throw new AssertionError("Incorrect step clearance input " + box.getValue());
                } else {
                    int slot=keys.indexOf(test==3 ? "trail" : "hoverAngle");
                    if(slot<0)throw new AssertionError("Missing anchor angle or particle trail");
                    page.setInt(panel,slot/boxes.size());
                    sync.invoke(panel);
                    if(test==3) checkChoice("trail","off");
                    else {
                        var box=(net.minecraft.client.gui.components.EditBox)boxes.get(slot%boxes.size());
                        if(!box.visible || box.active!=(test==1) || Double.parseDouble(box.getValue())!=15)
                            throw new AssertionError("Angle input state in case "+test);
                    }
                    return;
                }
            }
            if (STEP) {
                checkChoice("stepScope",test==0 ? "step_auto" : "step_selected");
                checkChoice("stepLift",test==0 ? "step_whole" : "step_physical");
                if (test>=2) {
                    var constructor=Class.forName("dev.sablelife.client.StepPartsScreen")
                            .getDeclaredConstructor(HeartDashboardScreen.class,VirtualModule.class,java.util.UUID.class);
                    constructor.setAccessible(true);
                    parts=(Screen)constructor.newInstance(panel,m,test==3?m.anchors().getLast().bodyId():null);
                    parts.init(minecraft,width,height);
                }
                return;
            }
            if (test==0 || test==2 || test==3 || test==6) {
                String key = switch (test) {
                    case 2 -> "alt_target";
                    case 3 -> "alt_water";
                    case 6 -> "alt_hold";
                    default -> "alt_ground";
                };
                checkChoice("altMode",key);
            }
            if (test>=14) {
                var yaw = checkChoice("hoverYaw","off");
                var pitch = checkChoice("hoverPitch",test==15 ? "on" : "off");
                var roll = checkChoice("hoverRoll",test==15 ? "on" : "off");
                if (yaw.getX()!=pitch.getX() || yaw.getX()!=roll.getX() || yaw.getWidth()!=pitch.getWidth()
                        || yaw.getWidth()!=roll.getWidth() || yaw.getY()+yaw.getHeight()>pitch.getY()
                        || pitch.getY()+pitch.getHeight()>roll.getY())
                    throw new AssertionError("Hover locks not aligned");
            } else if (test>=10) {
                boolean navigation = test<=11;
                var top = checkChoice(navigation ? "horizontalTracking" : "gyroPitch",test%2==0 ? "on" : "off");
                var bottom = checkChoice(navigation ? "verticalTracking" : "gyroRoll","on");
                if (top.getX()!=bottom.getX() || top.getWidth()!=bottom.getWidth()
                        || top.getY()+top.getHeight()>bottom.getY())
                    throw new AssertionError("Axis controls not aligned");
            } else if (test>=7) {
                var horizontal = checkChoice("facingHorizontal",test==7 ? "on" : "off");
                var vertical = checkChoice("facingVertical",test==8 ? "on" : "off");
                if (horizontal.getX()!=vertical.getX() || horizontal.getWidth()!=vertical.getWidth()
                        || horizontal.getY()+horizontal.getHeight()>vertical.getY())
                    throw new AssertionError("Tracking toggles not aligned");
            }
        } catch (ReflectiveOperationException e) {throw new IllegalStateException(e);}
    }
    @SuppressWarnings("unchecked")
    private net.minecraft.client.gui.components.Button checkChoice(String key,String expected) throws ReflectiveOperationException {
        var parameters = HeartDashboardScreen.class.getDeclaredField("parameters");
        parameters.setAccessible(true);
        var fields = (java.util.List<ModuleFields.Field>) parameters.get(panel);
        int slot = fields.stream().map(ModuleFields.Field::key).toList().indexOf(key);
        var choices = HeartDashboardScreen.class.getDeclaredField("choices");
        choices.setAccessible(true);
        var button = ((java.util.List<net.minecraft.client.gui.components.Button>) choices.get(panel)).get(slot % ((java.util.List<?>)choices.get(panel)).size());
        String text = Component.translatable("dashboard.sablelife.choice_"+expected).getString();
        if (!button.visible || !button.active || !button.getMessage().getString().equals(text)
                || text.startsWith("dashboard.")) throw new AssertionError(key + " expected " + text + " got " + button.getMessage());
        return button;
    }

    @Override public void render(GuiGraphics g,int x,int y,float partial){if (parts!=null) parts.render(g,-100,-100,partial); else panel.render(g,-100,-100,partial);}
}
