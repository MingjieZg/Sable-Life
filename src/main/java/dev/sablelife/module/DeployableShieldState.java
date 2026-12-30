package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-side audience and visual lifetime for one module. */
final class DeployableShieldState {
    private static final int HEARTBEAT_TICKS = 10;

    private static final class Viewer {
        long seen;
        long sent;
    }

    private final UUID id = UUID.randomUUID();
    private final Map<ServerPlayer, Viewer> viewers = new HashMap<>();
    private PatternVisual visual;
    private long openedAt;
    private int revision;
    private SphericalShield sphere;

    boolean matches(VirtualModule module) {
        return visual==null || visual.pattern()==(int)module.value("shockPattern")-2;
    }

    void hold(ServerLevel level, HeartBlockEntity core, VirtualModule module, long now) {
        var current = currentVisual(core, module);
        if (visual == null) openedAt = now;
        var hold = new ShieldVisualPacket(current, ShieldVisualPacket.Phase.HOLD);
        sphere=SphericalShield.held(module)?SphericalShield.from(module):null;
        if (!(sphere==null ? hold.valid() : current.valid())) {
            close(level);
            return;
        }
        visual = current;
        boolean opened = now - openedAt >= ShieldVisualPacket.transitionTicks(current.speed());
        var sync = opened ? new ShieldVisualPacket(current, ShieldVisualPacket.Phase.SYNC) : hold;
        var close = new ShieldVisualPacket(current, ShieldVisualPacket.Phase.CLOSE);
        for (var player : level.players()) {
            if (!connected(player) || sphere==null && !canReceive(player)) continue;
            var viewer = viewers.get(player);
            if (!inRange(level, player, current)) {
                if (viewer != null) sendClose(player,close);
                continue;
            }
            if (viewer != null) viewer.seen = now;
            if ((viewer == null || now - viewer.sent >= HEARTBEAT_TICKS) && VisualBudget.allow(player, 1)) {
                boolean known = viewer != null && now - viewer.sent < ShieldVisualPacket.LEASE_TICKS;
                if(sphere==null)send(player, known ? hold : sync, module);
                else if(NetworkRegistry.hasChannel(player.connection,SphericalShield.State.TYPE.id()))
                    PacketDistributor.sendToPlayer(player,new SphericalShield.State(
                            new SphericalShield.Packet(current,sphere),known?hold.phase():sync.phase()));
                else if(!known) {
                    // Older peers only understand a timed effect. Never stack a birth on each heartbeat.
                    if(NetworkRegistry.hasChannel(player.connection,SphericalShield.Packet.TYPE.id()))
                        PacketDistributor.sendToPlayer(player,new SphericalShield.Packet(current,sphere));
                    else PacketDistributor.sendToPlayer(player,current);
                }
                if (viewer == null) {
                    viewer = new Viewer();
                    viewers.put(player, viewer);
                }
                viewer.seen = viewer.sent = now;
            }
        }
        viewers.values().removeIf(viewer -> viewer.seen != now);
    }

    private PatternVisual currentVisual(HeartBlockEntity core, VirtualModule module) {
        int authoredRevision = core.modules().revision();
        if (visual != null && !visual.follow() && revision == authoredRevision) return visual;
        revision = authoredRevision;
        var next = PatternVisual.create(core, module, null, id);
        if (visual == null || visual.follow() || next.follow() || !next.anchor().equals(visual.anchor())
                || next.startDistance() != visual.startDistance()) return next;
        // Appearance changes on a live Redstone Core leave the fixed world pose in place.
        return new PatternVisual(next.dimension(), id, next.anchor(), visual.point(), visual.normal(), visual.up(),
                next.startDistance(), next.size(), next.speed(), next.duration(), next.rgb(), next.pattern(),
                next.symbol(), false, next.range());
    }

    void close(ServerLevel level) {
        if (visual == null) return;
        if (level != null && level.getServer().isRunning()) {
            var close = new ShieldVisualPacket(visual, ShieldVisualPacket.Phase.CLOSE);
            // Release messages must survive visual-budget exhaustion.
            for (var player : level.players())
                if (viewers.containsKey(player)) sendClose(player,close);
        }
        visual = null;
        viewers.clear();
    }

    static void preview(ServerPlayer player, HeartBlockEntity core, VirtualModule module) {
        if (!connected(player))return;
        if(SphericalShield.held(module)){
            var effect=PatternVisual.create(core,module,null,UUID.randomUUID());
            if(effect.valid() && inRange(player.serverLevel(),player,effect) && VisualBudget.allow(player,1))
                PacketDistributor.sendToPlayer(player,new SphericalShield.State(
                        new SphericalShield.Packet(effect,SphericalShield.from(module)),ShieldVisualPacket.Phase.PREVIEW));
            return;
        }
        if (!canReceive(player)) return;
        var visual = PatternVisual.create(core, module, null, UUID.randomUUID());
        var preview = new ShieldVisualPacket(visual, ShieldVisualPacket.Phase.PREVIEW);
        if (preview.valid() && inRange(player.serverLevel(), player, visual) && VisualBudget.allow(player, 1))
            send(player, preview, module);
    }

    private static void send(ServerPlayer player, ShieldVisualPacket packet, VirtualModule module) {
        var grid = ShieldGrid.from(module);
        if (grid != null && NetworkRegistry.hasChannel(player.connection, ShieldGrid.Packet.TYPE.id()))
            PacketDistributor.sendToPlayer(player, new ShieldGrid.Packet(packet, grid));
        else PacketDistributor.sendToPlayer(player, packet);
    }

    private void sendClose(ServerPlayer player,ShieldVisualPacket close) {
        if (!connected(player))return;
        if(sphere==null){
            if(canReceive(player))PacketDistributor.sendToPlayer(player,close);
        } else if(NetworkRegistry.hasChannel(player.connection,SphericalShield.State.TYPE.id()))
            PacketDistributor.sendToPlayer(player,new SphericalShield.State(
                    new SphericalShield.Packet(close.visual(),sphere),close.phase()));
    }

    private static boolean connected(ServerPlayer player) {
        return player.connection!=null && player.connection.getConnection().isConnected();
    }

    private static boolean canReceive(ServerPlayer player) {
        var listener = player.connection;
        return connected(player)
                && NetworkRegistry.hasChannel(listener, ShieldVisualPacket.TYPE.id());
    }

    private static boolean inRange(ServerLevel level, ServerPlayer player, PatternVisual visual) {
        return SableBodyProbe.toWorld(level, player.position()).distanceToSqr(visual.point()) <= visual.range() * visual.range();
    }
}
