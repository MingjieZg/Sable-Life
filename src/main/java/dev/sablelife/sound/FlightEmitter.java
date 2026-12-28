package dev.sablelife.sound;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.HashSet;
import java.util.Set;

/** Only allocated for configured projectiles. Tracking can begin before a missile launches. */
public final class FlightEmitter {
    private final Set<ServerPlayer> tracking = new HashSet<>();
    private final ProjectileAudio mix;
    private boolean launched;
    private int launchTick;

    private FlightEmitter(ProjectileAudio mix, boolean launched) {
        this.mix=mix;
        this.launched=launched;
    }
    public static FlightEmitter of(ProjectileAudio mix, boolean launched) {
        return mix.silent() ? null : new FlightEmitter(mix,launched);
    }
    public void save(net.minecraft.nbt.CompoundTag tag) { mix.save(tag); }
    public void watch(ServerPlayer player, Entity e) {
        if (FlightPacket.supported(player) && tracking.add(player) && launched)
            FlightPacket.start(player,e.getId(),e.position(),Vec3.ZERO,Math.max(0,e.tickCount-launchTick),mix);
    }
    public void launch(Entity e) {
        if (launched) return;
        launched=true;
        launchTick=e.tickCount;
        for (var p:tracking) FlightPacket.start(p,e.getId(),e.position(),Vec3.ZERO,0,mix);
    }
    public void leave(ServerPlayer p,Entity e) {
        if (tracking.remove(p) && launched) PacketDistributor.sendToPlayer(p,FlightPacket.end(e.getId(),e.position()));
    }
    public void impact(Entity e,Vec3 point) {
        if (launched) for (var p:tracking) PacketDistributor.sendToPlayer(p,FlightPacket.end(e.getId(),point));
        tracking.clear();
    }
}
