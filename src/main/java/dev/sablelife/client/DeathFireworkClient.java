package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.heart.DeathFirework;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.component.FireworkExplosion;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class DeathFireworkClient {
    private record Launch(ClientLevel level, DeathFirework rocket, long start, FireworkRocketEntity model) {
        int duration() { return 6 + (rocket.height()+1)/2; }

        double rise(double age) {
            double t = Math.clamp(age/duration(), 0.0, 1.0);
            return rocket.height()*t*(.25+.75*t);
        }
    }
    private static final List<Launch> active=new ArrayList<>();
    private static final List<FireworkExplosion.Shape> shapes=List.of(FireworkExplosion.Shape.SMALL_BALL,
            FireworkExplosion.Shape.LARGE_BALL,FireworkExplosion.Shape.STAR,FireworkExplosion.Shape.CREEPER,FireworkExplosion.Shape.BURST);

    static FireworkExplosion.Shape shape(int index) { return shapes.get(index); }

    public static void receive(DeathFirework rocket) {
        var level=Minecraft.getInstance().level;
        if (level==null || active.size()>=16) return;
        var pos=rocket.origin();
        FireworkRocketEntity model=null;
        if (rocket.height()>0) {
            // Render only. Never register or tick a projectile, collide, or deal damage.
            model=new FireworkRocketEntity(level,pos.x,pos.y,pos.z,Items.FIREWORK_ROCKET.getDefaultInstance());
            level.playLocalSound(pos.x,pos.y,pos.z,SoundEvents.FIREWORK_ROCKET_LAUNCH,SoundSource.AMBIENT,1,1,false);
        }
        active.add(new Launch(level,rocket,level.getGameTime(),model));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (active.isEmpty()) return;
        var mc=Minecraft.getInstance();
        active.removeIf(launch->launch.level()!=mc.level || (!mc.isPaused() && advance(launch)));
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (active.isEmpty() || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc=Minecraft.getInstance();
        var camera=event.getCamera().getPosition();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var launch:active) {
            if (launch.level()!=mc.level || launch.model()==null) continue;
            double age=launch.level().getGameTime()-launch.start()+partial;
            var p=launch.rocket().origin().add(0,launch.rise(age),0);
            launch.model().setPos(p);
            mc.getEntityRenderDispatcher().render(launch.model(),p.x-camera.x,p.y-camera.y,p.z-camera.z,
                    0,partial,event.getPoseStack(),mc.renderBuffers().bufferSource(),15728880);
        }
    }

    private static boolean advance(Launch launch) {
        var level=launch.level();
        var rocket=launch.rocket();
        var pos=rocket.origin();
        int duration=rocket.height()==0 ? 0 : launch.duration();
        long age=level.getGameTime()-launch.start();
        if (age<0 || age>duration+20) return true;
        if (age<duration) {
            double from=launch.rise(age-1), to=launch.rise(age);
            int samples=Math.clamp((int)Math.ceil((to-from)*2),1,6);
            for(int i=1;i<=samples;i++) {
                double y=pos.y+from+(to-from)*i/samples;
                level.addParticle(ParticleTypes.FIREWORK,pos.x,y,pos.z,0,-.05,0);
            }
            return false;
        }
        var explosion=new FireworkExplosion(shape(rocket.shape()),IntList.of(0xe64654,0xffc658,0xffffff),
                IntList.of(0xffb238),rocket.trail(),rocket.flicker());
        level.createFireworks(pos.x,pos.y+rocket.height(),pos.z,0,0,0,List.of(explosion));
        return true;
    }
}
