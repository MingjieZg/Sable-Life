package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.module.AttachedSound;
import dev.sablelife.module.ModuleNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

/** Keep voice handles, so releasing one creature cannot stop another creature's identical sound. */
@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class ModuleSoundClient {
    private record Voice(SoundInstance sound, long started, long stopAt,boolean persistent) {}
    private record Cue(ModuleNetworking.ModuleSound packet, AttachedSound.Anchor anchor) {}
    private static final dev.sablelife.sound.SoundCueQueue<Cue> pending = new dev.sablelife.sound.SoundCueQueue<>();
    private static final Map<UUID, List<Voice>> voices = new HashMap<>();
    private static long tick;
    private static net.minecraft.client.multiplayer.ClientLevel world;
    private record Moving(net.minecraft.world.phys.Vec3 point,long seen){}
    private static final Map<UUID,Moving> moving=new LinkedHashMap<>();
    public static void motion(dev.sablelife.module.SoundMotionPacket p){
        var mc=Minecraft.getInstance();if(mc.level==null||!p.valid()||!mc.level.dimension().location().equals(p.dimension()))return;
        if(world!=mc.level){clear();world=mc.level;}
        if(p.stop()){stopMoving(p.source());return;}
        if(!moving.containsKey(p.source())&&moving.size()>=2048)stopMoving(moving.keySet().iterator().next());
        moving.put(p.source(),new Moving(p.position(),tick));
    }
    private static void stopMoving(UUID source){moving.remove(source);receive(new ModuleNetworking.ModuleSound(source,"",true,net.minecraft.world.phys.Vec3.ZERO,0,1,0,0,0,true));}
    public static void receiveAttached(AttachedSound attached) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(attached.dimension()) || attached.sound().stop()
                || !Double.isFinite(attached.anchor().offset().lengthSqr())
                || !Double.isFinite(attached.sound().position().lengthSqr())) return;
        receive(attached.sound(), attached.anchor());
    }
    public static void receive(ModuleNetworking.ModuleSound packet) {
        receive(packet, null);
    }
    private static void receive(ModuleNetworking.ModuleSound packet, AttachedSound.Anchor anchor) {
        var mc = Minecraft.getInstance(); if (mc.level == null) return;
        if (world != mc.level) { clear(); world = mc.level; }
        if (packet.stop()) {
            pending.cancel(packet.module(),packet.persistent());
            var old = voices.get(packet.module()); if(old!=null){old.removeIf(v->{if(packet.persistent()||!v.persistent){mc.getSoundManager().stop(v.sound);return true;}return false;});if(old.isEmpty())voices.remove(packet.module());}return;
        }
        if(packet.start()<0||packet.start()>12000||packet.duration()<0||packet.duration()>12000||packet.fade()<0||packet.fade()>12000)return;
        var cue = new Cue(packet, anchor);
        if (packet.start() > 0) {
            if (pending.size() < 4096) pending.add(packet.module(), tick, packet.start(), packet.persistent(), cue);
        } else play(cue);
    }
    private static void play(Cue cue) {
        var mc = Minecraft.getInstance();
        var packet = cue.packet();
        var id = ResourceLocation.tryParse(packet.sound());
        if (id == null || !Float.isFinite(packet.volume()) || !Float.isFinite(packet.pitch())) return;
        SoundInstance playback = cue.anchor() != null || (packet.radius() > 0 && Float.isFinite(packet.radius())) || packet.fade() > 0
                ? new RadiusSound(id, packet, cue.anchor())
                : new SimpleSoundInstance(id, SoundSource.HOSTILE, Math.clamp(packet.volume(), 0F, 4F), Math.clamp(packet.pitch(), .5F, 2F),
                RandomSource.create(), false, 0, SoundInstance.Attenuation.LINEAR, packet.position().x, packet.position().y, packet.position().z, false);
        var list = voices.computeIfAbsent(packet.module(), key -> new ArrayList<>());
        if (list.size() >= 128) mc.getSoundManager().stop(list.removeFirst().sound);
        list.add(new Voice(playback, tick, packet.duration()>0?tick+dev.sablelife.sound.SoundFade.stopAfter(packet.duration(),packet.fade()):Long.MAX_VALUE,packet.persistent())); mc.getSoundManager().play(playback);
    }
    private static final class RadiusSound extends AbstractTickableSoundInstance {
        private final float gain, radius;
        private final UUID source;
        private final long started=tick;
        private final int duration, fade;
        private final AttachedSound.Anchor anchor;
        private boolean tracked;
        RadiusSound(ResourceLocation id, ModuleNetworking.ModuleSound packet, AttachedSound.Anchor anchor) {
            super(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id), SoundSource.HOSTILE, RandomSource.create());
            this.anchor = anchor;
            source = packet.module();
            looping = anchor == null && moving.containsKey(source);
            delay = 0;
            gain = Math.clamp(packet.volume(), 0F, 4F); radius = Float.isFinite(packet.radius()) && packet.radius()>0 ? Math.clamp(packet.radius(), 1F, 256F) : 0;
            duration=packet.duration(); fade=packet.fade();
            x = packet.position().x; y = packet.position().y; z = packet.position().z;
            pitch = Math.clamp(packet.pitch(), .5F, 2F); attenuation = radius>0?SoundInstance.Attenuation.NONE:SoundInstance.Attenuation.LINEAR;
            tick();
        }
        @Override public boolean canStartSilent() { return true; }
        @Override public void tick() {
            var player = Minecraft.getInstance().player;
            if (player == null || player.level() != world) { stop(); return; }
            if (anchor != null) {
                var point = anchor.resolve(world);
                // The cue may arrive before initial tracking. Never leave a voice behind after unload.
                if (point != null) {
                    tracked = true;
                    x = point.x; y = point.y; z = point.z;
                } else if (tracked) { stop(); return; }
            } else {
                var position = moving.get(source);
                if (position != null) { x = position.point.x; y = position.point.y; z = position.point.z; }
            }
            float envelope=dev.sablelife.sound.SoundFade.gain(ModuleSoundClient.tick-started,duration,fade);
            if(envelope<=0){stop();return;}
            volume = gain * envelope * (radius<=0?1:(float) Math.clamp(1 - dev.sablelife.compat.sable.SableBodyProbe.toWorld(player.level(),player.position()).distanceTo(new net.minecraft.world.phys.Vec3(x,y,z)) / radius, 0, 1));
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || world != mc.level) { clear(); world = mc.level; return; }
        if (mc.isPaused()) return;
        tick++;
        for(var id:new ArrayList<>(moving.keySet()))if(tick-moving.get(id).seen>40)stopMoving(id);
        pending.drain(tick).forEach(ModuleSoundClient::play);
        voices.values().forEach(list -> list.removeIf(v -> { if(tick>=v.stopAt){mc.getSoundManager().stop(v.sound);return true;}return tick - v.started > 20 && !mc.getSoundManager().isActive(v.sound); }));
        voices.values().removeIf(List::isEmpty);
    }
    private static void clear() { voices.values().forEach(list -> list.forEach(v -> Minecraft.getInstance().getSoundManager().stop(v.sound))); voices.clear(); pending.clear(); moving.clear(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); world = null; }
}
