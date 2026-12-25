package dev.sablelife.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.sablelife.SableLife;
import dev.sablelife.module.ModelAppearance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.PngInfo;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static dev.sablelife.module.ModelAppearance.*;

/** Render-only mannequin. Never joins the level, player list or scoreboard. */
final class PilotSkins {
    private static final PlayerSkin STEVE_SKIN=skin(ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png"),false);
    private static final PlayerSkin ALEX_SKIN=skin(ResourceLocation.withDefaultNamespace("textures/entity/player/slim/alex.png"),true);
    private static PlayerSkin skin(ResourceLocation texture,boolean slim) {
        return new PlayerSkin(texture,null,null,null,slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE,true);
    }

    static final class Mannequin extends RemotePlayer {
        private final int kind;
        private final String source;
        private PlayerSkin appearance;
        private long checkAt;
        private int generation=-1;
        Mannequin(ClientLevel level,int kind,String source) {
            super(level,new GameProfile(UUID.randomUUID(),"SL_Model"));
            this.kind=kind;
            this.source=source;
            appearance=kind==ALEX || kind==SLIM ? ALEX_SKIN : STEVE_SKIN;
        }
        @Override public boolean isModelPartShown(PlayerModelPart part) { return true; }
        @Override public PlayerSkin getSkin() { return appearance!=null ? appearance : STEVE_SKIN; }

        void refresh(long now) {
            if (generation==epoch && now<checkAt) return;
            generation=epoch;
            checkAt=Long.MAX_VALUE;
            if (source.isEmpty()) return;
            if (kind==NAMED && ModelAppearance.valid("modelSkinName",source)) {
                checkAt=now+20;
                appearance=byName(source,now);
            } else if ((kind==WIDE || kind==SLIM) && ModelAppearance.valid("modelSkinId",source)) {
                boolean slim=kind==SLIM;
                appearance=slim ? ALEX_SKIN : STEVE_SKIN;
                if (custom.size()>=64 && !custom.containsKey(source)) return;
                var id=custom.computeIfAbsent(source,PilotSkins::load);
                if (id.isPresent()) appearance=skin(id.get(),slim);
            }
        }
    }

    private record Lookup(CompletableFuture<PlayerSkin> result,long retry) {}
    private static final Map<String,Lookup> names=new LinkedHashMap<>();
    private static final Map<String,Optional<ResourceLocation>> custom=new HashMap<>();
    private static long nextLookup;
    private static int epoch;

    // Only the game's profile service can supply a remote skin. Never accept a URL or
    // a texture property from a blueprint. Bound both pending work and negative caching.
    private static PlayerSkin byName(String name,long now) {
        Minecraft mc=Minecraft.getInstance();
        String key=name.toLowerCase(Locale.ROOT);
        var lookup=names.get(key);
        try {
            var online=mc.getConnection()==null ? null : mc.getConnection().getPlayerInfo(name);
            if (online!=null) return online.getSkin();
            if (lookup!=null && now<lookup.retry()) return lookup.result().getNow(STEVE_SKIN);
            if (now<nextLookup) return STEVE_SKIN;
            names.values().removeIf(l -> now>=l.retry());
            if (names.size()>=64 || names.values().stream().filter(l -> !l.result().isDone()).count()>=2)
                return STEVE_SKIN;
            nextLookup=now+20;
            var future=SkullBlockEntity.fetchGameProfile(name).thenComposeAsync(profile -> profile
                    .filter(p -> name.equalsIgnoreCase(p.getName()) && p.getProperties().containsKey("textures"))
                    .map(mc.getSkinManager()::getOrLoad).orElseGet(()->CompletableFuture.completedFuture(STEVE_SKIN)),mc)
                    .thenApply(s -> s.secure() ? s : STEVE_SKIN)
                    .orTimeout(20,java.util.concurrent.TimeUnit.SECONDS)
                    .exceptionally(error -> {
                        LogUtils.getLogger().debug("Pilot skin lookup failed ({})",error.getClass().getSimpleName());
                        return STEVE_SKIN;
                    });
            names.put(key,new Lookup(future,now+6000));
        } catch (RuntimeException | LinkageError unavailable) {
            LogUtils.getLogger().debug("Pilot skin service unavailable ({})",unavailable.getClass().getSimpleName());
        }
        return STEVE_SKIN;
    }

    private static Optional<ResourceLocation> load(String name) {
        var mc=Minecraft.getInstance();
        var source=ResourceLocation.parse(name);
        var path=source.withPath("textures/sablelife/skins/"+source.getPath()+".png");
        try(var stream=mc.getResourceManager().open(path)) {
            var bytes=stream.readNBytes(65537);
            if (bytes.length>65536) throw new IOException("Skin exceeds 64 KiB");
            var info=PngInfo.fromBytes(bytes);
            if (info.width()!=64 || info.height()!=64) throw new IOException("Expected a 64x64 skin");
            var image=NativeImage.read(bytes);
            try {
                var id=ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"dynamic/pilot/"+custom.size());
                mc.getTextureManager().register(id,new DynamicTexture(image));
                return Optional.of(id);
            } catch(RuntimeException | LinkageError failure) {
                image.close();
                throw failure;
            }
        } catch(IOException | RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Pilot skin {} unavailable ({})",name,failure.getClass().getSimpleName());
            return Optional.empty();
        }
    }
    static void clear() {
        epoch++;
        nextLookup=0;
        names.clear();
        var textures=Minecraft.getInstance().getTextureManager();
        custom.values().forEach(entry -> entry.ifPresent(textures::release));
        custom.clear();
    }

    @EventBusSubscriber(modid=SableLife.MOD_ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
    public static final class Reload {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> clear());
        }
    }
    private PilotSkins() {}
}
