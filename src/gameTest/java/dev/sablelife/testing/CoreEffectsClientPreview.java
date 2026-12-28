package dev.sablelife.testing;

import dev.sablelife.client.HeartSettingsScreen;
import dev.sablelife.client.NumericWheelSteps;
import dev.sablelife.heart.DeathPresentation;
import dev.sablelife.heart.HeartSettingsMenu;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class CoreEffectsClientPreview {
    private static int ticks,page=2;private static boolean levels;private static Preview screen;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event)throws Exception{
        if(!Boolean.getBoolean("sablelife.coreEffectsPreview"))return;
        if(screen==null&&dev.sablelife.compat.epicfight.EpicFightCompatibility.supported())Class.forName("yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch");
        var mc=Minecraft.getInstance();
        if(screen==null){if(mc.screen==null||mc.getOverlay()!=null||mc.level!=null)return;mc.options.guiScale().set(2);mc.resizeDisplay();screen=new Preview();mc.setScreen(screen);return;}
        ticks++;
        if(ticks==40||ticks==110){page=3;screen.init(mc,screen.width,screen.height);}
        if(ticks==75){page=2;mc.options.guiScale().set(3);mc.resizeDisplay();}
        if(ticks==148){page=0;screen.init(mc,screen.width,screen.height);}
        if(ticks==175){levels=true;screen.init(mc,screen.width,screen.height);}
        if(ticks==210){page=1;screen.init(mc,screen.width,screen.height);}
        if(ticks==240){mc.options.guiScale().set(2);mc.resizeDisplay();}
        if(ticks==25||ticks==60||ticks==100||ticks==130||ticks==160||ticks==190||ticks==225||ticks==255){
            var folder=mc.gameDirectory.toPath().resolve("screenshots");java.nio.file.Files.createDirectories(folder);
            try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(folder.resolve("core-effects-"+ticks+".png"));}
        }
        if(ticks==270){System.out.println("Core effects, XP unit and chunk-loading layout checks passed");mc.stop();}
    }
    private static final class Preview extends Screen {
        HeartSettingsScreen panel;Preview(){super(Component.empty());}
        @Override protected void init(){
            var inv=new Inventory(null);var menu=new HeartSettingsMenu(1,inv);var tag=new CompoundTag();tag.putBoolean("Ready",true);tag.putBoolean("ReleaseAllowed",true);tag.putBoolean("Editable",true);tag.putBoolean("LiveControls",true);tag.putString("State","DORMANT");
            tag.putBoolean("killHeal",true);tag.putInt("bossbarColor",net.minecraft.world.BossEvent.BossBarColor.RED.ordinal());tag.putBoolean("forceChunkLoading",true);tag.putBoolean("ChunkLoadingEditable",true);tag.putString("ChunkLoadingStatus","active");tag.putInt("ChunkLoadingCount",4);
            tag.putInt("voidDeathHeight",-64);tag.putBoolean("VoidDeathDefault",true);tag.putDouble("health",1000);tag.putDouble("delay",3);tag.putInt("xp",levels?100:30970);tag.putInt("xpPoints",30970);tag.putBoolean("xpLevels",levels);
            tag.putDouble("deathEffectRadius",0);tag.putDouble("deathCount",80);tag.putDouble("deathSpread",.8);tag.putDouble(DeathPresentation.OFFSET_Y,-1.25);tag.putDouble("deathPattern",0);tag.putDouble("vanishCount",6);tag.putDouble("vanishSpread",.35);tag.putDouble("vanishPattern",5);tag.putInt("DeathParticleCount",2);tag.putInt("VanishParticleCount",1);tag.putInt("deathSoundCount",1);
            var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));menu.getSlot(0).set(stack);panel=new HeartSettingsScreen(menu,inv,title);
            try{
                var p=HeartSettingsScreen.class.getDeclaredField("page");p.setAccessible(true);p.setInt(panel,page);panel.init(minecraft,width,height);
                var sounds=HeartSettingsScreen.class.getDeclaredField("sounds");sounds.setAccessible(true);if(((java.util.Map<?,?>)sounds.get(panel)).size()!=((page==2||page==3)?1:0))throw new AssertionError("Secondary row remains");
                if (page == 2 || page == 3) checkDeathEffectPage();
                else if(page==0){var unit=HeartSettingsScreen.class.getDeclaredField("experienceMode");unit.setAccessible(true);var button=(net.minecraft.client.gui.components.Button)unit.get(panel);var inputs=HeartSettingsScreen.class.getDeclaredField("inputs");inputs.setAccessible(true);var xp=(net.minecraft.client.gui.components.EditBox)((java.util.List<?>)inputs.get(panel)).get(3);if(button.getX()+button.getWidth()>=xp.getX())throw new AssertionError("XP unit overlaps its input");}

                if(page==1){var f=HeartSettingsScreen.class.getDeclaredField("bossColor");f.setAccessible(true);var color=(net.minecraft.client.gui.components.Button)f.get(panel);if(color==null||color.getWidth()!=85)throw new AssertionError("Boss color selector missing");}
                if(page==1){var inputs=HeartSettingsScreen.class.getDeclaredField("inputs");inputs.setAccessible(true);var field=(net.minecraft.client.gui.components.EditBox)((java.util.List<?>)inputs.get(panel)).get(0);field.setValue("-123");if(!field.getValue().equals("-123"))throw new AssertionError("Negative height rejected");field.setValue("-63.5");if(!field.getValue().equals("-123"))throw new AssertionError("Fractional height accepted");field.setValue("-64");}
                if(page==1)for(var widget:panel.children())if(widget instanceof net.minecraft.client.gui.components.Button button&&button.visible&&button.getY()+button.getHeight()>height)throw new AssertionError("Protection-page button clipped at current GUI scale");
            }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
        }
        private void checkDeathEffectPage() throws ReflectiveOperationException {
            var f = HeartSettingsScreen.class.getDeclaredField("inputs");
            f.setAccessible(true);
            var fields = (java.util.List<?>) f.get(panel);
            if (page == 2) {
                if (fields.size() != 4) throw new AssertionError("Missing effect radius or Y offset");
                var radius = (net.minecraft.client.gui.components.EditBox) fields.get(2);
                var offset = (net.minecraft.client.gui.components.EditBox) fields.get(3);
                if (radius.getY() + radius.getHeight() >= offset.getY() || offset.getY() + offset.getHeight() > panel.height)
                    throw new AssertionError("Death instant fields overlap or are clipped");
                if (!offset.getValue().equals("-1.25") || NumericWheelSteps.core(DeathPresentation.OFFSET_Y) != .5)
                    throw new AssertionError("Cannot display a signed Y offset or scroll in half-block steps");
                var valid = HeartSettingsScreen.class.getDeclaredMethod("valid", int.class);
                valid.setAccessible(true);
                offset.setValue("+12.34");
                if (!offset.getValue().equals("+12.34") || !(boolean) valid.invoke(panel, 3))
                    throw new AssertionError("Cannot enter a signed fractional Y offset");
                offset.setValue("-64.01");
                if ((boolean) valid.invoke(panel, 3)) throw new AssertionError("Offset beyond the limit was accepted");
                offset.setValue("-1.25");
            } else if (fields.size() != 2) throw new AssertionError("Delayed effects unexpectedly have an offset");

            var restore = effectButton("restore");
            var preview = effectButton("preview");
            var release = effectButton("release");
            var back = panel.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast)
                    .filter(button -> button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                            && text.getKey().equals("dashboard.sablelife.back")).findFirst().orElseThrow();
            int gap=back.getX()-release.getX()-release.getWidth();
            if (page==2) {
                var settings=effectButton("rocketSettings");
                var toggle=panel.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                        .map(net.minecraft.client.gui.components.Button.class::cast)
                        .filter(b->b!=settings && b.getY()==settings.getY()).findFirst().orElseThrow();
                if(toggle.getX()!=restore.getX() || toggle.getWidth()!=restore.getWidth() || settings.getX()!=preview.getX()
                        || settings.getX()-toggle.getX()-toggle.getWidth()!=gap || settings.getX()+settings.getWidth()!=back.getX()+back.getWidth())
                    throw new AssertionError("Firework controls misaligned");
            }
            if (restore.getY() != preview.getY() || preview.getWidth() - restore.getWidth() != 1
                    || restore.getX() != effectButton("pattern").getX() || preview.getX() + preview.getWidth() != back.getX() + back.getWidth()
                    || preview.getX()-restore.getX()-restore.getWidth()!=gap)
                throw new AssertionError("Restore or Preview is misaligned");
        }
        private net.minecraft.client.gui.components.Button effectButton(String name) throws ReflectiveOperationException {
            var field = HeartSettingsScreen.class.getDeclaredField(name);
            field.setAccessible(true);
            return (net.minecraft.client.gui.components.Button) field.get(panel);
        }
        @Override public void render(GuiGraphics g,int x,int y,float partial){panel.render(g,-100,-100,partial);}
    }
}
