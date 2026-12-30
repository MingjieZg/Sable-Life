package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.sound.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

/** Cosmetic only. Follow vanilla tracking for entities and predict straight slash motion. */
@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class FlightAudioClient {
    private static final int FLIGHT_LIMIT=24, PASS_LIMIT=12;
    private static final ProjectileAudio[] mixes=new ProjectileAudio[FlightPacket.SLOTS];
    private static final Map<Integer,Track> tracks=new LinkedHashMap<>();
    private static final List<Voice> loops=new ArrayList<>(), passes=new ArrayList<>();
    private static final PriorityQueue<Cue> delayed=new PriorityQueue<>(Comparator.comparingLong(Cue::due));
    private static final PriorityQueue<Cue> nearest=new PriorityQueue<>(Comparator.comparingDouble(Cue::distance).reversed());
    private static ClientLevel level;
    private static long tick;
    private static Vec3 ear=Vec3.ZERO;

    private record Cue(Track track, SoundTimeline.Row row, Vec3 point, long due, double distance) {}
    private static final class Track {
        final ProjectileAudio mix;
        final Vec3 step;
        final long start;
        Vec3 point;
        int missing;
        boolean passed;
        double traveled;
        Track(FlightPacket p, ProjectileAudio mix) {
            this.mix=mix;
            point=p.point();
            step=p.step();
            // Ignore flyby layers sent for linear slashes by older servers.
            passed=p.source()<0;
            // The next client tick is the first playback sample, including one-tick rows.
            start=tick+1-p.age();
        }
        void move(Vec3 next) {
            if (!passed && !mix.flyby().isEmpty()) {
                Vec3 hit=mix.pass(point,next,ear,traveled);
                if (traveled < ProjectileAudio.MIN_FLYBY_TRAVEL) traveled+=point.distanceTo(next);
                if (hit!=null) {
                    passed=true;
                    for (var r:mix.flyby()) {
                        if (delayed.size()>=512) break;
                        delayed.add(new Cue(null,r,hit,tick+r.start(),hit.distanceToSqr(ear)));
                    }
                }
            }
            point=next;
        }
    }
    public static void receive(FlightPacket packet) {
        // A definition can arrive during a level transition. The dictionary belongs to the connection.
        if (packet.definition()!=null) mixes[packet.slot()]=packet.definition();
        var mc=Minecraft.getInstance();
        if (level!=mc.level) reset(mc.level);
        if (level==null || mc.player==null) return;
        int id=packet.source();
        if (packet.stop()) {
            var track=tracks.remove(id);
            if (track!=null) {
                ear=SableBodyProbe.toWorld(level,mc.player.getEyePosition());
                track.move(packet.point());
                loops.removeIf(v -> v.track==track && v.release());
            }
            return;
        }
        var mix=mixes[packet.slot()];
        if (mix!=null && tracks.size()<4096) tracks.put(id,new Track(packet,mix));
    }
    private static void offer(Track track,SoundTimeline.Row row,Vec3 point,long due,int limit) {
        double d=point.distanceToSqr(ear);
        if (d>=row.radius()*row.radius()) return;
        if (nearest.size()>=limit) {
            if (nearest.peek().distance<=d) return;
            nearest.poll();
        }
        nearest.add(new Cue(track,row,point,due,d));
    }
    private static void play(List<Voice> active, int limit) {
        var manager=Minecraft.getInstance().getSoundManager();
        if (active==loops) {
            for (var v:active) v.keep=false;
            nearest.removeIf(c -> {
                for (var v:active) if (v.track==c.track && v.row==c.row) {
                    v.keep=true;
                    return true;
                }
                return false;
            });
            active.removeIf(v -> !v.keep && v.release());
        }
        while (!nearest.isEmpty()) {
            var cue=nearest.poll();
            if (active.size()>=limit) {
                Voice far=Collections.max(active,Comparator.comparingDouble(v->v.point().distanceToSqr(ear)));
                if (far.point().distanceToSqr(ear)<=cue.distance) continue;
                far.release();
                active.remove(far);
            }
            var sound=new Voice(cue);
            manager.play(sound);
            active.add(sound);
        }
    }
    @SubscribeEvent public static void update(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (level!=mc.level) reset(mc.level);
        if (mc.player==null || level==null || mc.isPaused()) return;
        tick++;
        if (tracks.isEmpty() && delayed.isEmpty() && loops.isEmpty() && passes.isEmpty()) return;
        ear=SableBodyProbe.toWorld(level,mc.player.getEyePosition());
        for (var it=tracks.entrySet().iterator();it.hasNext();) {
            var entry=it.next();
            var track=entry.getValue();
            int id=entry.getKey();
            if (id<0) {
                if (tick-track.start>12000) {it.remove();continue;}
                track.move(track.point.add(track.step));
            } else {
                var e=level.getEntity(id);
                if (e==null || e.isRemoved()) {
                    if (++track.missing>4) it.remove();
                    continue;
                }
                track.missing=0;
                track.move(e.position());
            }
            for (var row:track.mix.flight()) {
                long due=track.start+row.start();
                if (tick<due) continue;
                if (row.duration()==0 || tick-due<row.duration()) offer(track,row,track.point,due,FLIGHT_LIMIT);
            }
        }
        play(loops,FLIGHT_LIMIT);
        passes.removeIf(v -> v.isStopped() || tick-v.start>4 && !mc.getSoundManager().isActive(v));
        while (!delayed.isEmpty() && delayed.peek().due<=tick) {
            var cue=delayed.poll();
            offer(null,cue.row,cue.point,tick,PASS_LIMIT);
        }
        play(passes,PASS_LIMIT);
    }
    private static final class Voice extends AbstractTickableSoundInstance {
        final SoundTimeline.Row row;
        final Track track;
        final Vec3 at;
        final long start;
        boolean keep;
        Voice(Cue c) {
            super(SoundEvent.createVariableRangeEvent(ResourceLocation.parse(c.row.sound())), SoundSource.HOSTILE, RandomSource.create());
            row=c.row; track=c.track; at=c.point; start=c.due;
            looping=track!=null;
            pitch=row.pitch();
            attenuation=Attenuation.NONE;
            tick();
        }
        Vec3 point() { return track==null ? at : track.point; }
        boolean release() { Minecraft.getInstance().getSoundManager().stop(this);stop();return true; }
        @Override public void tick() {
            Vec3 p=point();
            x=p.x; y=p.y; z=p.z;
            float gain=SoundFade.gain(FlightAudioClient.tick-start,row.duration(),row.fade());
            if (gain<=0) {stop();return;}
            volume=row.volume()*gain*(float)Math.max(0,1-p.distanceTo(ear)/row.radius());
        }
    }
    private static void reset(ClientLevel next) {
        for (var v:loops) v.release();
        for (var v:passes) v.release();
        tracks.clear(); loops.clear(); passes.clear(); delayed.clear(); nearest.clear();
        level=next;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
        Arrays.fill(mixes,null);
    }
}
