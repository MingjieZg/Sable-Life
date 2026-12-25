package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Per-core listening state. Neither a target entity nor a combat order is retained. */
final class SoundSensor {
    static final String TYPE = "sound_sensor";
    private static final class Memory {
        Vec3 point;
        long expires, pulseEnd, ready;
        boolean arrived;
        // The sensor cache and all investigation state are invalidated together on module edits.
        final VirtualModule sensor;
        final Set<VirtualModule> following = new HashSet<>();

        Memory(VirtualModule sensor) { this.sensor = sensor; }
    }

    private final Map<UUID,Memory> heard = new HashMap<>();
    private List<VirtualModule> sensors;
    private HeartBlockEntity owner;
    private Vec3 center;
    private double maxRadiusSquared;
    private long lastTick = Long.MIN_VALUE;
    private boolean transmitting, warned;

    void warn(Throwable failure) {
        if (warned) return;
        warned = true;
        com.mojang.logging.LogUtils.getLogger().warn("Sound Sensor could not process an event for core {}",
                owner == null ? null : owner.getBlockPos(),failure);
    }

    void clear() {
        if (owner != null) {
            SoundEventsBridge.remove(this, owner);
            if (transmitting) owner.wireless().programOutputs(TYPE, Map.of());
        }
        owner = null;
        sensors = null;
        forget();
        lastTick = Long.MIN_VALUE;
    }

    // The wireless master already withdrew the outputs. Keep listeners ready
    // for new events even if the master is re-enabled in the same tick.
    void forget() {
        transmitting = false;
        heard.clear();
    }

    void hear(ServerLevel level, LivingEntity source, Vec3 point, int bit, String id) {
        if (owner == null || owner.getLevel() != level || owner.isRemoved() || !owner.operational()
                || !owner.wireless().master() || center == null) return;
        double distance = center.distanceToSqr(point);
        if (!(distance <= maxRadiusSquared)) return;
        long now = level.getGameTime();
        for (var sensor : sensors) {
            double range = sensor.value("hearRange");
            if (distance > range * range || !SoundCategories.accepts(sensor,bit,id) || !HeartModules.triggered(sensor,owner)) continue;
            int filter = (int)sensor.value("hearWho");
            if (filter != 0 && (source==null || owner.relations().isOwner(source) != (filter == 1))) continue;
            var memory = heard.computeIfAbsent(sensor.id(), ignored -> new Memory(sensor));
            if (now < memory.ready) continue;
            memory.point = point;
            memory.arrived = false;
            memory.expires = now + (long)sensor.value("hearMemory");
            // Events can arrive on either side of this core's tick.
            long firstOutput = lastTick == now ? now + 1 : now;
            memory.pulseEnd = firstOutput + (long)sensor.value("hearPulse");
            memory.ready = now + (long)sensor.value("hearCooldown");
        }
    }

    Vec3 point(HeartBlockEntity heart, UUID id) {
        if (owner != heart || id == null || !heart.wireless().master()) return null;
        var memory = heard.get(id);
        if (memory == null || heart.getLevel().getGameTime() >= memory.expires) return null;
        var sensor = memory.sensor;
        return HeartModules.triggered(sensor,heart) ? memory.point : null;
    }

    // A live signal may start a trip. Only modules already investigating can keep
    // using its destination after expiry. Never extend the channel or raw memory.
    Vec3 destination(HeartBlockEntity heart, VirtualModule module, boolean follow) {
        var id = module.soundLinkId();
        var memory = heard.get(id);
        if (owner != heart || memory == null || memory.arrived || !heart.wireless().master()) return null;
        var sensor = memory.sensor;
        if (!HeartModules.triggered(sensor,heart)) return null;
        if (heart.getLevel().getGameTime() >= memory.expires
                && (!follow || !memory.following.contains(module))) return null;
        if (follow) memory.following.add(module);
        return memory.point;
    }

    // Only the sensor's own output starts a self-sustaining investigation.
    // External gates (redstone, other channels, Move Set) remain authoritative.
    boolean continuing(HeartBlockEntity heart, VirtualModule module) {
        if (owner != heart || !heart.wireless().master()) return false;
        var id = module.soundLinkId();
        var memory = heard.get(id);
        if (memory == null || !memory.following.contains(module)) return false;
        var sensor = memory.sensor;
        return sensor.value("sensorPower") > 0
                && sensor.value("sensorChannel") == module.value("channel")+1
                && "ready".equals(ModuleHealthPhase.channelStatus(sensor,heart,"sensorChannel"))
                && HeartModules.triggered(sensor,heart);
    }

    void finish(VirtualModule module, Vec3 reached) {
        var memory = heard.get(module.soundLinkId());
        if (memory == null) return;
        memory.following.remove(module);
        if (reached != null && reached.equals(memory.point)) {
            memory.arrived = true;
            memory.following.clear();
        }
    }

    void tick(HeartBlockEntity heart, List<VirtualModule> modules) {
        if (sensors == null) sensors = modules.stream().filter(m -> TYPE.equals(m.type())).toList();
        if (sensors.isEmpty() || !(heart.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (lastTick == now) return;
        lastTick = now;
        if (owner == null) {
            owner = heart;
            double radius = sensors.stream().mapToDouble(m -> m.value("hearRange")).max().orElse(0);
            maxRadiusSquared = radius * radius;
            SoundEventsBridge.listen(this, level, sensors.stream().anyMatch(m -> ((int)m.value(SoundCategories.KEY)&SoundCategories.MODE)!=0));
        }
        center = ModuleArena.corePosition(heart);
        if (heard.isEmpty() && !transmitting) return;
        var outputs = new HashMap<Integer,Integer>();
        var trace = new HashMap<UUID,Map<Integer,Integer>>();
        for (var sensor : sensors) {
            var memory = heard.get(sensor.id());
            if (memory == null) continue;
            if (!memory.following.isEmpty()) {
                memory.following.removeIf(linked -> !linked.usesSound()
                        || !sensor.id().equals(linked.soundLinkId()) || !HeartModules.triggered(linked,heart));
                if (center.distanceToSqr(memory.point) <= .25 && memory.following.stream()
                        .noneMatch(linked -> linked.type().equals("linear_movement"))) {
                    memory.arrived = true;
                    memory.following.clear();
                }
            }
            if (!heart.wireless().master() || !HeartModules.triggered(sensor,heart)
                    || (memory.following.isEmpty() && now >= Math.max(memory.ready,Math.max(memory.expires,memory.pulseEnd)))) {
                heard.remove(sensor.id());
                continue;
            }
            long until = sensor.value("hearOutput") == 0 ? memory.expires : memory.pulseEnd;
            if (now >= until || !"ready".equals(ModuleHealthPhase.channelStatus(sensor,heart,"sensorChannel"))) continue;
            int channel = (int)sensor.value("sensorChannel") - 1;
            int power = (int)sensor.value("sensorPower");
            outputs.merge(channel,power,Math::max);
            ChannelDiagnostics.record(trace,sensor.id(),channel,power);
        }
        if (transmitting || !outputs.isEmpty()) heart.wireless().programOutputs(TYPE,outputs,trace);
        transmitting = !outputs.isEmpty();
    }
}
