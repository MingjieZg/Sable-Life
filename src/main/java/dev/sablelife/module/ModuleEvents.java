package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.diagnostics.CoreProfiler;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import java.util.*;
import java.util.function.Predicate;

/** Event state belongs to each core/module, never to a template or physical marker. */
public final class ModuleEvents {
    private static final class State {
        final Set<UUID> inside = new HashSet<>();
        long approachDue, hurtDue, ambientDue, contactDue;
        boolean touching;
        boolean triggerPowered;
        long triggerDue;
        final Map<UUID, Long> musicListeners = new HashMap<>();
        int musicFade = 60;
    }
    private final Map<UUID, State> sounds = new HashMap<>();
    private final ModuleRedstone redstone = new ModuleRedstone();
    private final TargetNavigation navigation = new TargetNavigation();
    public TargetNavigation navigation() { return navigation; }
    private HeartBlockEntity owner;
    private long emitted;
    private final Set<UUID> sensorOutputIds=new HashSet<>();
    private final Set<UUID> sensorTargets=new HashSet<>();
    private final Map<UUID, Integer> sensorSignals = new HashMap<>();
    private record SensorSelection(long tick, int revision, SightMemory.Target target, UUID command) {}
    private static final class SensorLock {
        final SightMemory sight = new SightMemory();
        boolean damageRanked;
    }
    private final Map<UUID, SensorLock> sensorMemory = new HashMap<>();
    private final Map<UUID, TargetSequence.Cursor> priorities = new HashMap<>();
    private static final class Shuffle {
        long deadline, lastRoll = Long.MIN_VALUE;
        int interval, maximum, seed;
        UUID previous, selected;
        boolean inherited;

        boolean advance(long now, int ticks, int max, int salt, dev.sablelife.heart.CoreRelations core, boolean restart) {
            boolean fromCore = core != null;
            if (!restart && ticks == interval && max == maximum && inherited == fromCore && now < deadline) return false;
            // Editing a step can re-evaluate the same sensor after it already rolled this tick.
            if (lastRoll != now) previous = selected;
            lastRoll = now;
            inherited = fromCore;
            interval = ticks;
            maximum = max;
            deadline = fromCore ? core.randomDeadline(now) : now + dev.sablelife.heart.CoreRelations.sampleInterval(ticks, max);
            seed = salt ^ Long.hashCode(fromCore ? core.randomWindow(now) : now);
            return true;
        }
    }
    private final Map<UUID, Shuffle> shuffles = new HashMap<>();
    private int sensorRevision;
    private final Map<UUID, SensorSelection> sensorSelections = new HashMap<>();
    public boolean sensorDetected(UUID id){return sensorTargets.contains(id);}
    public boolean sensorPowered(UUID id){return sensorSignal(id) > 0;}
    public int sensorSignal(UUID id) { return sensorSignals.getOrDefault(id, 0); }
    public long emittedSounds() { return emitted; }
    void forgetSensorTargets() {
        sensorTargets.clear();
        sensorMemory.clear();
        sensorSelections.clear();
    }
    public void clear() {
        if (owner != null) { sounds.forEach((id, state) -> stopAudio(owner, id, state)); ModuleSignals.clear(owner); owner.wireless().programOutputs("sensor",Map.of());owner.wireless().programOutputs("navigation",Map.of());owner.wireless().clearModuleFrequencies(sensorOutputIds); }
        priorities.clear();
        shuffles.clear();
        sensorOutputIds.clear();sensorTargets.clear();sensorSignals.clear();sensorSelections.clear(); sensorMemory.clear(); sounds.clear(); redstone.clear(); navigation.clear(); owner = null;
    }
    public static boolean supported(String type) { return type.equals("sensor") || type.equals("sound") || type.equals("trigger_sound") || type.equals("bgm") || type.equals("navigation"); }
    public void tick(HeartBlockEntity heart) {
        owner = heart;
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        var weakFaces = new HashMap<ModuleSignals.Face, Integer>();
        var markedFaces = new HashMap<ModuleSignals.Face, Integer>();
        var activeSounds = new HashSet<UUID>();
        var activeNavigation = new HashSet<UUID>();
        var activeSensors = new HashSet<UUID>();
        sensorTargets.clear();sensorSignals.clear();
        var faceSignals = new HashMap<ModuleSignals.Face, Integer>();
        var navigationChannels=new HashMap<Integer,Integer>();var trace=new HashMap<UUID,Map<Integer,Integer>>();
        sensorOutputIds.clear();
        for (var module : heart.modules().all()) {
            if(module.type().equals("sensor"))sensorOutputIds.add(module.id());
            if (!supported(module.type())) continue;
            if(heart.isControlCore()&&!dev.sablelife.heart.RedstoneCorePolicy.allowed(module))continue;
            HeartModules.latchDetachedMark(module, heart);
            if (module.type().equals("trigger_sound")) {
                // Retain state while power is off: cooldown persists and one-shot roars finish naturally.
                // Invalid/disabled/dead modules are excluded and their audio is stopped below.
                if (heart.operational() && (!heart.isControlCore()||heart.wireless().master()) && HeartModules.status(module, heart).equals("valid")) {
                    activeSounds.add(module.id());
                    var state = sounds.computeIfAbsent(module.id(), ignored -> new State());
                    boolean powered=HeartModules.triggered(module, heart);
                    triggerSound(level, heart, module, state, powered);
                    contactSound(level,heart,module,state,powered);
                }
                continue;
            }
            if (!HeartModules.triggered(module, heart)) continue;
            if (module.type().equals("navigation")) {
                activeNavigation.add(module.id()); navigation.tick(level, heart, module, faceSignals);var own=new HashMap<Integer,Integer>();navigation.publish(module,own);own.forEach((ch,power)->navigationChannels.merge(ch,power,Math::max));trace.put(module.id(),own); continue;
            }
            if (module.type().equals("bgm")) {
                activeSounds.add(module.id());
                var state = sounds.computeIfAbsent(module.id(), ignored -> new State());
                music(level, heart, module, state, SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter()));
                continue;
            }
            if (module.type().equals("sensor")) {
                activeSensors.add(module.id());
                tickSensor(level, heart, module, weakFaces);
            } else {
                activeSounds.add(module.id());
                var state = sounds.computeIfAbsent(module.id(), ignored -> new State());
                var center = module.anchors().getFirst().world(heart, false);
                var nearby = new HashSet<UUID>();
                for (var player : level.players()) if (player.isAlive() && !player.isSpectator()
                        && SableBodyProbe.toWorld(level, player.getEyePosition()).distanceToSqr(center) <= Math.pow(module.value("radius"), 2)) nearby.add(player.getUUID());
                boolean entered = nearby.stream().anyMatch(id -> !state.inside.contains(id));
                state.inside.clear(); state.inside.addAll(nearby);
                if (entered && level.getGameTime() >= state.approachDue) {
                    state.approachDue = level.getGameTime() + (int) module.value("cooldown");
                    play(level, heart, module, "approach");
                }
                long now = level.getGameTime();
                if (module.hasSound("ambient")) {
                    if (state.ambientDue == 0) state.ambientDue = now + ambientDelay(level, module);
                    if (now >= state.ambientDue) {
                        play(level, heart, module, "ambient");
                        state.ambientDue = now + ambientDelay(level, module);
                    }
                } else state.ambientDue = 0;

            }
        }
        var iterator = sounds.entrySet().iterator();
        while (iterator.hasNext()) { var entry = iterator.next(); if (!activeSounds.contains(entry.getKey())) { stopAudio(heart, entry.getKey(), entry.getValue()); iterator.remove(); } }
        heart.wireless().programOutputs("navigation",navigationChannels,trace);
        redstone.tickOutputs(heart, weakFaces, markedFaces, this::wirelessSensorSignal);
        heart.wireless().collectOutputFaces(markedFaces);
        ModuleSignals.updateWeakFaces(heart, weakFaces, markedFaces);
        ModuleSignals.update(heart, Map.of());
        navigation.retain(activeNavigation);
        priorities.keySet().retainAll(activeSensors);
        if (!shuffles.isEmpty()) shuffles.keySet().retainAll(activeSensors);
        sensorMemory.keySet().retainAll(activeSensors);
        sensorSelections.entrySet().removeIf(entry -> entry.getValue().tick() != level.getGameTime()
                || !activeSensors.contains(entry.getKey()));
        ModuleSignals.updateFaces(heart, faceSignals);
    }

    private void tickSensor(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                            Map<ModuleSignals.Face, Integer> weakFaces) {
        var anchor = module.anchors().getFirst();
        boolean distanceOutput = ModuleFields.sensorDistanceOutput(module);
        int sort = (int) module.value(ModuleFields.SENSOR_PRIORITY);
        boolean random = (sort == 0 ? heart.relations().targetSort() : sort) == dev.sablelife.heart.CoreRelations.RANDOM_SORT;
        boolean track = distanceOutput || heart.modules().commandTarget().sensorTarget(level)!=null || module.targetSequence().mode() != TargetSequence.OFF || random;
        if (!track && !shuffles.isEmpty()) shuffles.remove(module.id());
        if (module.targetSequence().mode() == TargetSequence.OFF) priorities.remove(module.id());
        var aim = track ? sensorAim(heart, module.id()) : null;
        boolean detected = track ? aim != null : detect(level, heart, module);
        if (detected) sensorTargets.add(module.id());
        int strength = distanceOutput ? distanceSignal(module, anchor, heart, aim)
                : (detected != (module.value("sensorInvert") == 1) ? 15 : 0);
        if (strength == 0) return;

        sensorSignals.put(module.id(), strength);
        // Weak power enters the marked block through the selected face.
        var face = new ModuleSignals.Face(anchor.position(anchor.body(heart)).relative(anchor.face()), anchor.face().getOpposite());
        weakFaces.merge(face, strength, Math::max);
    }

    private int wirelessSensorSignal(VirtualModule module) {
        int markSignal = sensorSignal(module.id());
        return markSignal > 0 && !ModuleFields.sensorDistanceOutput(module)
                ? (int) module.value("sensorPower") : markSignal;
    }

    private static int distanceSignal(VirtualModule module, ModuleAnchor anchor, HeartBlockEntity heart, SightMemory.Target aim) {
        if (aim == null) return 0;
        var center = anchor.world(heart, false);
        if (center == null) return 0;
        double distance = center.distanceTo(aim.point());
        if (!Double.isFinite(distance)) return 0;

        double outer = module.value("radius");
        if (!Double.isFinite(outer) || outer <= 0) return 0;
        double inner = module.value("shape") == 0 ? module.value("innerRadius") : 0;
        inner = Double.isFinite(inner) ? Math.clamp(inner, 0, Math.max(0, outer - 1)) : 0;
        double near = module.value(ModuleFields.SENSOR_DISTANCE_MIN);
        double far = module.value(ModuleFields.SENSOR_DISTANCE_MAX);
        if (near == 0) near = inner;
        if (far == 0) far = outer;
        if (!Double.isFinite(near) || !Double.isFinite(far) || near >= far) {
            near = inner;
            far = outer;
        }
        return distanceStrength(distance, near, far);
    }

    public static int distanceStrength(double distance, double near, double far) {
        return 1 + (int) Math.round(14 * Math.clamp((far - distance) / (far - near), 0, 1));
    }

    private void triggerSound(ServerLevel level, HeartBlockEntity heart, VirtualModule module, State state, boolean powered) {
        boolean repeat = module.value("soundMode") == 1;
        long now = level.getGameTime();
        if (powered && (repeat || !state.triggerPowered) && now >= state.triggerDue) {
            play(level, heart, module, "triggerSound");
            state.triggerDue = now + (repeat ? Math.max((int) module.value("interval"), (int) module.value("cooldown")) : (int) module.value("cooldown"));
        }
        state.triggerPowered = powered;
    }
    private void contactSound(ServerLevel level,HeartBlockEntity heart,VirtualModule module,State state,boolean powered){
        boolean touching=powered&&module.value("contactMode")==1&&contact(level,heart,module);
        long now=level.getGameTime();
        if(touching&&!state.touching&&now>=state.contactDue){play(level,heart,module,"contactSound");state.contactDue=now+(int)module.value("contactCooldown");}
        state.touching=touching;
    }
    private static void stopMusic(HeartBlockEntity heart, UUID id, State state) {
        if (heart.getLevel() instanceof ServerLevel level) for (UUID listener : state.musicListeners.keySet()) {
            var player = level.getServer().getPlayerList().getPlayer(listener);
            if (player != null) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new ModuleNetworking.BattleMusic(id, "", false, false, 0, state.musicFade));
        }
        state.musicListeners.clear();
    }
    private static void stopAudio(HeartBlockEntity heart, UUID id, State state) {
        stopMusic(heart, id, state);
        if (heart.getLevel() instanceof ServerLevel level) for (var player : level.players())
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new ModuleNetworking.ModuleSound(id, "", true, Vec3.ZERO, 0, 1));
    }
    public static boolean musicReady(HeartBlockEntity heart,VirtualModule module){return heart.isControlCore()||module.value("bgmStart")!=0||heart.combatMusicHits()>0;}
    private void music(ServerLevel level, HeartBlockEntity heart, VirtualModule module, State state, Vec3 center) {
        state.musicFade = (int) module.value("bgmFade");
        var timeline=module.soundTimeline("bgm");
        if (!timeline.audible() || !musicReady(heart,module)) { stopMusic(heart, module.id(), state); return; }
        var nearby = new HashSet<UUID>();
        for (var player : level.players()) if (player.isAlive() && !player.isSpectator()
                && SableBodyProbe.toWorld(level, player.position()).distanceToSqr(center) <= Math.pow(timeline.rows().stream().filter(r->r.enabled()&&r.volume()>0).mapToDouble(dev.sablelife.sound.SoundTimeline.Row::radius).max().orElse(1),2)) {
            UUID id = player.getUUID(); nearby.add(id); var previous = state.musicListeners.get(id);
            // Only entry starts the track. Further hits play their own feedback over the current BGM.
            boolean restart = previous == null;
            if (restart || level.getGameTime() % 20 == 0) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new ModuleNetworking.BattleMusic(module.id(), module.text("bgm"), true, restart, 1, state.musicFade,timeline.save(),center));
            state.musicListeners.put(id, heart.combatMusicHits());
        }
        for (UUID id : List.copyOf(state.musicListeners.keySet())) if (!nearby.contains(id)) {
            var player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new ModuleNetworking.BattleMusic(module.id(), "", false, false, 0, state.musicFade));
            state.musicListeners.remove(id);
        }
    }
    private int ambientDelay(ServerLevel level, VirtualModule module) {
        int min = Math.max(20, (int) module.value("ambientMin"));
        int max = Math.max(min, (int) module.value("ambientMax"));
        return min + level.random.nextInt(max - min + 1);
    }
    /** Selected local face of the contact marker, following its limb orientation. */
    public static Vec3 contactStart(HeartBlockEntity heart, VirtualModule module) {
        return module.anchors().getFirst().world(heart, false).add(contactDirection(heart, module).scale(.501));
    }
    public static Vec3 contactDirection(HeartBlockEntity heart, VirtualModule module) {
        var choices = ModuleFields.find("trigger_sound", "contactDirection").choices();
        var face = net.minecraft.core.Direction.byName(choices.get(Math.clamp((int) module.value("contactDirection"), 0, choices.size() - 1)));
        return dev.sablelife.attack.ContactBox.rotate(new org.joml.Quaterniond(module.anchors().getFirst().body(heart).logicalPose().orientation()), Vec3.atLowerCornerOf(face.getNormal()));
    }
    public static boolean contact(ServerLevel level, HeartBlockEntity heart, VirtualModule module) {
        return contactHit(level,heart,module)!=null;
    }
    /** Shared contact probe for sound and spatial effects; excludes the creature itself. */
    public static BlockHitResult contactHit(ServerLevel level,HeartBlockEntity heart,VirtualModule module){
        var start = contactStart(heart, module);
        var hit = level.clip(new ClipContext(start, start.add(contactDirection(heart, module).scale(module.value("contactDistance"))),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (net.minecraft.world.entity.Entity) null));
        return hit.getType() == HitResult.Type.BLOCK
                && !heart.creatureId().equals(dev.sablelife.ownership.BodyOwnership.get(level).owner(hit.getBlockPos())) ? hit : null;
    }
    public void hurt(HeartBlockEntity heart) {
        if(heart.isControlCore())return;
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        for (var module : heart.modules().all()) if (module.type().equals("sound")
                && (heart.health().state() == HeartState.ALIVE || heart.health().state() == HeartState.DYING)
                && HeartModules.status(module, heart).equals("valid") && HeartModules.controlPowered(module, heart)) {
            var state = sounds.computeIfAbsent(module.id(), ignored -> new State());
            if (level.getGameTime() < state.hurtDue) continue;
            state.hurtDue = level.getGameTime() + (int) module.value("cooldown");
            play(level, heart, module, "hurt");
        }
    }
    private void play(ServerLevel level, HeartBlockEntity heart, VirtualModule module, String key) {
        if (!module.hasSound(key)) return;
        var point = module.anchors().getFirst().world(heart, false);
        heart.modules().registerAudio(level,module.id());
        if ("contactSound".equals(key)) ModuleAudio.play(level, module, key, point);
        else ModuleAudio.playMarked(level, heart, module, key, point);
        emitted++;
    }
    public static boolean withinShape(HeartBlockEntity heart, VirtualModule module, Vec3 delta) {
        return SensorShape.capture(heart, module).contains(delta);
    }

    private record SensorShape(double range, double innerRadius, Vec3 forward, double frontRadius) {
        private static final double REAR_RADIUS = .5;

        static SensorShape capture(HeartBlockEntity heart, VirtualModule module) {
            double range = module.value("radius");
            if (module.value("shape") == 0) return new SensorShape(range, module.value("innerRadius"), null, 0);
            return new SensorShape(range, 0, ModuleCombat.direction(heart, module), module.value("frontWidth"));
        }

        boolean contains(Vec3 delta) {
            if (forward == null) {
                double distance = delta.lengthSqr();
                return distance <= range * range && distance >= innerRadius * innerRadius;
            }
            double along = delta.dot(forward);
            if (along < 0 || along > range) return false;
            double width = REAR_RADIUS + (frontRadius - REAR_RADIUS) * along / range;
            return delta.subtract(forward.scale(along)).lengthSqr() <= width * width;
        }

        AABB bounds(Vec3 center) {
            if (forward == null) return new AABB(center, center).inflate(range + 2);
            // Both the disk center and its radius vary linearly, so the endpoint disks bound the cone.
            var radialExtent = new Vec3(radialExtent(forward.x), radialExtent(forward.y), radialExtent(forward.z));
            var rear = diskBounds(center, radialExtent.scale(REAR_RADIUS));
            var front = diskBounds(center.add(forward.scale(range)), radialExtent.scale(frontRadius));
            return rear.minmax(front).inflate(1e-6);
        }

        private static double radialExtent(double axis) {
            return Math.sqrt(Math.max(0, 1 - axis * axis));
        }

        private static AABB diskBounds(Vec3 center, Vec3 extent) {
            return new AABB(center.subtract(extent), center.add(extent));
        }
    }
    private boolean detect(ServerLevel level, HeartBlockEntity heart, VirtualModule module) {
        var selection = sensorSelections.get(module.id());
        if (SightMemory.ticks(module) > 0 || selection != null && selection.tick() == level.getGameTime())
            return sensorAim(heart, module.id()) != null;
        sensorMemory.remove(module.id());
        var center = module.anchors().getFirst().world(heart, false);
        var shape = SensorShape.capture(heart, module);
        return findSensorTarget(level, heart, module, center, shape, sight(level, heart, module, center), false, null) != null;
    }

    public LivingEntity sensorTarget(HeartBlockEntity heart, UUID id) {
        var aim = sensorAim(heart, id);
        var sensor = heart.modules().find(id);
        return aim == null || sensor == null ? null : ModuleTargets.resolveForModule((ServerLevel) heart.getLevel(), aim.id(), heart, sensor);
    }

    /** One target and last visible point per sensor and tick, shared by its consumers. */
    public SightMemory.Target sensorAim(HeartBlockEntity heart, UUID id) {
        return sensorAim(heart, id, true);
    }

    /** Read the current sample without starting a search or changing another consumer's lock. */
    public SightMemory.Target cachedSensorAim(HeartBlockEntity heart, UUID id) {
        var selection = sensorSelections.get(id);
        return selection != null && heart.getLevel() instanceof ServerLevel level
                && selection.tick() == level.getGameTime() && selection.revision() == heart.modules().revision()
                && java.util.Objects.equals(selection.command(),heart.modules().commandTarget().sensorTarget(level))
                ? selection.target() : null;
    }

    SightMemory.Target previewSensorAim(HeartBlockEntity heart, UUID id) {
        return sensorAim(heart, id, false);
    }

    private SightMemory.Target sensorAim(HeartBlockEntity heart, UUID id, boolean update) {
        if (id == null || !(heart.getLevel() instanceof ServerLevel level)) return null;
        var sensor = heart.modules().find(id);
        if (sensor == null || !sensor.type().equals("sensor") || !HeartModules.triggered(sensor, heart)) {
            if (update) {
                priorities.remove(id);
                shuffles.remove(id);
                sensorSelections.remove(id);
                sensorMemory.remove(id);
            }
            return null;
        }
        long now = level.getGameTime();
        int revision = heart.modules().revision();
        // A linked consumer can run before tickSensor. Share the live sequence sample in either order.
        int priority = (int) sensor.value(ModuleFields.SENSOR_PRIORITY);
        if (sensor.targetSequence().mode() != TargetSequence.OFF ||
                (priority == 0 ? heart.relations().targetSort() : priority) == dev.sablelife.heart.CoreRelations.RANDOM_SORT)
            update = true;
        if (update && sensorRevision != revision) {
            sensorMemory.clear();
            sensorRevision = revision;
        }
        boolean restart = false;
        int interval = 0, maximum = 0;
        var program = sensor.targetSequence();
        if (program.mode() != TargetSequence.OFF) {
            var cursor = priorities.get(id);
            if (cursor == null || !cursor.program.equals(program)) {
                cursor = new TargetSequence.Cursor(program);
                if (update) priorities.put(id, cursor);
            }
            if (update && cursor.update(now, heart.wireless())) {
                restart = true;
                sensorMemory.remove(id);
                sensorSelections.remove(id);
            }
            var step = cursor.current();
            if (step != null) {
                priority = step.priority();
                interval = step.randomTicks();
                maximum = step.randomMax();
            }
        } else if (update) priorities.remove(id);
        var command = heart.modules().commandTarget().sensorTarget(level);
        var selection = sensorSelections.get(id);
        if (selection != null && selection.tick() == now && selection.revision() == revision
                && java.util.Objects.equals(selection.command(),command)) {
            var target = selection.target();
            if (target == null || ModuleTargets.matchesTrackingTarget(heart, sensor,
                    ModuleTargets.resolveForModule(level, target.id(), heart, sensor))) return target;
        }
        var order = ModuleTargets.order(heart, sensor, priority);
        Shuffle shuffle = null;
        boolean reroll = false;
        if (order.sort() == dev.sablelife.heart.CoreRelations.RANDOM_SORT) {
            shuffle = shuffles.computeIfAbsent(id, ignored -> new Shuffle());
            if (priority == 0) {
                interval = heart.relations().randomTicks();
                maximum = heart.relations().randomMax();
            }
            else if (interval == 0) {
                interval = (int) sensor.value(dev.sablelife.heart.CoreRelations.RANDOM_TICKS);
                maximum = sensor.randomMax();
            }
            reroll = shuffle.advance(now, interval, maximum, priority == 0 ? heart.getBlockPos().hashCode() : id.hashCode(),
                    priority == 0 ? heart.relations() : null, restart);
            order = new ModuleTargets.TargetOrder(order.core(), order.sort(), shuffle.seed, shuffle.previous, order.type());
        } else if (update && !shuffles.isEmpty()) shuffles.remove(id);
        var center = sensor.anchors().getFirst().world(heart, false);
        var shape = SensorShape.capture(heart, sensor);
        var sees = sight(level, heart, sensor, center);
        if (command != null) {
            var ordered = ModuleTargets.resolveForModule(level, command, heart, sensor);
            if (ModuleTargets.matchesTrackingTarget(heart,sensor,ordered)) {
                var point = targetCenter(level,ordered);
                if (shape.contains(point.subtract(center)) && sees.test(ordered)) {
                    var directed = new SightMemory.Target(command,point,true);
                    if (update) {
                        sensorMemory.remove(id);
                        sensorSelections.put(id,new SensorSelection(now,revision,directed,command));
                    }
                    return directed;
                }
            }
        }
        int ticks = SightMemory.ticks(sensor);
        var lock = ticks > 0 && sensorRevision == revision ? sensorMemory.get(id) : null;
        boolean inherited = priority == 0;
        boolean damagePriority = inherited && heart.relations().targetDamagePriority();
        boolean damageRanked = false;
        SightMemory.Target selected = null;
        if (lock != null) {
            var memory = lock.sight;
            var last = memory.aimAt(now);
            if (last != null) {
                var old = ModuleTargets.resolveForModule(level, last.id(), heart, sensor);
                if (ModuleTargets.matchesTrackingTarget(heart, sensor, old)) {
                    var point = targetCenter(level, old);
                    boolean withinCurrent = shape.contains(point.subtract(center));
                    boolean withinLast = shape.contains(last.point().subtract(center));
                    if (withinCurrent || withinLast) {
                        if (SightMemory.canRecheck(center, point) && sees.test(old)) {
                            // Explicit priorities re-rank visible targets while retaining last-seen memory.
                            if (withinCurrent && inherited && !reroll) selected = new SightMemory.Target(last.id(), point, true);
                        } else if (withinLast) {
                            selected = update ? memory.remember(now, ticks) : new SightMemory.Target(last.id(), last.point(), false);
                        }
                    }
                }
            }
            if (update && !damagePriority) lock.damageRanked = false;
            if (selected == null) {
                if (update) {
                    lock.damageRanked = false;
                    memory.clear();
                }
            } else if (update && damagePriority) {
                if (lock.damageRanked && heart.damagePriorityCooldown(now) > 0) {
                    lock.damageRanked = false;
                    var fallback = findSensorTarget(level, heart, sensor, center, shape, sees, true, order);
                    if (fallback != null) selected = fallback;
                } else if (Math.floorMod(now, 5) == Math.floorMod(id.hashCode(), 5)) {
                    var challengers = ModuleTargets.damageChallengers(level, heart, selected.id(), sensor);
                    var challenger = selectSensorTarget(heart, sensor, level, center, shape, sees, true, challengers, true, order);
                    if (challenger != null) {
                        selected = challenger;
                        damageRanked = true;
                    }
                }
            }
        }
        if (selected == null) {
            selected = findSensorTarget(level, heart, sensor, center, shape, sees, true, order);
            damageRanked = update && ticks > 0 && damagePriority && selected != null
                    && heart.targetDamageScore(selected.id(), now) > 0;
        }
        if (update) {
            if (ticks == 0 || selected == null) {
                sensorMemory.remove(id);
            } else if (selected.visible()) {
                var currentLock = sensorMemory.computeIfAbsent(id, ignored -> new SensorLock());
                currentLock.sight.see(selected.id(), selected.point());
                currentLock.damageRanked |= damageRanked;
            }
            if (shuffle != null && selected != null) shuffle.selected = selected.id();
            sensorSelections.put(id, new SensorSelection(now, revision, selected, command));
        }
        return selected;
    }

    private static Vec3 targetCenter(ServerLevel level, LivingEntity target) {
        return SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter());
    }

    private static Predicate<LivingEntity> sight(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 center) {
        if (!SightMemory.enabled(module)) return ignored -> true;
        var orientation = new org.joml.Quaterniond(module.anchors().getFirst().body(heart).logicalPose().orientation());
        var bodies = heart.isControlCore() ? new HashSet<>(SableBodyProbe.inspect(level, heart.getBlockPos()).connectedBodies()) : Set.<UUID>of();
        return target -> ModuleTargets.sensed(level, heart, center, orientation, target, bodies);
    }

    private static SightMemory.Target findSensorTarget(ServerLevel level, HeartBlockEntity heart, VirtualModule sensor,
                                                        Vec3 center, SensorShape shape, Predicate<LivingEntity> sees,
                                                        boolean chooseBest, ModuleTargets.TargetOrder order) {
        if (sensor.value("priorityOnly") == 1 && !heart.relations().hasPriorityMobs()) return null;
        long started = CoreProfiler.begin(level.getServer());
        var candidates = ModuleTargets.queryForModule(level, heart, sensor, shape.bounds(center),
                target -> ModuleTargets.matchesTrackingTarget(heart, sensor, target));
        var best = selectSensorTarget(heart, sensor, level, center, shape, sees, chooseBest, candidates, false, order);
        if (started != 0) CoreProfiler.endWork(heart, CoreProfiler.Work.SENSOR_SCAN, started, 1);
        return best;
    }

    private static SightMemory.Target selectSensorTarget(HeartBlockEntity heart, VirtualModule sensor, ServerLevel level,
                                                          Vec3 center, SensorShape shape, Predicate<LivingEntity> sees,
                                                          boolean chooseBest, List<LivingEntity> candidates,
                                                          boolean checkTracking, ModuleTargets.TargetOrder order) {
        SightMemory.Target best = null;
        LivingEntity previous = null;
        double bestDamage = 0;
        double bestDistance = Double.POSITIVE_INFINITY;
        boolean damagePriority = chooseBest && order.core() != null && heart.relations().targetDamagePriority();
        long now = damagePriority ? level.getGameTime() : 0;
        for (var entity : candidates) {
            if (checkTracking && !ModuleTargets.matchesTrackingTarget(heart, sensor, entity)) continue;
            var point = targetCenter(level, entity);
            var delta = point.subtract(center);
            if (!shape.contains(delta)) continue;
            var id = entity.getUUID();
            double damage = damagePriority ? heart.targetDamageScore(id, now) : 0;
            if (damage < bestDamage) continue;
            int rank = best == null ? 0 : order.compare(entity, previous);
            double distance = delta.lengthSqr();
            if (best != null && damage == bestDamage && (rank > 0 || rank == 0
                    && (distance > bestDistance || distance == bestDistance && id.compareTo(best.id()) >= 0))) continue;
            if (!sees.test(entity)) continue;
            best = new SightMemory.Target(id, point, true);
            if (!chooseBest) break;
            bestDamage = damage;
            previous = entity;
            bestDistance = distance;
        }
        return best;
    }
}
