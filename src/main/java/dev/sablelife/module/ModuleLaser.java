package dev.sablelife.module;

import dev.sablelife.attack.ModuleDamage;
import dev.sablelife.combat.SegmentBoxContact;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.sense.SensorGeometry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.*;

/** Charge, then emit a finite beam burst. Redstone withdrawal cancels either phase. */
public final class ModuleLaser {
    private static final Vec3 UNIFORM_CONTACT = new Vec3(1, 1, 1);
    private record ShieldContact(LivingEntity defender, Vec3 point, double fraction, DamageSource source) {}

    private static final class State {
        long ready, fireAt, finishAt, nextHit;
        final LaserBlockCut.Front cut=new LaserBlockCut.Front();
        int hits;
        boolean casting, firing;
        ModuleTargets.AttackAim preferred;
        LivingEntity target;
        List<State> beams = List.of();
        Vec3 trackedDirection, aimPoint, visiblePoint;
        final SightMemory memory = new SightMemory();
        boolean fired;
        int revision;
        long nextWarning;
        boolean warningUpdated;
        long trackedAt = Long.MIN_VALUE;
        final Set<UUID> viewers=new HashSet<>();
    }
    private final Map<UUID, State> states = new HashMap<>();
    private ServerLevel level;
    public Vec3 aimPoint(UUID id) { var state = states.get(id); return state == null || state.beams.isEmpty() ? null : state.beams.getFirst().aimPoint; }
    public int beamCount(UUID id) { var state = states.get(id); return state == null ? 0 : state.beams.size(); }
    public String phase(UUID id) { var s = states.get(id); return s == null || !s.casting ? "waiting" : s.firing ? "firing" : "charging"; }
    public void clear() { if (level != null) states.keySet().forEach(this::stop); states.clear(); level = null; }
    private UUID audioOwner;
    private void stop(UUID id) {
        var visualId=audioOwner==null?id:audioOwner;
        sound(visualId, "", Vec3.ZERO, true);
        var state=states.get(id);
        if(state!=null)hide(visualId,state);
    }
    private void hide(UUID id,State state){
        for(var viewer:state.viewers){
            var player=level.getServer().getPlayerList().getPlayer(viewer);
            if(player!=null&&player.level()==level)net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,LaserVisual.stop(id));
        }
        state.viewers.clear();
    }
    private void sound(UUID id, String sound, Vec3 point, boolean stop) {
        if (!stop && sound.isEmpty()) return;
        for (var player : level.players()) if (stop || player.position().distanceToSqr(point) <= 128 * 128)
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new ModuleNetworking.ModuleSound(id, sound, stop, point, 1, 1));
    }
    private static boolean nearBeam(Vec3 point, Vec3 start, Vec3 end) {
        var ray = end.subtract(start);
        double lengthSquared = ray.lengthSqr();
        if (lengthSquared < 1e-8) return false;
        double fraction = Math.clamp(point.subtract(start).dot(ray) / lengthSquared, 0, 1);
        return point.distanceToSqr(start.lerp(end, fraction)) <= 64 * 64;
    }

    private static boolean eligible(LivingEntity e, VirtualModule m) {
        return ModuleTargets.matches(e,m);
    }

    private static ShieldContact nearestShield(ServerLevel level, Vec3 start, Vec3 end, Vec3 direction, double radius) {
        var bounds = new AABB(start, end).inflate(radius);
        var incoming = direction.normalize().scale(2);
        ShieldContact nearest = null;
        for (var defender : level.getEntitiesOfClass(LivingEntity.class, bounds,
                e -> e.isAlive() && !e.isSpectator() && !(e instanceof Player player && player.isCreative()) && e.isBlocking())) {
            var contact = SegmentBoxContact.closest(start, end, defender.getBoundingBox(), UNIFORM_CONTACT);
            if (nearest != null && contact.fraction() >= nearest.fraction()) continue;
            var point = start.lerp(end, contact.fraction());
            if (point.distanceToSqr(contact.point()) > radius * radius) continue;
            var source = ModuleDamage.physical(level, defender.position().subtract(incoming));
            if (defender.isDamageSourceBlocked(source)) nearest = new ShieldContact(defender, point, contact.fraction(), source);
        }
        return nearest;
    }

    public static List<LivingEntity> acquireTargets(ServerLevel level, HeartBlockEntity heart, VirtualModule m, Vec3 start) {
        return acquireTargets(level, heart, m, start, ModuleTargets.attackAim(heart, m), false);
    }

    private static List<LivingEntity> acquireTargets(ServerLevel level, HeartBlockEntity heart, VirtualModule m, Vec3 start,
                                                     ModuleTargets.AttackAim aim, boolean remember) {
        double range = m.value("beamLength");
        var bounds = new AABB(start, start).inflate(range);
        java.util.function.ToDoubleFunction<LivingEntity> distance = target ->
                ModuleTargets.attackPoint(level, heart, m, target, aim).distanceToSqr(start);
        java.util.function.Predicate<LivingEntity> eligible = target -> eligible(target, m) && distance.applyAsDouble(target) <= range * range;
        var order = ModuleTargets.comparator(heart, m, distance);
        boolean multiple = m.value("targetMultiple") == 1;
        return ModuleTargets.attackResults(level, heart, m, bounds, eligible, order,
                target -> canSee(level, heart, m, start, target) ? target : null, aim, multiple, remember)
                .limit(multiple ? 64 : 1).toList();
    }

    static Vec3 trackingPoint(ServerLevel level, LivingEntity target) {
        return SableBodyProbe.toWorld(level, target instanceof net.minecraft.world.entity.player.Player
                ? ModuleTargets.upperChest(target) : target.getBoundingBox().getCenter());
    }

    static boolean canSee(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 origin, LivingEntity target) {
        return !SightMemory.enabled(module) || SensorGeometry.attackVisible(level, heart.creatureId(), origin, trackingPoint(level, target),
                target instanceof ModuleTargets.LifeTarget ? target.getUUID() : null);
    }

    private static Vec3 aimPoint(ServerLevel level, HeartBlockEntity heart, VirtualModule m, LivingEntity target, ModuleTargets.AttackAim aim) {
        var observation = aim == null || !aim.id().equals(target.getUUID()) ? null : aim.observation(heart, m);
        return !SightMemory.enabled(m) && observation != null && !observation.visible() ? observation.point() : trackingPoint(level, target);
    }

    private static Vec3 direction(HeartBlockEntity heart, VirtualModule m, State state) {
        if(m.emitter()!=null)return m.emitter().direction();
        if (m.value("laserAim") == 1) {
            if (state.target == null) return state.trackedDirection;
            var origin = ModuleCombat.nozzle(heart,m);
            long now = heart.getLevel().getGameTime();
            state.warningUpdated = false;
            if (state.aimPoint == null) state.aimPoint = state.visiblePoint;
            if (state.trackedAt != now) {
                if (!state.firing && now >= state.nextWarning) {
                    state.aimPoint = state.visiblePoint;
                    state.nextWarning = now + Math.max(1, Math.round(1 / m.value("laserTracking")));
                    state.warningUpdated = true;
                } else if (state.firing && now > state.fireAt) {
                    state.aimPoint = pursue(state.aimPoint, state.visiblePoint, m.value("laserFollow"));
                }
                state.trackedDirection = state.aimPoint.subtract(origin).normalize();
                state.trackedAt = now;
            }
            return state.trackedDirection;
        }
        var direction = ModuleCombat.direction(heart, m);
        if (sweeping(m) && state.casting) {
            long now = heart.getLevel().getGameTime();
            var rotation = m.anchors().getFirst().body(heart).logicalPose().orientation();
            double horizontal = m.value("sweepAngle"), vertical = m.value("verticalSweepAngle");
            direction = sweep(direction, new org.joml.Quaterniond(rotation), horizontal, vertical,
                    LaserSweep.fraction(horizontal, m.value("sweepSpeed"), now - state.fireAt, state.finishAt - state.fireAt),
                    LaserSweep.fraction(vertical, m.value("verticalSweepSpeed"), now - state.fireAt, state.finishAt - state.fireAt));
        }
        return direction;
    }
    public static Vec3 pursue(Vec3 current, Vec3 target, double blocksPerTick) {
        var delta = target.subtract(current);
        return current.add(delta.scale(Math.min(1, Math.max(0, blocksPerTick) / Math.max(1e-12, delta.length()))));
    }
    public static Vec3 track(Vec3 current, Vec3 desired, double speed) {
        if (desired.lengthSqr() < 1e-12) return current;
        if (current.lengthSqr() < 1e-12) return desired;
        current = current.normalize(); desired = desired.normalize();
        double dot = Math.clamp(current.dot(desired), -1, 1);
        double fraction = LaserTracking.fraction(dot, speed);
        if (fraction >= 1) return desired;
        var axis = current.cross(desired);
        // Exactly opposite vectors still need a stable, finite turning axis.
        if (axis.lengthSqr() < 1e-12) axis = current.cross(Math.abs(current.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        axis = axis.normalize();
        return dev.sablelife.attack.ContactBox.rotate(new org.joml.Quaterniond().rotationAxis(Math.acos(dot) * fraction, axis.x, axis.y, axis.z), current).normalize();
    }
    public static Vec3 sweep(Vec3 direction, org.joml.Quaterniond body, double horizontal, double vertical, double progress) {
        return sweep(direction, body, horizontal, vertical, progress, progress);
    }
    public static Vec3 sweep(Vec3 direction, org.joml.Quaterniond body, double horizontal, double vertical, double horizontalProgress, double verticalProgress) {
        var up = dev.sablelife.attack.ContactBox.rotate(body, new Vec3(0, 1, 0));
        var yaw = new org.joml.Quaterniond().rotationAxis(Math.toRadians(horizontal) * (horizontalProgress - .5), up.x, up.y, up.z);
        var forward = dev.sablelife.attack.ContactBox.rotate(yaw, direction);
        var side = forward.cross(up);
        if (side.lengthSqr() < 1e-8)
            side = dev.sablelife.attack.ContactBox.rotate(yaw, dev.sablelife.attack.ContactBox.rotate(body, new Vec3(1, 0, 0)));
        side = side.normalize();
        return dev.sablelife.attack.ContactBox.rotate(
                new org.joml.Quaterniond().rotationAxis(Math.toRadians(vertical) * (verticalProgress - .5), side.x, side.y, side.z), forward);
    }

    private static boolean sweeping(VirtualModule m) {
        return m.value("laserAim") == 0 && (m.value("sweepAngle") != 0 || m.value("verticalSweepAngle") != 0);
    }

    private static boolean continuousVisual(VirtualModule m) {
        return m.value("laserVisualStyle") == 0;
    }

    private static boolean canTrack(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                    LivingEntity target, Vec3 origin, double range, ModuleTargets.AttackAim aim) {
        return validTarget(level, heart, module, target)
                && ModuleTargets.attackPoint(level, heart, module, target, aim).distanceToSqr(origin) <= range * range;
    }

    private static boolean validTarget(ServerLevel level, HeartBlockEntity heart, VirtualModule module, LivingEntity target) {
        return target != null && target.level() == level && eligible(target, module)
                && dev.sablelife.heart.CoreRelations.targetAllowed(level, heart.creatureId(), target);
    }

    private SightMemory.Target observeBeam(HeartBlockEntity heart, VirtualModule module, State beam, Vec3 origin, double range, long now) {
        var target = beam.target;
        if (!validTarget(level, heart, module, target)) return null;
        var point = trackingPoint(level, target);
        var last = beam.memory.lastSeen();
        double squaredRange = range * range;
        boolean liveInRange = ModuleTargets.attackPoint(level, heart, module, target, null).distanceToSqr(origin) <= squaredRange;
        boolean lastInRange = last != null && last.point().distanceToSqr(origin) <= squaredRange;
        if (!liveInRange && !lastInRange) return null;
        if (SightMemory.canRecheck(origin, point) && canSee(level, heart, module, origin, target))
            return liveInRange ? beam.memory.see(target.getUUID(), point) : null;
        return lastInRange ? beam.memory.remember(now, SightMemory.ticks(module)) : null;
    }

    private void drawLastAim(HeartBlockEntity heart, VirtualModule module, State beam, Vec3 origin, double range, Vec3 point) {
        beam.visiblePoint = point;
        beam.firing = false;
        var rememberedDirection = direction(heart, module, beam);
        if (beam.warningUpdated)
            draw(level, null, module, origin,
                    SensorGeometry.attackBeamEnd(level, heart.creatureId(), origin, origin.add(rememberedDirection.scale(range))), true);
    }
    public static DustParticleOptions color(VirtualModule m) {
        return new DustParticleOptions(ModuleColors.vector(m,"beamColor"),(float)Math.clamp(m.value("beamWidth")*2,.2,4));
    }
    private static void draw(ServerLevel level, ServerPlayer viewer, VirtualModule m, Vec3 start, Vec3 end, boolean charge) {
        boolean baseVisible = viewer != null || charge || !continuousVisual(m);
        boolean customVisible = !charge && viewer == null && !m.particles().isEmpty();
        if (!baseVisible && !customVisible) return;
        int count = Math.clamp((int) Math.ceil(start.distanceTo(end) * 3), 2, 192);
        var dust = charge ? new DustParticleOptions(new Vector3f(.7F,.7F,.7F), .4F) : color(m);
        if (baseVisible) for (int i = 0; i <= count; i++) {
            var p = start.lerp(end, (double) i / count);
            if (viewer != null) level.sendParticles(viewer, dust, true, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            else if (baseVisible) dev.sablelife.module.ModuleParticles.send(level, dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        if (customVisible) {
            int samples = LaserSweep.particleSamples(start.distanceTo(end), m.value("laserParticleSpacing"));
            for (int i = 0; i < samples; i++) {
                var p = start.lerp(end, (double) i / Math.max(1, samples - 1));
                var particle = m.particleEntry(m.particles().get((i + (int) (level.getGameTime() % m.particles().size())) % m.particles().size()));
                if (particle != null) dev.sablelife.module.ModuleParticles.send(level, particle, p.x, p.y, p.z, 1, m.value("beamWidth") / 2, m.value("beamWidth") / 2, m.value("beamWidth") / 2, 0);
            }
        }
    }
    private static Vec3 previewEnd(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 start, Vec3 direction) {
        return SensorGeometry.attackBeamEnd(level, heart.creatureId(), start, start.add(direction.scale(module.value("beamLength"))));
    }

    public static void preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule m) {
        MarkingSessions.previewLaunch(player,heart,m);
        var level = (ServerLevel) player.level(); var state = new State();
        var origin = ModuleCombat.nozzle(heart,m);
        if (m.value("laserAim") == 1) {
            for (var target : acquireTargets(level, heart, m, origin)) {
                var preview = new State(); preview.target = target;
                preview.visiblePoint = trackingPoint(level, target);
                var dir = direction(heart, m, preview); var start = origin;
                draw(level, player, m, start, previewEnd(level, heart, m, start, dir), false);
            }
            return;
        }
        var dir = direction(heart, m, state); var start = origin;
        draw(level, player, m, start, previewEnd(level, heart, m, start, dir), false);
        if (sweeping(m)) {
            var rotation = new org.joml.Quaterniond(m.anchors().getFirst().body(heart).logicalPose().orientation());
            for (int edge = 0; edge < 2; edge++) {
                dir = sweep(ModuleCombat.direction(heart,m), rotation, m.value("sweepAngle"), m.value("verticalSweepAngle"), edge); start = origin;
                draw(level, player, m, start, previewEnd(level, heart, m, start, dir), true);
            }
        }
    }
    public void tick(HeartBlockEntity heart){tickModules(heart,heart.modules().all(),false);}
    public void tickEmitter(HeartBlockEntity heart,VirtualModule module){audioOwner=module.audioId();tickModules(heart,List.of(module),true);}
    private void tickModules(HeartBlockEntity heart,List<VirtualModule> modules,boolean external) {
        if (!(heart.getLevel() instanceof ServerLevel server)) return;
        level = server.getServer().getLevel(server.dimension()); if (level == null) return;
        long now = level.getGameTime(); var active = new HashSet<UUID>();
        for (var m : modules) {
            if (!external && m.type().equals("laser")) HeartModules.latchDetachedMark(m, heart);
            if (!m.type().equals("laser") || !external&&!HeartModules.triggered(m, heart)) continue;
            active.add(m.id()); var s = states.computeIfAbsent(m.id(), ignored -> new State());
            var origin = ModuleCombat.nozzle(heart,m);
            boolean tracking = m.value("laserAim") == 1;
            double range = m.value("beamLength");
            if (!s.casting) {
                if (now < s.ready || !external&&!heart.modules().hurtTriggers.start(m)) continue;
                s.preferred = tracking ? ModuleTargets.attackAim(heart, m) : null;
                if (tracking) {
                    var targets = acquireTargets(level, heart, m, origin, s.preferred, true);
                    if (targets.isEmpty()) continue;
                    s.beams = targets.stream().map(target -> { var beam = new State(); beam.target = target; return beam; }).toList();
                } else s.beams = List.of(new State());
                if(!dev.sablelife.heart.SurvivalTokens.chargeCast(heart,m,s.beams.size())){s.beams=List.of();s.ready=now+5;continue;}
                s.casting = true; s.firing = false; s.hits = 0; s.revision = heart.modules().revision(); s.fired = false;
                s.fireAt = now + (long) m.value("chargeTime");
                s.finishAt = s.fireAt + (long) m.value("beamHits") * (long) m.value("hitInterval");
                s.nextHit = s.fireAt;
                for (var beam : s.beams) { beam.casting = true; beam.fireAt = s.fireAt; beam.finishAt = s.finishAt; }
                ModuleAudio.playMarked(level, heart, m, "chargeSound", origin);
            }
            if (now >= s.finishAt) {
                stop(m.id()); if(!external)heart.modules().hurtTriggers.completed(m); s.casting = false; s.beams = List.of(); s.ready = now + (long) m.value("interval"); continue;
            }
            if (now >= s.fireAt) {
                if (s.preferred != null && (!s.fired || s.preferred.followsMove())) {
                    var primary = ModuleTargets.resolve(level, s.preferred.id(), heart.creatureId());
                    if (!s.preferred.available(heart, m) || !canTrack(level, heart, m, primary, origin, range, s.preferred)
                            || !canSee(level, heart, m, origin, primary)) {
                        stop(m.id());
                        if (!external) heart.modules().hurtTriggers.completed(m);
                        s.casting = false;
                        s.beams = List.of();
                        s.ready = now + (long) m.value("interval");
                        continue;
                    }
                }
                if (!s.firing) {
                    stop(m.id());
                    s.firing = true;
                }
            }
            boolean hit = s.firing && now >= s.nextHit && s.hits < m.value("beamHits");
            if (hit) { s.nextHit = now + (long) m.value("hitInterval"); s.hits++; }
            boolean shieldBlockable = s.firing && m.value(ModuleFields.LASER_BLOCKABLE) == 1;
            double radius = shieldBlockable || hit ? m.value("beamWidth") / 2 : 0;
            var damaged = new HashSet<UUID>();
            var visualEnds=new ArrayList<LaserVisual.End>();
            List<LaserVisual.End> worldEnds = range > 192 ? new ArrayList<>() : List.of();
            var body=!external&&s.firing&&continuousVisual(m)?m.anchors().getFirst().body(heart):null;
            for (var beam : s.beams) {
                if (tracking) {
                    var target = beam.target;
                    int memoryTicks = SightMemory.ticks(m);
                    if (s.preferred == null && memoryTicks > 0 && s.revision == heart.modules().revision()) {
                        var observation = observeBeam(heart, m, beam, origin, range, now);
                        if (observation == null) {
                            beam.memory.clear();
                            beam.target = null;
                            continue;
                        }
                        if (!observation.visible()) {
                            drawLastAim(heart, m, beam, origin, range, observation.point());
                            continue;
                        }
                        beam.visiblePoint = observation.point();
                    } else if (!canTrack(level, heart, m, target, origin, range, s.preferred)) {
                        beam.memory.clear();
                        if (!beam.firing || beam.trackedDirection == null) continue;
                        beam.target = null;
                    } else if (canSee(level, heart, m, origin, target)) {
                        beam.visiblePoint = aimPoint(level, heart, m, target, s.preferred);
                        beam.memory.clear();
                    } else if (memoryTicks == 0 && beam.firing && beam.trackedDirection != null
                            && (s.preferred == null || !s.preferred.followsMove())) {
                        // An emitted legacy burst keeps its last heading; terrain still clips the beam.
                        beam.target = null;
                    } else {
                        var observed = s.preferred == null ? null : s.preferred.observation(heart, m);
                        if (observed != null && observed.id().equals(target.getUUID()) && !observed.visible())
                            drawLastAim(heart, m, beam, origin, range, observed.point());
                        continue;
                    }
                }
                beam.firing = s.firing;
                if (s.firing && !s.fired) {
                    s.fired = true;
                    ModuleAudio.play(level, m, "fireSound", origin);
                }
                var dir = direction(heart, m, beam); var start = origin;
                var destination = start.add(dir.scale(range));
                var endpoint = range > 128 ? SensorGeometry.loadedAttackEnd(level, start, destination) : destination;
                if (endpoint.distanceToSqr(start) < 1e-8) continue;
                var shield = shieldBlockable ? nearestShield(level, start, endpoint, dir, radius) : null;
                var limit = shield == null ? endpoint : shield.point();
                var end = s.firing && m.value("laserBreakBlocks") == 1
                        ? LaserBlockCut.cut(level, heart, m, start, limit, beam.cut, now, shield != null)
                        : SensorGeometry.beamEnd(level, heart.creatureId(), start, limit);
                boolean reachedLimit = end.distanceToSqr(limit) <= 1e-6;
                if(s.firing&&continuousVisual(m)){
                    boolean local=body!=null&&!tracking&&end.distanceToSqr(destination)<1e-6;
                    visualEnds.add(new LaserVisual.End(local?body.logicalPose().transformPositionInverse(end):end,local));
                    if (range > 192) worldEnds.add(new LaserVisual.End(end, false));
                }
                if (s.firing || (tracking ? beam.warningUpdated : now % 4 == 0)) draw(level, null, m, start, end, !s.firing);
                if (!s.firing) {
                    ModuleParticles.send(level, color(m), start.x, start.y, start.z, 3, .15, .15, .15, 0);
                    continue;
                }
                if (!reachedLimit) SurfaceFieldImpact.terrainEnd(heart, m, end, dir);
                if (!hit) continue;
                if (shield != null && reachedLimit) {
                    var defender = shield.defender();
                    if (m.value("damage") > 0 && eligible(defender, m) && !heart.relations().isOwner(defender)
                            && damaged.add(defender.getUUID())) {
                        ModuleDamage.hurt(defender, shield.source(), (float) m.value("damage"), heart, m);
                    }
                } else shield = null;
                for (var victim : ModuleTargets.damageQuery(level, heart.creatureId(), new AABB(start, end).inflate(radius), e -> eligible(e, m))) {
                    var box = victim.getBoundingBox().inflate(radius);
                    if (!box.contains(start) && box.clip(start, end).isEmpty()) continue;
                    var intersection = SegmentBoxContact.closest(start, shield == null ? end : endpoint, victim.getBoundingBox(), UNIFORM_CONTACT);
                    if (shield != null && (victim == shield.defender() || intersection.fraction() >= shield.fraction())) continue;
                    var contact = intersection.point();
                    boolean clear = tracking && victim instanceof net.minecraft.world.entity.player.Player
                            ? SensorGeometry.attackVisible(level, heart.creatureId(), start, contact, null)
                            : ModuleTargets.visible(level, heart.creatureId(), start, victim);
                    if (!clear) continue;
                    if (damaged.add(victim.getUUID())) {
                        SurfaceFieldImpact.entity(heart,m,contact,dir,victim.getUUID());
                        ModuleDamage.hurt(victim, ModuleDamage.named(ModuleDamage.physical(level),heart), (float) m.value("damage"),heart,m);
                    }
                }
            }
            var visualId=audioOwner==null?m.id():audioOwner;
            if(visualEnds.isEmpty()){hide(visualId,s);continue;}
            var color=ModuleColors.vector(m,"beamColor");
            int rgb=(Math.round(color.x*255)<<16)|(Math.round(color.y*255)<<8)|Math.round(color.z*255);
            var packet=new LaserVisual(visualId,body==null?null:body.getUniqueId(),origin,
                    body==null?null:body.logicalPose().transformPositionInverse(origin),(float)m.value("beamWidth"),rgb,visualEnds);
            LaserVisual remotePacket = null;
            for (var player : level.players()) {
                var point = SableBodyProbe.toWorld(level, player.position());
                LaserVisual visible = packet;
                if (point.distanceToSqr(origin) > 192 * 192) {
                    if (worldEnds.stream().noneMatch(end -> nearBeam(point, origin, end.point()))
                            || !VisualBudget.allow(player, 1)) continue;
                    if (remotePacket == null) remotePacket = new LaserVisual(visualId, null, origin, null,
                            (float) m.value("beamWidth"), rgb, worldEnds);
                    visible = remotePacket;
                }
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, visible);
                s.viewers.add(player.getUUID());
            }
        }
        for (var id : List.copyOf(states.keySet())) if (!active.contains(id)) { stop(id); states.remove(id); }
    }
}
