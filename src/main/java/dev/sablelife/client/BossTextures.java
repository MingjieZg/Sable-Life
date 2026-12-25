package dev.sablelife.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sablelife.SableLife;
import dev.sablelife.boss.BossDesign.Layer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.PngInfo;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import java.io.IOException;
import java.util.*;

@EventBusSubscriber(modid=SableLife.MOD_ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
final class BossTextures {
    record Image(ResourceLocation key,int width,int height){}
    private static final int MAX_BYTES=256*1024, MAX_PIXELS=2*1024*1024;
    private static final Map<String,Optional<Image>> CACHE=new HashMap<>();
    private static int pixels,generation;
    static int generation(){return generation;}
    // Browsing a large pack must not consume the HUD cache budget.
    private static final Map<String,Optional<Image>> previews=new HashMap<>();
    private static boolean browsing;
    private static int previewPixels;
    static void preview(Runnable draw) {
        browsing=true;
        try {draw.run();} finally {browsing=false;}
    }
    static void releasePreviews(){
        var manager=Minecraft.getInstance().getTextureManager();
        for(var item:previews.values()) item.ifPresent(image->manager.release(image.key()));
        previews.clear();
        previewPixels=0;
    }

    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) manager->{
            clear();
            BossOverlayClient.reloaded();
        });
    }
    static void clear() {
        var manager=Minecraft.getInstance().getTextureManager();
        for(var entry:CACHE.values()) entry.ifPresent(image->manager.release(image.key()));
        generation++;
        releasePreviews();
        CACHE.clear();
        pixels=0;
    }
    static Image resolve(Layer layer) {
        var cache=browsing?previews:CACHE;
        var cached=cache.get(layer.id());
        if(cached!=null) return cached.orElse(null);
        if(cache.size()>=128) return null;
        try {
            Image image=load(layer,cache.size());
            cache.put(layer.id(),Optional.of(image));
            return image;
        } catch(IOException | RuntimeException invalid) {
            cache.put(layer.id(),Optional.empty());
            com.mojang.logging.LogUtils.getLogger().warn("Boss texture {} unavailable ({})",layer.id(),invalid.getClass().getSimpleName());
            return null;
        }
    }
    private static Image load(Layer layer,int index) throws IOException {
        var id=ResourceLocation.parse(layer.id());
        var path=id.withPath("textures/sablelife/bossbar/"+id.getPath()+".png");
        var mc=Minecraft.getInstance();
        byte[] bytes;
        try(var stream=mc.getResourceManager().open(path)) {bytes=stream.readNBytes(MAX_BYTES+1);}
        if(bytes.length>MAX_BYTES) throw new IOException("PNG bytes");
        var info=PngInfo.fromBytes(bytes);
        int w=info.width(),h=info.height();
        if(w<1 || w>512 || h<1 || h>128 || (browsing?previewPixels:pixels)+w*h>MAX_PIXELS) throw new IOException("PNG dimensions");
        var image=NativeImage.read(bytes);
        try {
            if(image.getWidth()!=w || image.getHeight()!=h) throw new IOException("PNG mismatch");
            var key=ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,(browsing?"dynamic/boss_preview/":"dynamic/boss/")+index);
            mc.getTextureManager().register(key,new DynamicTexture(image));
            if(browsing) previewPixels+=w*h; else pixels+=w*h;
            return new Image(key,w,h);
        } catch(RuntimeException | IOException ex) {image.close();throw ex;}
    }
}
