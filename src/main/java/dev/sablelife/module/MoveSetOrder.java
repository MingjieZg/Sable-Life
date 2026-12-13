package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

/** Evaluates a sensor's producers before the tables that use it. */
final class MoveSetOrder {
    record Table(VirtualModule module, int authoredOrder, List<MoveSet.Move> moves,
                 List<MoveSet.Move> interrupts, Map<MoveSet.Move, MoveObstacle.Region> obstacles, int damageHistoryTicks,
                 Set<UUID> damageParts, Set<Integer> channels, List<MoveRules> motionRules, boolean tracksOutcome) {
        static Table of(VirtualModule module, int order) {
            var moves = module.moveSet().moves();
            var interrupts = new ArrayList<MoveSet.Move>();
            var obstacles = new HashMap<MoveSet.Move, MoveObstacle.Region>();
            var damageParts = new HashSet<UUID>();
            var channels = new HashSet<Integer>();
            var motion = new ArrayList<MoveRules>();
            int damageHistoryTicks = -1;
            boolean tracksOutcome = false;
            for (var move : moves) {
                var rules = move.config();
                if (!rules.enabled()) continue;
                var region = rules.obstacleRegion();
                if (region != null) obstacles.put(move, region);
                if (rules.damageEnabled()) damageHistoryTicks = Math.max(damageHistoryTicks, rules.damageWindow());
                if (rules.watchesDamagePart() && rules.damageMark() != null) damageParts.add(rules.damageMark().bodyId());
                if (rules.signalChannel() >= 0) channels.add(rules.signalChannel());
                if (rules.motion() != 0) motion.add(rules);
                tracksOutcome |= rules.outcome() != 0;
                if (move.interrupts() && rules.canInterrupt(false) && (!rules.obstacleEnabled() || region != null)) interrupts.add(move);
            }
            return new Table(module, order, moves, List.copyOf(interrupts), Map.copyOf(obstacles), damageHistoryTicks,
                    Set.copyOf(damageParts), Set.copyOf(channels), List.copyOf(motion), tracksOutcome);
        }
    }

    private static final class Sensor {
        final List<Integer> consumers = new ArrayList<>();
        int pendingProducers;
    }

    static List<Table> compile(HeartBlockEntity heart) {
        var tables = new ArrayList<Table>();
        var controlledSensors = new HashSet<UUID>();
        for (var module : heart.modules().all()) {
            if (!module.enabled()) continue;
            if (module.type().equals("move_set")) tables.add(Table.of(module, tables.size()));
            if (module.type().equals("sensor") && module.value("trigger") == 4) controlledSensors.add(module.id());
        }
        if (controlledSensors.isEmpty() || heart.isControlCore()) return List.copyOf(tables);

        var dependencies = new HashMap<UUID, Sensor>();
        var inputs = new Sensor[tables.size()];
        for (var entry : tables) {
            var table = entry.module();
            var sensor = table.facingSensorId();
            if (table.value("facingSource") != 1 || ModuleMoveSet.ignoresTargetAndPhase(table, false) || !controlledSensors.contains(sensor)) continue;
            var dependency = dependencies.computeIfAbsent(sensor, ignored -> new Sensor());
            dependency.consumers.add(entry.authoredOrder());
            inputs[entry.authoredOrder()] = dependency;
        }
        if (dependencies.isEmpty()) return List.copyOf(tables);

        var outputs = new ArrayList<Set<Sensor>>(tables.size());
        for (var entry : tables) {
            var produced = new HashSet<Sensor>();
            for (var move : entry.moves()) {
                if (!move.config().enabled()) continue;
                for (var action : move.actions()) {
                    var dependency = dependencies.get(action.module());
                    if (dependency != null && produced.add(dependency)) dependency.pendingProducers++;
                }
            }
            outputs.add(produced);
        }

        var ready = new PriorityQueue<Integer>();
        for (int i = 0; i < inputs.length; i++) {
            if (inputs[i] == null || inputs[i].pendingProducers == 0) ready.add(i);
        }
        var ordered = new ArrayList<Table>(tables.size());
        var scheduled = new boolean[tables.size()];
        int firstUnscheduled = 0;
        while (ordered.size() < tables.size()) {
            if (ready.isEmpty()) {
                // A cycle reads any outputs already published. Evaluate each table once in authored order.
                while (scheduled[firstUnscheduled]) firstUnscheduled++;
                ready.add(firstUnscheduled);
            }
            int index = ready.remove();
            scheduled[index] = true;
            ordered.add(tables.get(index));
            for (var output : outputs.get(index)) {
                if (--output.pendingProducers != 0) continue;
                for (int consumer : output.consumers) {
                    if (!scheduled[consumer]) ready.add(consumer);
                }
            }
        }
        return List.copyOf(ordered);
    }
}
