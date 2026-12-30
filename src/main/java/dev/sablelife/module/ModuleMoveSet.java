package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.api.moveset.MoveSetConditionRegistry;
import dev.sablelife.diagnostics.CoreProfiler;
import dev.sablelife.heart.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Move set owns conditions, weighted/priority selection and direct action timing. */
public final class ModuleMoveSet {
    private static final Set<ResourceLocation> LOGGED_ADDON_FAILURES = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private record Signal(WirelessChannel channel, boolean high, long tick, boolean rising) {}
    private record Finished(MoveOutcome.Run outcome, boolean interrupted) {}
    private static final class State {
        UUID current, previous, target;
        final SightMemory memory = new SightMemory();
        boolean damagePreferredMemory;
        UUID observedRule;
        int memoryRevision;
        long started, restUntil;
        int revision;
        int conditionsRevision;
        final Set<UUID> passedAddonChecks = new HashSet<>();
        final Set<ResourceLocation> unlinkedConditions = new HashSet<>();
        // A patrol never owns an aim. Keep its last visible contact independent of the selected attack.
        final Map<MoveRules, SightMemory> patrolContacts = new HashMap<>();
        final Map<UUID, Long> cooldown = new HashMap<>();
        final Set<MoveObstacle.Region> consumedObstacles = new HashSet<>();
        MoveDamage damage;
        final Map<UUID, MoveDamage> partDamage = new HashMap<>();
        final Map<Integer, Signal> signals = new HashMap<>();
        final Map<UUID, Integer> stageUses = new HashMap<>();
        final Set<UUID> motionReady = new HashSet<>();
        MoveOutcome.Run currentOutcome;
        Finished finished;
        UUID damageReaction;
        long evaluatedAt = Long.MIN_VALUE;
        long damageCooldownUntil, damageBusyUntil;

        void adjustDamageHistory(MoveSetOrder.Table entry) {
            if (damage != null && damage.historyTicks() != entry.damageHistoryTicks()) {
                damage = null;
                partDamage.clear();
            }
            partDamage.keySet().retainAll(entry.damageParts());
        }

        void clearReactions() {
            consumedObstacles.clear();
            passedAddonChecks.clear();
            unlinkedConditions.clear();
            patrolContacts.clear();
            damage = null;
            partDamage.clear();
            signals.clear();
            stageUses.clear();
            motionReady.clear();
            currentOutcome = null;
            finished = null;
            damageReaction = null;
            damageCooldownUntil = damageBusyUntil = 0;
        }

        boolean collectingDamage(long now) {
            return now >= damageCooldownUntil
                    && (damageReaction == null || !damageReaction.equals(current) || now >= damageBusyUntil);
        }

        void consumeDamage(MoveSet.Move move, long now) {
            damage = null;
            partDamage.clear();
            damageReaction = move.config().id();
            damageCooldownUntil = now + (int) move.config().value("dispatchCooldown");
            damageBusyUntil = now + Math.max(move.length(), (int) move.config().value("dispatchBusy"));
        }
    }
    public record ActionIdentity(UUID table, UUID move, int actionIndex, long started) {}
    private record Activation(long started, int authoredOrder, UUID target, SightMemory.Target aim, ActionIdentity identity,
                              MoveOutcome.Run outcome) {}

    private final Map<UUID, State> states = new HashMap<>();
    private final Map<UUID, Activation> activations = new HashMap<>();
    private final Map<MoveObstacle.Region, Integer> obstacleResults = new HashMap<>();
    private final Map<UUID, Boolean> attachedParts = new HashMap<>();
    private final MoveMotion motion = new MoveMotion();
    private List<MoveSetOrder.Table> order;
    private int orderRevision;
    public long activation(UUID id) { var action = activations.get(id); return action == null ? Long.MIN_VALUE : action.started(); }
    public UUID target(UUID id) { var action = activations.get(id); return action == null ? null : action.target(); }
    public SightMemory.Target aim(UUID id) { var action = activations.get(id); return action == null ? null : action.aim(); }
    public ActionIdentity action(UUID id) { var action = activations.get(id); return action == null ? null : action.identity(); }
    MoveOutcome.Run outcome(UUID id) { var action = activations.get(id); return action == null ? null : action.outcome(); }
    public boolean aimLimited(UUID id) { return action(id) != null; }
    public boolean powered(UUID id) { return activations.containsKey(id); }
    public void clear() { states.clear(); activations.clear(); obstacleResults.clear(); attachedParts.clear(); motion.clear(); order = null; }

    void clearReactions(UUID table) {
        var state = states.get(table);
        if (state != null) state.clearReactions();
    }

    void forgetTargets() {
        for (var state : states.values()) {
            if (state.target != null) {
                state.current = null;
                state.target = null;
            }
            forget(state);
            state.patrolContacts.clear();
        }
        activations.clear();
    }
    public static String status(MoveSet.Move move, HeartBlockEntity heart) {
        if (!move.config().enabled()) return "disabled";
        if (move.actions().isEmpty()) return "empty";
        for (var a : move.actions()) {
            var target = heart.modules().find(a.module());
            if (target == null || !MoveSet.supportsModule(target.type())) return "missing";
            if (!HeartModules.status(target, heart).equals("valid")) return "unavailable";
            if (target.value("trigger") != 4) return "trigger";
        }
        return "ready";
    }
    private List<MoveSetOrder.Table> activeOrder(HeartBlockEntity heart) {
        int revision = heart.modules().revision();
        if (order == null || orderRevision != revision) {
            order = MoveSetOrder.compile(heart);
            orderRevision = revision;
        }
        return order;
    }

    public void recordDamage(HeartBlockEntity heart, long now, double loss) { recordDamage(heart, null, now, loss); }

    public void recordDamage(HeartBlockEntity heart, BlockPos hit, long now, double loss) {
        if (!Double.isFinite(loss) || loss <= 0 || !heart.operational() || !heart.wireless().master() || heart.isControlCore()) return;
        UUID part = null;
        boolean foundPart = false;
        for (var entry : activeOrder(heart)) {
            int ticks = entry.damageHistoryTicks();
            if (ticks < 0 || ignoresConditions(entry.module()) || !HeartModules.triggered(entry.module(), heart)) continue;
            var state = states.computeIfAbsent(entry.module().id(), ignored -> new State());
            if (!state.collectingDamage(now)) continue;
            state.adjustDamageHistory(entry);
            if (state.damage == null) state.damage = new MoveDamage(ticks);
            // A late hit must get at least one scheduler pass, even with a one-tick window.
            long at = state.evaluatedAt == now ? now + 1 : now;
            state.damage.record(at, loss);
            if (entry.damageParts().isEmpty()) continue;
            if (!foundPart) {
                part = ModulePartBreak.hitBody(heart, hit);
                foundPart = true;
            }
            if (part != null && entry.damageParts().contains(part))
                state.partDamage.computeIfAbsent(part, ignored -> new MoveDamage(ticks)).record(at, loss);
        }
    }

    public void tick(HeartBlockEntity heart) {
        activations.clear();
        obstacleResults.clear();
        attachedParts.clear();
        if (!heart.operational() || !heart.wireless().master()) { clear(); return; }
        var level = heart.getLevel();
        long now = level.getGameTime(); var keep = new HashSet<UUID>();
        int revision = heart.modules().revision();
        for (var entry : activeOrder(heart)) {
            var table = entry.module();
            if (!HeartModules.triggered(table, heart)) continue;
            keep.add(table.id()); var state = states.computeIfAbsent(table.id(), ignored -> new State());
            state.evaluatedAt = now;
            var moves = entry.moves();
            boolean ignoreReactions = ignoresConditions(table);
            boolean skipTarget = ignoresTarget(table);
            if (ignoreReactions) {
                state.clearReactions();
            } else {
                state.adjustDamageHistory(entry);
                observeConditions(heart, entry, state, now, skipTarget || heart.isControlCore());
                if (state.conditionsRevision != revision) {
                    state.passedAddonChecks.clear();
                    state.unlinkedConditions.clear();
                    state.consumedObstacles.removeIf(region -> !entry.obstacles().containsValue(region));
                    state.conditionsRevision = revision;
                }
                if (!state.consumedObstacles.isEmpty())
                    state.consumedObstacles.removeIf(region -> obstacleResult(heart, region) == 0);
            }
            boolean sensorSource = table.value("facingSource") == 1;
            if (skipTarget || sensorSource || state.memoryRevision != revision) {
                forget(state);
                state.patrolContacts.clear();
            } else if (!state.patrolContacts.isEmpty()) {
                state.patrolContacts.entrySet().removeIf(contact ->
                        !refreshContact(heart, contact.getKey(), contact.getValue(), now));
            }
            state.memoryRevision = revision;
            if (state.observedRule != null) observe(heart, state, moves, now);
            var sensorAim = !skipTarget && sensorSource ? heart.modules().events().sensorAim(heart, table.facingSensorId()) : null;
            state.cooldown.keySet().removeIf(id -> moves.stream().noneMatch(m -> m.config().id().equals(id)));
            var running = moves.stream().filter(m -> m.config().id().equals(state.current)).findFirst().orElse(null);
            boolean validRun = running != null && state.revision == revision && status(running, heart).equals("ready");
            if (state.current != null && (!validRun
                    || now - state.started >= Math.max(running.length(), (int)running.config().value("dispatchBusy")))) {
                state.finished = validRun && entry.tracksOutcome() && !ignoreReactions
                        ? new Finished(state.currentOutcome, false) : null;
                state.currentOutcome = null;
                state.target = null;
                if(ModuleHurt.once(table)) { heart.modules().hurtTriggers.finish(table.id()); state.current=null; continue; }
                state.current = null; state.restUntil = now + (running == null ? 1 : (int)running.config().value("dispatchRest")); running = null;
            }
            boolean canSelect = state.current == null && now >= state.restUntil;
            boolean canInterrupt = !ignoreReactions && !canSelect && !entry.interrupts().isEmpty();
            var selectedTargets = canSelect || canInterrupt ? new HashMap<UUID, SightMemory.Target>() : null;
            var interrupt = canInterrupt ? findInterrupt(heart, entry, state, running, skipTarget, now, sensorAim, selectedTargets) : null;
            if (canSelect || interrupt != null) {
                long selecting = moves.isEmpty() ? 0 : CoreProfiler.begin(level.getServer());
                var next = interrupt;
                if (canSelect) {
                    var eligible = new ArrayList<MoveSet.Move>();
                    for (var move : moves) {
                        var rules = move.config();
                        if (now < state.cooldown.getOrDefault(rules.id(), 0L) || !status(move, heart).equals("ready")) continue;
                        if (!ignoreReactions && !conditionsReady(heart, entry, state, move, skipTarget, now)) continue;
                        if (!skipTarget && !targetMatches(heart, table, rules, state, sensorAim, now, selectedTargets)) continue;
                        eligible.add(move);
                    }
                    var selected = choose(eligible, state.previous, level.random.nextDouble());
                    next = eligible.stream().filter(m -> m.config().id().equals(selected)).findFirst().orElse(null);
                }
                if (selecting != 0) CoreProfiler.endWork(heart, CoreProfiler.Work.MOVE_SELECT, selecting, 1);
                if (next != null) {
                    long starting = CoreProfiler.begin(level.getServer());
                    if (next.config().outcome() != 0) state.finished = null;
                    if (running != null && entry.tracksOutcome()) state.finished = new Finished(state.currentOutcome, true);
                    running = next;
                    var selected = running.config().id();
                    state.current = state.previous = selected; state.started = now; state.revision = revision;
                    state.restUntil = now;
                    var rules = running.config();
                    state.currentOutcome = entry.tracksOutcome() && !ignoreReactions ? new MoveOutcome.Run() : null;
                    if (state.currentOutcome != null && running.actions().stream().anyMatch(action -> {
                        var module = heart.modules().find(action.module());
                        return module != null && (MoveOutcome.uncertainAttack(module.type())
                                || ModuleSurfaceField.impactAttack(module) && module.impactFieldId() != null);
                    })) state.currentOutcome.markUnconfirmed();
                    if (!ignoreReactions) {
                        var region = entry.obstacles().get(running);
                        if (region != null) state.consumedObstacles.add(region);
                        if (!heart.isControlCore() && rules.damageEnabled()) state.consumeDamage(running, now);
                        if (!heart.isControlCore() && !skipTarget && rules.stageLimit() > 0) state.stageUses.merge(selected, 1, Integer::sum);
                    }
                    var selectedTarget = selectedTargets.get(selected);
                    if (sensorSource || rules.memoryTicks() == 0 || selectedTarget == null) {
                        forget(state);
                    } else if (selectedTarget.visible()) {
                        var previousAim = state.memory.lastSeen();
                        boolean keepingDamageMemory = state.damagePreferredMemory && previousAim != null
                                && selectedTarget.id().equals(previousAim.id()) && heart.damagePriorityCooldown(now) == 0;
                        state.memory.see(selectedTarget.id(), selectedTarget.point());
                        state.damagePreferredMemory = keepingDamageMemory || ModuleTargets.inherits(table) && heart.targetDamageScore(selectedTarget.id(), now) > 0;
                        state.observedRule = rules.id();
                    }
                    state.target = rules.value("inheritMoveTarget") == 1 && selectedTarget != null ? selectedTarget.id() : null;
                    state.cooldown.put(selected, now + (int)running.config().value("dispatchCooldown"));
                    if (starting != 0) CoreProfiler.endWork(heart, CoreProfiler.Work.MOVE_START, starting, 1);
                }
            }
            if(running==null && ModuleHurt.once(table)) heart.modules().hurtTriggers.finish(table.id());
            SightMemory.Target aim = null;
            boolean limited = false;
            if (running != null && state.target != null) {
                var rules = running.config();
                limited = sensorSource || rules.memoryTicks() > 0;
                if (sensorSource) {
                    aim = acceptSensor(heart, table, rules, sensorAim);
                } else if (limited) {
                    aim = rules.accept(heart, state.memory.aimAt(now), false);
                } else {
                    // Dispatch geometry only decides when a legacy move can start.
                    aim = rules.activeTarget(heart, state.target);
                }
                if (aim != null && !state.target.equals(aim.id())) aim = null;
            }
            if (running == null) continue;
            var actions = running.actions();
            for (int i = 0; i < actions.size(); i++) {
                var action = actions.get(i);
                if (!action.active(now - state.started)) continue;
                long started = state.started + action.start();
                var previous = activations.get(action.module());
                // Evaluation order can change, while equal starts still follow the authored order.
                if (previous != null && (started < previous.started()
                        || started == previous.started() && entry.authoredOrder() >= previous.authoredOrder())) continue;
                var identity = limited ? new ActionIdentity(table.id(), state.current, i, started) : null;
                activations.put(action.module(), new Activation(started, entry.authoredOrder(), state.target, aim, identity, state.currentOutcome));
            }
        }
        states.keySet().retainAll(keep);
    }
    private static void forget(State state) {
        state.memory.clear();
        state.damagePreferredMemory = false;
        state.observedRule = null;
    }

    private static void observe(HeartBlockEntity heart, State state, List<MoveSet.Move> moves, long now) {
        if (state.memory.aimAt(now) == null) {
            forget(state);
            return;
        }
        for (var move : moves) {
            var rules = move.config();
            if (!rules.id().equals(state.observedRule)) continue;
            if (refreshContact(heart, rules, state.memory, now)) return;
            break;
        }
        forget(state);
    }

    private static boolean refreshContact(HeartBlockEntity heart, MoveRules rules, SightMemory memory, long now) {
        if (memory.aimAt(now) == null) return false;
        var observed = rules.observe(heart, memory.lastSeen());
        if (observed == null) return false;
        if (observed.visible()) {
            memory.see(observed.id(), observed.point());
            return true;
        }
        return memory.keeping(now, rules.memoryTicks());
    }

    private static SightMemory.Target acceptSensor(HeartBlockEntity heart, VirtualModule table, MoveRules rules, SightMemory.Target source) {
        if (source == null) return null;
        var sensor = heart.modules().find(table.facingSensorId());
        return sensor == null ? null : rules.accept(heart, source, !SightMemory.enabled(sensor));
    }

    private static SightMemory.Target select(HeartBlockEntity heart, VirtualModule table, MoveRules rules, State state,
                                             SightMemory.Target sensorAim, long now, boolean dispatching) {
        if (table.value("facingSource") == 1) return acceptSensor(heart, table, rules, sensorAim);
        if (state != null && rules.memoryTicks() > 0
                && !(state.damagePreferredMemory && heart.damagePriorityCooldown(now) > 0)) {
            var remembered = rules.accept(heart, state.memory.aimAt(now), false);
            if (remembered != null) {
                var challenger = dispatching && ModuleTargets.inherits(table) ? rules.damageChallenger(heart, remembered.id()) : null;
                return challenger == null ? remembered : challenger;
            }
        }
        return rules.select(heart, true, table);
    }
    /** Saved modes 0 and 1 retain the original checkbox behavior. Only 1 bypasses reactions. */
    public static boolean ignoresConditions(VirtualModule table) {
        return table != null && table.type().equals("move_set") && table.value("ignoreConditions") == 1;
    }

    /** Retained for callers using the original target selection check. */
    public static boolean ignoresConditions(VirtualModule table, boolean controlCore) {
        return ignoresTargetAndPhase(table, controlCore);
    }

    /** Compatibility entry point for the former combined target and phase check. */
    public static boolean ignoresTargetAndPhase(VirtualModule table, boolean controlCore) {
        return ignoresTarget(table);
    }

    public static boolean ignoresTarget(VirtualModule table) {
        return table != null && table.type().equals("move_set") && table.value("ignoreConditions") != 0;
    }

    public static boolean ruleLocked(VirtualModule table,String key,boolean controlCore) {
        if (MoveRules.damageField(key)) return controlCore || ignoresConditions(table);
        if (key.equals("phaseLower") || key.equals("phaseUpper") || key.equals(MoveRules.STAGE_LIMIT))
            return controlCore || ignoresTarget(table);
        if (MoveRules.targetCondition(key) || key.equals(MoveRules.TARGET_GATE)) return ignoresTarget(table);
        return ignoresConditions(table) && (MoveRules.obstacleField(key) || MoveRules.extraField(key)
                || key.equals("obstacle_mark") || key.equals("obstacle_preview") || key.equals("obstacle_clear"));
    }

    public static boolean ruleLocked(VirtualModule table, MoveSet.Move move, String key, boolean controlCore) {
        if (ruleLocked(table, key, controlCore) || move == null) return true;
        boolean obstacle = move.config().obstacleEnabled();
        boolean damage = move.config().damageEnabled();
        var rules = move.config();
        if (key.equals(MoveRules.INTERRUPT))
            return !move.priority() || !rules.canInterrupt(ignoresTarget(table), controlCore);
        if (MoveRules.obstacleField(key)) return !key.equals(MoveRules.OBSTACLE) && !obstacle;
        if (MoveRules.damageField(key)) return !key.equals(MoveRules.DAMAGE) && !damage;
        if (key.equals(MoveRules.CHANNEL_MODE)) return rules.signalChannel() < 0;
        if (key.equals(MoveRules.MOTION_THRESHOLD)) return rules.motion() == 0 || rules.motion() >= 6;
        if (MoveRules.groundAction(key)) return rules.motion() < 6;
        return rules.targetFieldLocked(key, controlCore);
    }

    private void observeConditions(HeartBlockEntity heart, MoveSetOrder.Table entry, State state, long now, boolean ignorePhase) {
        if (!state.signals.isEmpty()) state.signals.keySet().retainAll(entry.channels());
        for (int index : entry.channels()) {
            var wireless = heart.wireless();
            if (index >= wireless.size() || !wireless.channel(index).configured()) {
                state.signals.remove(index);
                continue;
            }
            var channel = wireless.channel(index);
            var previous = state.signals.get(index);
            if (previous != null && previous.channel() == channel && previous.tick() == now) continue;
            boolean high = wireless.resetStrength(index) > 0;
            boolean rising = previous != null && previous.channel() == channel && previous.tick() == now - 1
                    && !previous.high() && high;
            state.signals.put(index, new Signal(channel, high, now, rising));
        }
        state.motionReady.clear();
        for (var rules : entry.motionRules()) if (motion.ready(heart, rules, now)) state.motionReady.add(rules.id());
        if (!ignorePhase && !state.stageUses.isEmpty()) state.stageUses.keySet().removeIf(id -> entry.moves().stream().noneMatch(move -> {
            var rules = move.config();
            return rules.id().equals(id) && rules.stageLimit() > 0 && rules.withinHealthPhase(heart);
        }));
    }

    private static boolean targetMatches(HeartBlockEntity heart, VirtualModule table, MoveRules rules, State state,
                                      SightMemory.Target sensorAim, long now, Map<UUID, SightMemory.Target> targets) {
        boolean absent = rules.requiresAbsence();
        if (!absent && !rules.requiresTarget(heart.isControlCore())) return true;
        boolean sensor = table.value("facingSource") == 1;
        // A broken source or an invalid range is not evidence of an empty search area.
        if (absent) {
            if (rules.value("dispatchNear") > rules.value("dispatchFar")) return false;
            if (sensor && sensorAim == null) {
                var source = heart.modules().find(table.facingSensorId());
                if (source == null || !source.type().equals("sensor") || !HeartModules.triggered(source, heart)) return false;
            }
        }
        if (!sensor && rules.memoryTicks() == 0 && (absent || targets == null || rules.value("inheritMoveTarget") != 1))
            return rules.targetPresent(heart) != absent;
        if (absent && !sensor) {
            // Only a real selection check can acquire a contact. Opening the editor never starts a timer.
            var memory = state == null ? null : state.patrolContacts.get(rules);
            if (memory != null && state.memoryRevision == heart.modules().revision() && memory.aimAt(now) != null)
                return false;
            var seen = rules.firstTarget(heart);
            if (seen == null) return true;
            if (targets != null) state.patrolContacts.computeIfAbsent(rules, key -> new SightMemory()).see(seen.id(), seen.point());
            return false;
        }
        // Diagnostics and absence checks never claim an aim or switch to a damage challenger.
        if (targets == null || absent) return (select(heart, table, rules, state, sensorAim, now, false) != null) != absent;
        var target = select(heart, table, rules, state, sensorAim, now, true);
        if (target == null) return false;
        targets.put(rules.id(), target);
        return true;
    }

    private int obstacleResult(HeartBlockEntity heart, MoveObstacle.Region region) {
        return obstacleResults.computeIfAbsent(region, key -> key.terrain(heart));
    }

    private static double damageProgress(State state, MoveRules rules, long now) {
        if (state == null) return 0;
        var mark = rules.damageMark();
        var history = rules.watchesDamagePart() ? mark == null ? null : state.partDamage.get(mark.bodyId()) : state.damage;
        return history == null ? 0 : history.progress(now, rules.damageWindow());
    }

    private static boolean extraConditionsReady(State state, MoveRules rules, long now, boolean ignorePhase) {
        if (!ignorePhase && rules.stageLimit() > 0 && state != null
                && state.stageUses.getOrDefault(rules.id(), 0) >= rules.stageLimit())
            return false;
        if (rules.signalChannel() >= 0) {
            var signal = state == null ? null : state.signals.get(rules.signalChannel());
            if (signal == null || signal.tick() != now || switch (rules.signalMode()) {
                case 1 -> signal.high();
                case 2 -> !signal.rising();
                default -> !signal.high();
            }) return false;
        }
        if (rules.motion() != 0 && (state == null || !state.motionReady.contains(rules.id()))) return false;
        if (rules.outcome() == 0) return true;
        var finished = state == null ? null : state.finished;
        if (finished == null) return false;
        return switch (rules.outcome()) {
            case 1 -> finished.outcome() != null && finished.outcome().hit();
            case 2 -> !finished.interrupted() && finished.outcome() != null && finished.outcome().miss();
            case 3 -> finished.interrupted();
            case 4 -> !finished.interrupted();
            default -> false;
        };
    }

    private boolean partAvailable(HeartBlockEntity heart, MoveRules rules) {
        if (!rules.watchesDamagePart()) return true;
        var mark = rules.damageMark();
        return mark != null && attachedParts.computeIfAbsent(mark.bodyId(), id ->
                dev.sablelife.compat.sable.SableBodyProbe.connected(heart.getLevel(), heart.getBlockPos(), id));
    }

    private boolean conditionsReady(HeartBlockEntity heart, MoveSetOrder.Table table, State state,
                                    MoveSet.Move move, boolean skipTarget, long now) {
        var rules = move.config();
        boolean skipPhase = skipTarget || heart.isControlCore();
        if (!extraConditionsReady(state, rules, now, skipPhase)) return false;
        if (!skipPhase && !rules.withinHealthPhase(heart)) return false;
        if (!heart.isControlCore() && rules.damageEnabled() && (damageProgress(state, rules, now) < rules.damageThreshold() || !partAvailable(heart, rules))) return false;
        if (rules.obstacleEnabled()) {
            var region = table.obstacles().get(move);
            if (region == null || state.consumedObstacles.contains(region) || obstacleResult(heart, region) != 1) return false;
        }
        if (!rules.hasAddonConditions()) return true;
        boolean passed = addonConditionsReady(heart, table.module(), rules, state);
        if (passed) state.passedAddonChecks.add(rules.id());
        else state.passedAddonChecks.remove(rules.id());
        return passed;
    }

    static Core conditionCoreType(HeartBlockEntity heart) {
        return heart.isControlCore() ? Core.REDSTONE : heart.isSurvivalCore() ? Core.SURVIVAL : Core.HEART;
    }

    private static boolean addonConditionsReady(HeartBlockEntity heart, VirtualModule table, MoveRules rules, State state) {
        var coreType = conditionCoreType(heart);
        var context = new MoveSetConditionRegistry.Context((ServerLevel) heart.getLevel(), heart.creatureId(),
                coreType, table.id(), rules.id());
        for (var id : rules.addonConditions()) {
            var definition = MoveSetConditionRegistry.find(id);
            if (definition == null || !definition.cores().contains(coreType) || state.unlinkedConditions.contains(id)) return false;
            try {
                if (!definition.test().test(context)) return false;
            } catch (RuntimeException | LinkageError failure) {
                // A missing class or method will not recover by calling it every tick. Retry after edit/reload.
                if (failure instanceof LinkageError) state.unlinkedConditions.add(id);
                if (LOGGED_ADDON_FAILURES.add(id)) LogUtils.getLogger().warn("Move condition {} failed", id, failure);
                return false;
            }
        }
        return true;
    }

    private MoveSet.Move findInterrupt(HeartBlockEntity heart, MoveSetOrder.Table table, State state,
                                       MoveSet.Move running, boolean skipTarget, long now, SightMemory.Target sensorAim,
                                       Map<UUID, SightMemory.Target> targets) {
        int before = running != null && running.priority() ? table.moves().indexOf(running) : table.moves().size();
        for (var candidate : table.interrupts()) {
            if (table.moves().indexOf(candidate) >= before) break;
            var rules = candidate.config();
            // A saved phase limit alone cannot interrupt when phases are ignored.
            if (!rules.canInterrupt(skipTarget, heart.isControlCore())) continue;
            if (now >= state.cooldown.getOrDefault(rules.id(), 0L) && status(candidate, heart).equals("ready")
                    && conditionsReady(heart, table, state, candidate, skipTarget, now)
                    && (skipTarget || targetMatches(heart, table.module(), rules, state, sensorAim, now, targets)))
                return candidate;
        }
        return null;
    }
    /** Eligible priority moves follow list order; weighted draws only run when none are ready. */
    public static UUID choose(List<MoveSet.Move> eligible, UUID previous, double random) {
        var priority = eligible.stream().filter(MoveSet.Move::priority).findFirst();
        if (priority.isPresent()) return priority.get().config().id();
        return MoveChoice.choose(eligible.stream().map(m -> new MoveChoice.Candidate(m.config().id(),
                (int)m.config().value("dispatchWeight"), m.config().value("dispatchRepeat") == 0)).toList(), previous, random);
    }
    public CompoundTag snapshot(VirtualModule table, HeartBlockEntity heart) {
        var tag = new CompoundTag(); var state = states.get(table.id()); long now = heart.getLevel().getGameTime();
        if (state != null && state.current != null) { tag.putUUID("Current", state.current); tag.putInt("Elapsed", (int)(now - state.started)); }
        boolean checkTarget = !ignoresTarget(table);
        boolean checkPhase = checkTarget && !heart.isControlCore();
        boolean checkReactions = !ignoresConditions(table);
        boolean sensorSource = table.value("facingSource") == 1;
        var sensorAim = checkTarget && sensorSource ? heart.modules().events().previewSensorAim(heart, table.facingSensorId()) : null;
        var rows = new ListTag();
        for (var move : table.moveSet().moves()) {
            var row = new CompoundTag(); var rules = move.config(); var id = rules.id(); row.putUUID("Id", id);
            boolean detectDamage = checkReactions && !heart.isControlCore() && rules.damageEnabled();
            double damage = detectDamage ? damageProgress(state, rules, now) : 0;
            boolean damageReady = damage >= rules.damageThreshold();
            if (detectDamage) {
                row.putDouble("DamageProgress", damage);
                row.putBoolean("DamageReady", damageReady);
            }
            String status = status(move, heart);
            if (status.equals("ready") && checkReactions) {
                // Read the last evaluation only. Snapshots must not execute third-party predicates.
                if (rules.hasAddonConditions() && (state == null || state.conditionsRevision != heart.modules().revision()
                        || !state.passedAddonChecks.contains(id))) status = "conditions";
                if (!extraConditionsReady(state, rules, now, !checkPhase) || detectDamage && (!damageReady || !partAvailable(heart, rules))
                        || checkPhase && !rules.withinHealthPhase(heart)) status = "conditions";
                if (rules.obstacleEnabled()) {
                    var region = rules.obstacleRegion();
                    if (region == null || obstacleResults.getOrDefault(region, -1) != 1
                            || state != null && state.consumedObstacles.contains(region)) status = "conditions";
                }
            }
            if (status.equals("ready") && checkTarget
                    && !targetMatches(heart, table, rules, state, sensorAim, now, null)) status = "conditions";
            row.putString("Status", status); row.putInt("Cooldown", state == null ? 0 : (int)Math.max(0, state.cooldown.getOrDefault(id, 0L) - now));
            var problems = new ListTag(); var seen = new HashSet<UUID>();
            var actions=move.actions();
            for (int i=0;i<actions.size();i++) {
                var action=actions.get(i); if(!seen.add(action.module()))continue;
                var target=heart.modules().find(action.module());
                String reason=target==null?"missing":!MoveSet.supportsModule(target.type())?"unsupported":!target.enabled()?"disabled":HeartModules.status(target,heart);
                if(reason.equals("valid"))reason=target.value("trigger")!=4?"trigger":"";
                if(!reason.isEmpty()) {var issue=new CompoundTag();issue.putUUID("Module",action.module());issue.putInt("Action",i+1);issue.putString("Reason",reason);problems.add(issue);}
            }
            row.put("Problems",problems); rows.add(row);
        }
        tag.put("Rows", rows); return tag;
    }
}
