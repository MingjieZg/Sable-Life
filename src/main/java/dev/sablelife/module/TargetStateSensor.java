package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import java.util.*;

/** Measures observed HP loss. A heal never erases a loss still inside the window. */
final class TargetStateSensor {
    static final String TYPE = StateConditions.TYPE;
    private static final class Watch {
        final List<SignalRules.Row> rows;
        final boolean any;
        final int longestWindow;
        final boolean events;
        // A cumulative sum ring makes every loss window O(1), even with 32 different thresholds.
        final double[] history;
        UUID target;
        double previous, total;
        boolean inside;
        long ready, until, start, swing = -1, lastSample = -1;
        int pulse, swingTime;
        boolean swinging;

        Watch(VirtualModule m) {
            rows = m.signalRules().rows().stream().filter(SignalRules.Row::enabled).toList();
            any = m.value("watchMatch") == 1;
            longestWindow = rows.stream().filter(r -> r.value("watchMode")==2)
                    .mapToInt(r -> (int)r.value("watchWindow")).max().orElse(0);
            history = new double[longestWindow+1];
            events = rows.stream().anyMatch(r -> switch ((int)r.value("watchMode")) {
                case 4,5,9 -> true;
                default -> false;
            });
        }

        boolean recent(long tick,long now,SignalRules.Row row) {
            return tick >= start && tick <= now && now-tick < row.value("watchRecent");
        }

        boolean matches(LivingEntity entity,double hp,double ratio,long now, TargetStateEvents event) {
            if (rows.isEmpty()) return false;
            for (var r : rows) {
                int mode = (int)r.value("watchMode");
                // A LifeTarget is a synthetic proxy. Its ArmorStand pose is not the creature's state.
                boolean proxy = entity instanceof ModuleTargets.LifeTarget;
                if (proxy && mode > 2 && mode != 5) {
                    if (!any) return false;
                    continue;
                }
                if (mode == StateConditions.HELD || mode == StateConditions.EMPTY) {
                    if (HeldItemFilter.matches(r,entity,mode) == any) return any;
                    continue;
                }
                boolean met = switch (mode) {
                    case 0 -> ratio*100 >= r.value("watchMin") && ratio*100 <= r.value("watchMax");
                    case 1 -> hp >= r.value("watchLow") && hp <= r.value("watchHigh");
                    case 2 -> {
                        long from = now - (int)r.value("watchWindow");
                        yield total - (from < start ? 0 : history[Math.floorMod(from,history.length)]) >= r.value("watchLoss");
                    }
                    case 3 -> recent(swing,now,r);
                    case 4 -> recent(event.attack,now,r);
                    case 5 -> recent(proxy ? lastLoss : event.hurt,now,r);
                    case 6 -> entity.isBlocking();
                    case 7 -> entity.isShiftKeyDown();
                    case 8 -> entity.isSprinting();
                    case 9 -> recent(event.jump,now,r);
                    case 10 -> !entity.onGround() && !entity.isInWaterOrBubble() && !entity.isPassenger();
                    case 11 -> entity.isUsingItem();
                    case 12 -> entity.isSwimming();
                    case 13 -> entity.isPassenger();
                    case 14 -> entity.isInWater();
                    default -> false;
                };
                if ((met != (r.value("watchInvert")==1)) == any) return any;
            }
            return !any;
        }

        long lastLoss = -1;
        int sample(VirtualModule m, LivingEntity entity, long now) {
            double hp = entity.getHealth();
            double max = entity instanceof ModuleTargets.LifeTarget life
                    ? life.core().health().maximum() : entity.getMaxHealth();
            if (!Double.isFinite(hp) || !Double.isFinite(max) || max <= 0) return 0;
            if (!entity.getUUID().equals(target) || lastSample != now-1) {
                target = entity.getUUID();
                start = now;
                total = 0;
                previous = hp;
                inside = false;
                ready = until = 0;
                lastLoss = swing = -1;
                swinging = false;
            }
            lastSample = now;
            if (hp < previous) {
                total += previous-hp;
                lastLoss = now;
            }
            previous = hp;
            if (longestWindow>0) history[Math.floorMod(now,history.length)] = total;
            // Some mobs keep swingTime at -1. Only an edge or a timer restart is a new swing.
            if (entity.swinging && (!swinging || entity.swingTime < swingTime)) swing = now;
            swinging = entity.swinging;
            swingTime = entity.swingTime;
            var event = events && !(entity instanceof ModuleTargets.LifeTarget) ? TargetStateEvents.observe(entity) : null;
            double ratio = Math.clamp(hp / max, 0, 1);
            boolean match = matches(entity,hp,ratio,now,event);
            int power = m.value("watchPower") == 0 ? (int)m.value("watchStrength") : (int)Math.ceil(15 * ratio);
            int output = (int)m.value("watchOutput");
            if (output == 0) return match ? power : 0;
            if (inside != match && match == (output == 1) && now >= ready) {
                pulse = power;
                until = now + 4;
                ready = now + (long)m.value("watchCooldown");
            }
            inside = match;
            return now < until ? pulse : 0;
        }
    }

    private final Map<UUID,Watch> watches = new HashMap<>();
    private List<VirtualModule> sensors;
    private HeartBlockEntity source;
    private long last = Long.MIN_VALUE;

    void reset() {
        if (source != null) source.wireless().programOutputs(TYPE, Map.of());
        source = null;
        sensors = null;
        watches.clear();
        last = Long.MIN_VALUE;
    }

    void tick(HeartBlockEntity heart, List<VirtualModule> modules) {
        if (sensors == null) sensors = modules.stream().filter(m -> TYPE.equals(m.type())).toList();
        if (sensors.isEmpty()) return;
        if (!heart.operational() || !heart.wireless().master() || !(heart.getLevel() instanceof ServerLevel level)) {
            if (source != null || !watches.isEmpty()) reset();
            return;
        }
        long now = level.getGameTime();
        if (last == now) return;
        last = now;
        var outputs = new HashMap<Integer,Integer>();
        var details = new HashMap<UUID,Map<Integer,Integer>>();
        for (var m : sensors) {
            int channel = (int)m.value("watchChannel") - 1;
            var target = channel < 0 || channel >= heart.wireless().size() || !HeartModules.triggered(m, heart)
                    ? null : ModuleAutoFacing.selectTarget(level, heart, m, ModuleArena.corePosition(heart));
            if (target == null) {
                watches.remove(m.id());
                continue;
            }
            int power = watches.computeIfAbsent(m.id(), id -> new Watch(m)).sample(m, target, now);
            if (power > 0) {
                outputs.merge(channel, power, Math::max);
                details.put(m.id(), Map.of(channel, power));
            }
        }
        if (source != null || !outputs.isEmpty()) heart.wireless().programOutputs(TYPE, outputs, details);
        source = outputs.isEmpty() ? null : heart;
    }
}
