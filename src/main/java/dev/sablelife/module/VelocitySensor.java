package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import java.util.*;

/** Shared motion samples per marked body. Samples keep only pose and speed data, never rigid body handles. */
final class VelocitySensor {
    private static final String TYPE = "velocity_sensor";
    private static final Vec3 X = new Vec3(1,0,0), Y = new Vec3(0,1,0), Z = new Vec3(0,0,1);
    private final Map<UUID, Sample> samples = new HashMap<>();
    private final Map<UUID, Window> windows = new HashMap<>();
    private final Set<UUID> warned = new HashSet<>();
    private List<VirtualModule> sensors;
    private HeartBlockEntity owner;
    private long lastTick = Long.MIN_VALUE;

    void clear() {
        if (owner != null) owner.wireless().programOutputs(TYPE, Map.of());
        owner = null;
        sensors = null;
        lastTick = Long.MIN_VALUE;
        samples.clear();
        windows.clear();
        warned.clear();
    }

    void tick(HeartBlockEntity heart, List<VirtualModule> modules) {
        if (sensors == null) sensors = modules.stream().filter(m -> TYPE.equals(m.type())).toList();
        if (sensors.isEmpty()) return;
        long now = heart.getLevel().getGameTime();
        if (now == lastTick) return;
        lastTick = now;
        owner = heart;
        var outputs = new HashMap<Integer,Integer>();
        var trace = new HashMap<UUID,Map<Integer,Integer>>();
        for (var m : sensors) {
            try {
                if (!heart.wireless().master() || !HeartModules.triggered(m,heart)) continue;
                int speedChannel = readyChannel(m,heart,"velEnabled","sensorChannel");
                int distanceChannel = readyChannel(m,heart,"velDisplacement","dispChannel");
                if (speedChannel < 0 && distanceChannel < 0) continue;
                var frame = PhysicsModuleSupport.frame(heart,m);
                if (frame == null) continue;
                var body = frame.body();
                var sample = samples.computeIfAbsent(body.getUniqueId(), id -> new Sample());
                sample.update(body,frame.rotation(),now);
                if (speedChannel >= 0 && sample.velocity != null)
                    emit(outputs,trace,m.id(),speedChannel,strength(m,frame,sample.velocity,sample.turn));
                if (distanceChannel >= 0) {
                    Vec3 point = PhysicsModuleSupport.origin(frame);
                    if (sample.position == null || !Double.isFinite(point.lengthSqr())) continue;
                    var window = windows.computeIfAbsent(m.id(), id -> new Window());
                    var delta = window.push(now, body.getUniqueId(), frame.point(), point,
                            (int)m.value("dispTime"), sample.velocity != null);
                    if (delta != null)
                        emit(outputs,trace,m.id(),distanceChannel,displacementStrength(m,delta));
                }
            } catch (RuntimeException | LinkageError failure) {
                if (warned.add(m.id())) LogUtils.getLogger().warn("Velocity sensor {} at {} could not sample its mark",m.id(),heart.getBlockPos(),failure);
            }
        }
        if (!windows.isEmpty()) windows.values().removeIf(w -> w.tick != now);
        samples.values().removeIf(s -> s.tick != now);
        heart.wireless().programOutputs(TYPE,outputs,trace);
    }

    private static int readyChannel(VirtualModule m, HeartBlockEntity heart, String toggle, String key) {
        if (m.value(toggle) != 1) return -1;
        int number = (int)m.value(key);
        return "ready".equals(ModuleHealthPhase.channelStatus(number,heart)) ? number - 1 : -1;
    }

    private static void emit(Map<Integer,Integer> outputs, Map<UUID,Map<Integer,Integer>> trace,
                             UUID id, int channel, int power) {
        if (power <= 0) return;
        outputs.merge(channel,power,Math::max);
        ChannelDiagnostics.record(trace,id,channel,power);
    }

    // Each sensor needs its own uninterrupted trigger history, even on a shared body.
    static final class Window {
        long tick = Long.MIN_VALUE;
        private UUID body;
        private Vec3 mark;
        private Vec3[] history;
        private int cursor, count;

        Vec3 push(long now, UUID id, Vec3 local, Vec3 world, int ticks, boolean continuous) {
            if (ticks < 1 || ticks > 200) return null;
            if (history == null || history.length != ticks) {
                history = new Vec3[ticks];
                continuous = false;
            }
            if (!continuous || now != tick + 1 || !id.equals(body) || !local.equals(mark)) {
                count = cursor = 0;
                body = id;
                mark = local;
            }
            tick = now;
            Vec3 previous = history[cursor];
            history[cursor] = world;
            cursor = (cursor + 1) % ticks;
            if (count < ticks) {
                count++;
                return null;
            }
            return world.subtract(previous);
        }
    }

    private static final class Sample {
        long tick = Long.MIN_VALUE;
        Vec3 position, velocity;
        Quaterniond rotation;
        double turn;

        void update(ServerSubLevel body, Quaterniond nextRotation, long now) {
            if (tick == now) return;
            var p = body.logicalPose().position();
            var next = new Vec3(p.x(),p.y(),p.z());
            velocity = null;
            if (position != null && now == tick + 1 && nextRotation.isFinite()) {
                var step = next.subtract(position);
                var v = body.latestLinearVelocity;
                // Forced travel can change the pose with zero native velocity.
                // Large jumps only count if the physics engine reports matching high speed.
                Vec3 nativeSpeed = v.isFinite() ? new Vec3(v.x,v.y,v.z) : Vec3.ZERO;
                var measured = step.scale(MoveMotion.TICKS_PER_SECOND);
                if (MoveMotion.trackedStep(step)) {
                    velocity = nativeSpeed.lengthSqr() > measured.lengthSqr() ? nativeSpeed : measured;
                } else if (nativeSpeed.dot(measured) >= .8 * measured.lengthSqr()) {
                    velocity = nativeSpeed;
                }
                turn = MoveMotion.turnRate(rotation,nextRotation,body.latestAngularVelocity);
            }
            position = nextRotation.isFinite() && Double.isFinite(next.lengthSqr()) ? next : null;
            rotation = nextRotation;
            tick = now;
        }
    }

    static int strength(VirtualModule m, PhysicsModuleSupport.Frame frame, Vec3 velocity, double turn) {
        int index = (int)m.value("velAxis");
        double speed;
        if (index == 0) speed = velocity.length();
        else if (index == 7) speed = turn;
        else {
            double component = velocity.dot(axis(frame,index));
            int direction = (int)m.value("velDirection");
            if (direction == 1 && component < 0 || direction == 2 && component > 0) return 0;
            speed = Math.abs(component);
        }
        return output(m.value("sensorPower"), speed, m.value("velLimit"), m.value("velCompare") == 1,
                m.value("velOutput"), m.value("velFull"));
    }

    static int displacementStrength(VirtualModule m, Vec3 delta) {
        double distance = switch ((int)m.value("dispAxis")) {
            case 0 -> delta.length();
            case 1 -> delta.horizontalDistance();
            case 2 -> Math.abs(delta.y);
            default -> Double.NaN;
        };
        return output(m.value("dispPower"), distance, m.value("dispLimit"), m.value("dispCompare") == 0,
                m.value("dispOutput"), m.value("dispFull"));
    }

    private static int output(double fixed, double value, double threshold, boolean below,
                              double mode, double full) {
        if (!Double.isFinite(value) || (below ? value > threshold : value < threshold)) return 0;
        if (mode == 0) return (int)fixed;
        return (int)Math.round(15 * Math.min(1, value / full));
    }

    private static Vec3 axis(PhysicsModuleSupport.Frame frame, int index) {
        return switch (index) {
            case 1 -> X;
            case 2 -> Y;
            case 3 -> Z;
            case 4 -> frame.right();
            case 5 -> frame.up();
            case 6 -> frame.forward();
            default -> throw new IllegalArgumentException("Unexpected velocity axis " + index);
        };
    }

    static List<Vec3> directions(PhysicsModuleSupport.Frame frame, VirtualModule m) {
        int index = (int)m.value("velAxis");
        if (m.value("velEnabled") == 0 || index == 0 || index == 7) return List.of();
        var a = axis(frame,index);
        return switch ((int)m.value("velDirection")) {
            case 1 -> List.of(a);
            case 2 -> List.of(a.reverse());
            default -> List.of(a,a.reverse());
        };
    }

    static void preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule m) {
        var frame = PhysicsModuleSupport.frame(heart,m);
        if (frame == null) return;
        PhysicsModuleSupport.previewBody(player,frame,0x66CCE5);
        for (var dir : directions(frame,m))
            MarkOutline.send(player,MarkOutline.Kind.DETAIL,0x66CCE5,
                    PhysicsModuleSupport.arrow(PhysicsModuleSupport.origin(frame),dir,2));
    }
}
