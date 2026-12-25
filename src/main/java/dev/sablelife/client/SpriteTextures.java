package dev.sablelife.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sablelife.SableLife;
import dev.sablelife.module.SpriteVisual;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.PngInfo;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@EventBusSubscriber(modid=SableLife.MOD_ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
final class SpriteTextures {
    record Sheet(ResourceLocation key, int frames, RenderType normal, RenderType shader) {}
    private static final int MAX_BYTES=262144, MAX_ENTRIES=128, MAX_PIXELS=2097152;
    private static final Map<String,Optional<Sheet>> cache = new HashMap<>();
    static final String VANILLA = "textures/particle", CUSTOM = "textures/sablelife/sprites";
    private static int pixels, generation;
    static int generation() { return generation; }

    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> clear());
    }

    static void clear() {
        var manager = Minecraft.getInstance().getTextureManager();
        for (var sheet : cache.values()) sheet.ifPresent(s -> manager.release(s.key()));
        cache.clear();
        pixels=0;
        generation++;
    }

    static Sheet resolve(String id) {
        // Reserve the fallback before user-supplied textures can exhaust the budget.
        var fallback = cache.computeIfAbsent(SpriteVisual.DOT,SpriteTextures::load);
        var sheet = cache.get(id);
        if (sheet==null && cache.size()<MAX_ENTRIES) sheet=cache.computeIfAbsent(id,SpriteTextures::load);
        return sheet!=null && sheet.isPresent() ? sheet.get() : fallback.orElse(null);
    }

    private static Optional<Sheet> load(String id) {
        if (id.isEmpty() || !SpriteVisual.validId(id)) return Optional.empty();
        var mc = Minecraft.getInstance();
        try {
            var image=decode(id,MAX_PIXELS-pixels);
            int w=image.getWidth(), h=image.getHeight();
            var key=ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"dynamic/sprite/"+cache.size());
            var sheet=new Sheet(key,h/w,PatternVisualRenderer.textureMaterial(key,false,false),
                    PatternVisualRenderer.textureMaterial(key,false,true));
            try {
                mc.getTextureManager().register(key,new DynamicTexture(image));
            } catch (RuntimeException error) { image.close(); throw error; }
            pixels+=w*h;
            return Optional.of(sheet);
        } catch (IOException | RuntimeException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Particle sprite {} unavailable ({})",id,error.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private SpriteTextures() {}

    // The picker owns its preview. Browsing never occupies a live sprite cache slot.
    static NativeImage decode(String id, int budget) throws IOException {
        if (id.isEmpty() || !SpriteVisual.validId(id)) throw new IOException("Invalid sprite ID");
        var mc = Minecraft.getInstance();
        var texture=ResourceLocation.parse(id);
        String folder = SpriteVisual.builtin(id) || texture.getNamespace().equals("minecraft")
                ? VANILLA : CUSTOM;
        var path = texture.withPath(folder + "/" + texture.getPath() + ".png");
        byte[] bytes;
        try (var stream=mc.getResourceManager().open(path)) { bytes=stream.readNBytes(MAX_BYTES+1); }
        if (bytes.length>MAX_BYTES) throw new IOException("PNG size");
        var info=PngInfo.fromBytes(bytes);
        int w=info.width(), h=info.height();
        if (w<1 || w>256 || h<w || h>2048 || h%w!=0 || h/w>64 || w*h>budget)
            throw new IOException("sprite sheet dimensions or budget");
        var image=NativeImage.read(bytes);
        if (image.getWidth()==w && image.getHeight()==h) return image;
        image.close();
        throw new IOException("PNG mismatch");
    }
}
