package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One lease per viewer. Position and animation are resolved locally, including between ticks. */
final class SpriteAudience {
    private final UUID id = UUID.randomUUID();
    private final Map<ServerPlayer,Long> sent = new HashMap<>();
    private AttachedVisual live, stop;

    static boolean supports(VirtualModule m) {
        return m.value("shockPattern")==SpriteVisual.PATTERN || m.value("shockPattern")==HeatHaze.PATTERN;
    }

    boolean matches(VirtualModule m) {
        return live==null || (live instanceof HeatHaze)==(m.value("shockPattern")==HeatHaze.PATTERN);
    }

    private static AttachedVisual create(ServerLevel level,UUID id,VirtualModule m,SpriteVisual.Phase phase) {
        var dimension=level.dimension().location();
        if (m.value("shockPattern")==HeatHaze.PATTERN)
            return new HeatHaze(dimension,id,m.anchors().getFirst(),(float)m.value("heatWidth"),
                    (float)m.value("heatHeight"),(float)m.value("heatDepth"),
                    (float)m.value("visualSpeed"),(float)m.value("shockDistortion"),(float)m.value("shockRange"),phase);
        return SpriteVisual.create(dimension,id,m,phase);
    }

    private float height;
    private int revision;
    private long nextScan;

    void hold(ServerLevel level, HeartBlockEntity core, VirtualModule module, long now) {
        boolean changed = live == null || revision != core.modules().revision() || !live.anchor().equals(module.anchors().getFirst());
        if (!changed && now < nextScan) return;
        nextScan = now + 5;
        if (changed) {
            var next = create(level,id,module,SpriteVisual.Phase.HOLD);
            if (!next.valid()) { close(level); return; }
            revision = core.modules().revision();
            float nextHeight = (float)module.value("spriteHeight");
            changed = !next.equals(live) || height != nextHeight;
            height = nextHeight;
            live = next;
            stop = live.close();
        }
        var body = live.anchor().body(core);
        if (body == null || body.isRemoved()) { close(level); return; }
        var origin = body.logicalPose().transformPosition(live.localPoint(body));
        sent.keySet().removeIf(p -> p.serverLevel()!=level || !canReceive(p,live));
        for (var player : level.players()) {
            if (!canReceive(player,live)) continue;
            if (!near(player,origin,live.range())) {
                if (sent.remove(player)!=null) PacketDistributor.sendToPlayer(player,stop);
                continue;
            }
            var last = sent.get(player);
            if ((changed || last==null || now-last>=25) && VisualBudget.allow(player,1)) {
                send(player,live,height);
                sent.put(player,now);
            }
        }
    }

    void close(ServerLevel level) {
        if (live!=null && level!=null && level.getServer().isRunning()) {
            for (var player : sent.keySet())
                if (player.serverLevel()==level && canReceive(player,live)) PacketDistributor.sendToPlayer(player,stop);
        }
        live = stop = null;
        sent.clear();
    }

    static void preview(ServerPlayer player, HeartBlockEntity core, VirtualModule module) {
        var packet = create(player.serverLevel(),module.id(),module,SpriteVisual.Phase.PREVIEW);
        if (!canReceive(player,packet)) return;
        var body = packet.anchor().body(core);
        if (body!=null && !body.isRemoved() && packet.valid()
                && near(player,body.logicalPose().transformPosition(packet.localPoint(body)),packet.range()) && VisualBudget.allow(player,1))
            send(player,packet,(float)module.value("spriteHeight"));
    }

    private static void send(ServerPlayer player, AttachedVisual packet, float height) {
        if (packet instanceof SpriteVisual sprite && height != sprite.size() && NetworkRegistry.hasChannel(player.connection,SpriteVisual.Rectangle.TYPE.id()))
            PacketDistributor.sendToPlayer(player,new SpriteVisual.Rectangle(sprite,height));
        else PacketDistributor.sendToPlayer(player,packet);
    }

    private static boolean near(ServerPlayer player, Vec3 origin, double range) {
        return SableBodyProbe.toWorld(player.serverLevel(),player.position()).distanceToSqr(origin)<=range*range;
    }

    private static boolean canReceive(ServerPlayer player,AttachedVisual packet) {
        var connection = player.connection;
        return connection!=null && connection.getConnection().isConnected()
                && NetworkRegistry.hasChannel(connection,packet.type().id());
    }
}
