package dev.sablelife.module;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.heart.HeartBlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.sound.SoundTimeline;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class ModuleAudio {
    public static void play(ServerLevel level,VirtualModule module,String key,Vec3 point){ play(level,module.audioId(),module.soundTimeline(key),point); }
    static void playMarked(ServerLevel level, HeartBlockEntity heart, VirtualModule module, String key, Vec3 point) {
        // Independent emitters cannot inherit the template's marker.
        var body = module.emitter() == null && !module.anchors().isEmpty() ? module.anchors().getFirst().body(heart) : null;
        playAttached(level, module, key, point, body);
    }

    static void playAttached(ServerLevel level, VirtualModule module, String key, Vec3 point, SubLevel body) {
        if (point == null) return;
        play(level, module.audioId(), module.soundTimeline(key), point, null, AttachedSound.Anchor.capture(body, point));
    }

    public static void play(ServerLevel level, UUID id, SoundTimeline timeline, Vec3 point) {
        playExcept(level, id, timeline, point, null);
    }
    public static void playExcept(ServerLevel level, UUID id, SoundTimeline timeline, Vec3 point, UUID excludedPlayer) {
        play(level, id, timeline, point, excludedPlayer, null);
    }

    private static void play(ServerLevel level, UUID id, SoundTimeline timeline, Vec3 point, UUID excludedPlayer,
                             AttachedSound.Anchor anchor) {
        for (var row : timeline.rows()) {
            if (!row.enabled() || row.volume() <= 0) continue;
            var cue = new ModuleNetworking.ModuleSound(id, row.sound(), false, point, row.volume(), row.pitch(),
                    row.radius(), row.start(), row.duration(), row.fade(), timeline.authored());
            var attached = anchor == null ? null : new AttachedSound(cue, level.dimension().location(), anchor);
            for (var player : level.players()) {
                if (excludedPlayer != null && excludedPlayer.equals(player.getUUID())) continue;
                if (SableBodyProbe.toWorld(level, player.position()).distanceToSqr(point) > row.radius() * row.radius()) continue;
                var listener = player.connection;
                if (attached != null && listener != null && listener.getConnection() != null
                        && listener.getConnection().channel() != null && NetworkRegistry.hasChannel(listener, AttachedSound.TYPE.id()))
                    PacketDistributor.sendToPlayer(player, attached);
                else PacketDistributor.sendToPlayer(player, cue);
            }
        }
    }
    public static void stop(ServerLevel level,UUID id){for(var player:level.players())net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,new ModuleNetworking.ModuleSound(id,"",true,Vec3.ZERO,0,1,0,0,0,true));}

    public static void play(ServerLevel level, UUID id, String sound, Vec3 point, double volume, double radius) {
        if (sound.isEmpty() || volume <= 0) return;
        for (var player : level.players()) if (player.position().distanceToSqr(point) <= radius * radius)
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                new ModuleNetworking.ModuleSound(id, sound, false, point, (float) volume, 1, (float) radius));
    }
}
