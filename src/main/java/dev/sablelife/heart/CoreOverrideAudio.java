package dev.sablelife.heart;

import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Runtime observation for one lease. Reloading saved entries does not replay missed cues. */
final class CoreOverrideAudio {
    private static final int WARNING_LEAD_TICKS = 3 * 20;
    private long lastActiveTick = Long.MIN_VALUE;
    private boolean warned;

    void observe(ServerLevel level, CoreOverride.Lease lease, long now) {
        long previous = lastActiveTick;
        lastActiveTick = now;
        if (warned || previous != now - 1 || now != lease.expiresAt() - WARNING_LEAD_TICKS) return;
        warned = true;

        var operator = level.getServer().getPlayerList().getPlayer(lease.player());
        if (operator == null || operator.connection == null || operator.isRemoved()) return;
        var point = SableBodyProbe.toWorld(operator.level(), operator.position());
        operator.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_BELL, SoundSource.PLAYERS,
                point.x, point.y, point.z, .75F, 1.3F, operator.getRandom().nextLong()));
    }

    void finish(ServerLevel level, HeartBlockEntity core, CoreOverride.Lease lease, long now, boolean stopped) {
        if (now > lease.expiresAt()) return;
        boolean recentlyActive = lastActiveTick == now || lastActiveTick == now - 1;
        if (!recentlyActive && !(stopped && now < lease.expiresAt())) return;
        var point = worldCorePosition(level, core);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, .65F, .65F);
    }

    static void lock(ServerLevel level, HeartBlockEntity core, @Nullable Vec3 hit) {
        var point = hit != null && Double.isFinite(hit.lengthSqr()) ? hit : worldCorePosition(level, core);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, .8F, .95F);
    }

    private static Vec3 worldCorePosition(ServerLevel level, HeartBlockEntity core) {
        return SableBodyProbe.toWorld(level, core.getBlockPos().getCenter());
    }
}
