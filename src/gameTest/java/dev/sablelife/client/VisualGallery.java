package dev.sablelife.testing;
import dev.sablelife.client.EffectPreview;
import dev.sablelife.module.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public class VisualGallery extends Screen {
    private static int ticks;
    private static final int[] patterns={12,13,14,16,20,17,18,19};
    private final EffectPreview[] previews=new EffectPreview[8];
    private final Component[] names=new Component[8];
    VisualGallery(){
        super(Component.literal("Visual Effects"));
        int[] colors={6,3,5,1,4,2,3,0};
        for(int i=0;i<8;i++){
            var m=new HeartModules().add("visual_shockwave");
            m.edit("shockPattern",patterns[i],"");
            if(m.value("shockPattern")!=patterns[i])throw new AssertionError("pattern "+i);
            m.edit("visualColor",colors[i],"");
            previews[i]=new EffectPreview(m);
            names[i]=Component.translatable("dashboard.sablelife.choice_visual_"+ "flare vortex lines barrier dome afterimage arc beam".split(" ")[i]);
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,0xff323548);
        int w=width/2,h=height/4;
        for(int i=0;i<8;i++)previews[i].render(g,font,patterns[i],names[i],i%2*w+2,i/2*h+2,w-4,h-4);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e)throws Exception {
        if(!Boolean.getBoolean("sablelife.labPreview"))return;
        var mc=Minecraft.getInstance();
        if(mc.getOverlay()!=null||mc.screen==null)return;
        if(ticks++==0){
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            mc.options.guiScale().set(2);mc.resizeDisplay();mc.setScreen(new VisualGallery());
        }
        if(ticks==12||ticks==21||ticks==31)try(var im=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            im.writeToFile(new java.io.File(mc.gameDirectory,"gallery"+ticks+".png"));
        }
        if(ticks==34 || ticks==47 || ticks==75) {
            var opts=ModuleFields.forType("visual_shockwave").stream().filter(f->f.key().equals("shockPattern")).findFirst().orElseThrow().choices();
            var ctor=Class.forName("dev.sablelife.client.VisualEffectPickerScreen").getDeclaredConstructor(Screen.class,java.util.List.class,int.class,java.util.function.IntConsumer.class,Component.class,VirtualModule.class);
            ctor.setAccessible(true);
            var m=new HeartModules().add("visual_shockwave");
            int selected=ticks==34?12:20;
            m.edit("shockPattern",selected,"");
            mc.setScreen((Screen)ctor.newInstance(mc.screen,opts,selected,(java.util.function.IntConsumer)i->{},Component.translatable("dashboard.sablelife.visual_pattern_picker"),m));
        }
        if(ticks==45||ticks==58||ticks==90)try(var im=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            im.writeToFile(new java.io.File(mc.gameDirectory,"picker"+ticks+".png"));
        }
        if(ticks==60){
            mc.getLanguageManager().setSelected("en_us");
            mc.options.languageCode="en_us";
            mc.reloadResourcePacks();
        }
        if(ticks==92)mc.stop();
    }
}