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

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class DeathFireworkClient {
    private record Launch(ClientLevel level,DeathFirework rocket,long start) {}
    private static final List<Launch> active=new ArrayList<>();
    private static final List<FireworkExplosion.Shape> shapes=List.of(FireworkExplosion.Shape.SMALL_BALL,
            FireworkExplosion.Shape.LARGE_BALL,FireworkExplosion.Shape.STAR,FireworkExplosion.Shape.CREEPER,FireworkExplosion.Shape.BURST);

    static FireworkExplosion.Shape shape(int index) { return shapes.get(index); }

    public static void receive(DeathFirework rocket) {
        var level=Minecraft.getInstance().level;
        if (level!=null && active.size()<16) active.add(new Launch(level,rocket,level.getGameTime()));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (active.isEmpty()) return;
        var mc=Minecraft.getInstance();
        active.removeIf(launch->launch.level()!=mc.level || (!mc.isPaused() && advance(launch)));
    }

    private static boolean advance(Launch launch) {
        var level=launch.level();
        var rocket=launch.rocket();
        var pos=rocket.origin();
        int duration=(rocket.height()+1)/2;
        long age=level.getGameTime()-launch.start();
        if (age<0 || age>duration+20) return true;
        if (age<duration) {
            double y=pos.y+rocket.height()*age/duration;
            level.addParticle(ParticleTypes.FIREWORK,pos.x,y,pos.z,0,.1,0);
            return false;
        }
        var explosion=new FireworkExplosion(shape(rocket.shape()),IntList.of(0xe64654,0xffc658,0xffffff),
                IntList.of(0xffb238),rocket.trail(),rocket.flicker());
        level.createFireworks(pos.x,pos.y+rocket.height(),pos.z,0,0,0,List.of(explosion));
        return true;
    }
}
