package dev.sablelife.module;

import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ModuleLightSource {
    static final String TIMELINE = "lightTimeline";
    static final int WARM_WHITE = 0xFFC788;

    private final Map<UUID, ActiveLight> active = new HashMap<>();
    private ServerLevel level;

    private static final class ActiveLight {
        final Set<ServerPlayer> viewers = new HashSet<>();
        LightSourceState state;
        int revision = Integer.MIN_VALUE;
        long nextSend;
        long started;
    }

    void tick(HeartBlockEntity core, List<VirtualModule> modules) {
        if (modules.isEmpty() && active.isEmpty()) return;
        if (!(core.getLevel() instanceof ServerLevel world)) return;
        level = world;
        long tick = world.getGameTime();
        for (var module : modules) {
            int brightness = (int) module.value("lightBrightness");
            if (brightness == 0 || !(module.value("displayAlways") == 1
                    ? module.enabled() && HeartModules.status(module, core).equals("valid")
                    : HeartModules.triggered(module, core))) {
                stop(module.id());
                continue;
            }
            var mark = module.anchors().getFirst();
            var body = mark.body(core);
            if (body == null) {
                stop(module.id());
                continue;
            }
            var light = active.computeIfAbsent(module.id(), id -> {
                var created = new ActiveLight();
                created.started = tick;
                return created;
            });
            if (light.state == null || light.revision != core.modules().revision()) {
                int mode = (int) module.value("lightMode");
                var timeline = mode == 2 ? LightTimeline.decode(module.text(TIMELINE)) : LightTimeline.DEFAULT;
                if (light.state != null && (mode != light.state.mode() || !timeline.equals(light.state.timeline())))
                    light.started = tick;
                var next = state(world, module, mark, body, light.started, brightness, mode, timeline);
                if (!next.equals(light.state)) light.nextSend = tick;
                light.state = next;
                light.revision = core.modules().revision();
            }
            if (tick >= light.nextSend) {
                publish(world, light, body.logicalPose().transformPosition(light.state.position()));
                // Spread periodic updates for lamps that switch on in the same tick.
                light.nextSend = tick + LightSourceState.UPDATE_PERIOD
                        + Math.floorMod(module.id().hashCode(), 5);
            }
        }
    }

    void retain(List<VirtualModule> modules) {
        if (active.isEmpty()) return;
        var remaining = new HashSet<UUID>();
        for (var module : modules) remaining.add(module.id());
        for (var id : List.copyOf(active.keySet())) if (!remaining.contains(id)) stop(id);
    }

    private static LightSourceState state(ServerLevel world, VirtualModule module, ModuleAnchor mark, SubLevel body,
                                          long start, int brightness, int mode, LightTimeline timeline) {
        var local = mark.position(body).getCenter().relative(mark.face(), .6);
        return new LightSourceState(world.dimension().location(), module.id(), mark.bodyId(), local,
                start, brightness, (float) module.value("lightRadius"), mode, rgb(module),
                (int) module.value("lightBlinkPeriod"), module.value("lightLoop") != 0, timeline);
    }

    static int preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule module, long start) {
        var mark = module.anchors().getFirst();
        int mode = (int) module.value("lightMode");
        var timeline = mode == 2 ? LightTimeline.decode(module.text(TIMELINE)) : LightTimeline.DEFAULT;
        var light = state(player.serverLevel(), module, mark, mark.body(heart), start,
                (int) module.value("lightBrightness"), mode, timeline);
        if (canReceive(player) && NetworkRegistry.hasChannel(player.connection, LightSourceState.Preview.TYPE.id()))
            PacketDistributor.sendToPlayer(player, new LightSourceState.Preview(light));
        return light.colorAt(player.serverLevel().getGameTime());
    }

    private static int rgb(VirtualModule module) {
        var rgb = ModuleColors.vector(module, "lightColor");
        return Math.round(rgb.x * 255) << 16 | Math.round(rgb.y * 255) << 8 | Math.round(rgb.z * 255);
    }

    private static void publish(ServerLevel world, ActiveLight light, Vec3 position) {
        double limit = LightSourceState.VIEW_RANGE * LightSourceState.VIEW_RANGE;
        if (!light.viewers.isEmpty()) {
            var stop = LightSourceState.stopped(light.state.dimension(), light.state.id());
            light.viewers.removeIf(player -> {
                if (player.serverLevel() != world || player.isRemoved()) return true;
                if (player.distanceToSqr(position) <= limit) return false;
                if (canReceive(player)) PacketDistributor.sendToPlayer(player, stop);
                return true;
            });
        }
        var legacy = light.state.legacyPacket();
        var extended = legacy == light.state ? null : new LightSourceState.Extended(light.state);
        for (var player : world.players()) {
            if (player.distanceToSqr(position) > limit || !canReceive(player)) continue;
            if (extended != null && NetworkRegistry.hasChannel(player.connection, LightSourceState.Extended.TYPE.id()))
                PacketDistributor.sendToPlayer(player, extended);
            else
                PacketDistributor.sendToPlayer(player, legacy);
            light.viewers.add(player);
        }
    }

    private static boolean canReceive(ServerPlayer player) {
        var listener = player.connection;
        if (listener == null || player.isRemoved()) return false;
        // Fake players can have a listener without an underlying Netty channel.
        var connection = listener.getConnection();
        return connection != null && connection.channel() != null && connection.isConnected()
                && NetworkRegistry.hasChannel(listener, LightSourceState.TYPE.id());
    }

    private void stop(UUID id) {
        var light = active.remove(id);
        if (light == null || level == null || light.viewers.isEmpty()) return;
        var packet = LightSourceState.stopped(level.dimension().location(), id);
        for (var player : light.viewers) {
            if (player.serverLevel() == level && !player.isRemoved() && canReceive(player))
                PacketDistributor.sendToPlayer(player, packet);
        }
    }

    void clear() {
        for (var id : List.copyOf(active.keySet())) stop(id);
        level = null;
    }
}
