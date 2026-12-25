package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.boss.BossDesign;
import dev.sablelife.boss.BossPackets;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import java.util.*;

@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class BossOverlayClient {
    private static final Map<UUID,View> VIEWS=new HashMap<>();
    private static final class View {
        final BossDesign design;
        final BossMotion motion=new BossMotion();
        float current,maximum;
        boolean failed;
        View(BossDesign design){this.design=design;}
    }
    public static void receive(BossPackets.Sync packet) {
        var key=packet.id();
        if(packet.maximum()==0){VIEWS.remove(key);return;}
        if(!Float.isFinite(packet.maximum()) || !Float.isFinite(packet.current()) ||
                packet.current()<0 || packet.current()>packet.maximum()) return;
        var view=VIEWS.get(key);
        if(!packet.json().isEmpty()){
            if(view==null && VIEWS.size()>=256) return;
            try {
                view=new View(BossDesign.decode(packet.json()));
                VIEWS.put(key,view);
            } catch(IllegalArgumentException bad) {
                VIEWS.remove(key);
                com.mojang.logging.LogUtils.getLogger().warn("Ignoring invalid boss appearance for {}",key);
                return;
            }
        }
        if(view!=null){view.current=packet.current();view.maximum=packet.maximum();}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void render(CustomizeGuiOverlayEvent.BossEventProgress event) {
        var bar=event.getBossEvent();
        var view=VIEWS.get(bar.getId());
        if(view==null || view.failed || event.isCanceled()) return;
        try {
            var skin=view.design.select(view.current,view.maximum);
            var graphics=event.getGuiGraphics();
            float current=view.design.needsAmounts()?view.current:bar.getProgress();
            float max=view.design.needsAmounts()?view.maximum:1;
            int increment=BossPainter.draw(graphics,skin,view.motion,bar.getName(),current,max,
                    event.getX()+91,event.getY(),graphics.guiWidth()-10,graphics.guiHeight()-event.getY());
            if(increment>0){
                event.setIncrement(Math.max(event.getIncrement(),increment));
                event.setCanceled(true);
            }
        } catch(RuntimeException | LinkageError ex) {
            view.failed=true;
            com.mojang.logging.LogUtils.getLogger().warn("Vanilla fallback for boss {}",bar.getId(),ex);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel().isClientSide()) VIEWS.clear();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        VIEWS.clear();
        BossTextures.clear();
    }
    static void reloaded() {
        VIEWS.values().forEach(v->v.failed=false);
    }
}
