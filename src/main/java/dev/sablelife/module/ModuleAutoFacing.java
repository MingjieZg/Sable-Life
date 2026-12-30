package dev.sablelife.module;

import dev.sablelife.heart.*;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.sense.SensorGeometry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** One active facing controller per axis, shared with Travel; Teleport keeps exclusive pose ownership. */
public final class ModuleAutoFacing {
    private final Map<UUID,String> states=new HashMap<>();private long tick=Long.MIN_VALUE;
    private static final class FacingLock {
        final SightMemory sight = new SightMemory();
        boolean damageRanked;
    }
    private final Map<UUID, FacingLock> memories = new HashMap<>();
    private final Map<UUID, SightMemory.SourceLink> sourceLinks = new HashMap<>();
    private int revision;
    public void clear(){states.clear();memories.clear();sourceLinks.clear();tick=Long.MIN_VALUE;}
    public String state(UUID id){return states.getOrDefault(id,"idle");}
    public static boolean eligible(LivingEntity target,VirtualModule module){
        if(!target.isAlive()||target.isSpectator())return false;
        if(target instanceof Player player&&player.isCreative())return module.value("facingCreative")==1&&(module.value("target")==0||module.value("target")==2||module.value("target")==4);
        return ModuleTargets.matches(target,module);
    }
    public static LivingEntity selectTarget(ServerLevel level,HeartBlockEntity heart,VirtualModule module,Vec3 pivot){
        if (module.usesSound()) return null;
        if (module.value("facingSource") == 1) {
            var shared = heart.modules().events().previewSensorAim(heart, module.facingSensorId());
            var target = shared == null || !shared.visible() ? null : linkedTarget(level, heart, module, shared);
            if (target != null && SightMemory.enabled(module)
                    && !facingVisible(level, heart, pivot, target, shared.point())) return null;
            return target;
        }
        double range=module.value("facingRange");boolean sight=module.value("lineOfSight")==1;
        var ownBodies=sight?new HashSet<>(SableBodyProbe.inspect(level,heart.getBlockPos()).connectedBodies()):Set.<UUID>of();
        return ModuleTargets.queryForModule(level,heart,module,new AABB(pivot,pivot).inflate(range),e->eligible(e,module)).stream()
                .filter(e->e.getBoundingBox().getCenter().distanceToSqr(pivot)<=range*range)
                .filter(e->!sight||dev.sablelife.sense.SensorGeometry.visible(level,heart.creatureId(),pivot,e.getBoundingBox().getCenter(),e instanceof ModuleTargets.LifeTarget?e.getUUID():null,ownBodies))
                .min(ModuleTargets.comparator(heart, module,e->e.getBoundingBox().getCenter().distanceToSqr(pivot)).thenComparing(e->e.getUUID().toString())).orElse(null);
    }
    private static LivingEntity linkedTarget(ServerLevel level, HeartBlockEntity heart, VirtualModule module, SightMemory.Target aim) {
        var sensor = heart.modules().find(module.facingSensorId());
        var target = sensor == null ? null : ModuleTargets.resolveForModule(level, aim.id(), heart, sensor);
        if (target instanceof Player player && player.isCreative() && module.value("facingCreative") == 0) return null;
        return target;
    }

    private static boolean facingVisible(ServerLevel level, HeartBlockEntity heart, Vec3 pivot, LivingEntity target, Vec3 point) {
        var own = new HashSet<>(SableBodyProbe.inspect(level, heart.getBlockPos()).connectedBodies());
        return SensorGeometry.visible(level, heart.creatureId(), pivot, point,
                target instanceof ModuleTargets.LifeTarget ? target.getUUID() : null, own);
    }

    Vec3 facingPoint(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 pivot) {
        boolean altitude = module.type().equals(VirtualModule.ALTITUDE);
        var order = altitude ? null : heart.modules().commandTarget().current(level, CommandTarget.AUTO_FACING);
        if (order != null) {
            memories.remove(module.id());
            sourceLinks.remove(module.id());
            var aim = order.resolve(level, module.value("facingCreative") == 1);
            if (aim == null || SightMemory.enabled(module)
                    && !SensorGeometry.commandVisible(level, heart, pivot, aim.point(), order.lifeId())) return null;
            return aim.point();
        }
        if (module.usesSound()) {
            memories.remove(module.id());
            sourceLinks.remove(module.id());
            return heart.modules().sounds().destination(heart,module,true);
        }
        if (module.value("facingSource") == 1) {
            memories.remove(module.id());
            var shared = heart.modules().events().sensorAim(heart, module.facingSensorId());
            var target = shared == null ? null : linkedTarget(level, heart, module, shared);
            var link = sourceLinks.computeIfAbsent(module.id(), ignored -> new SightMemory.SourceLink());
            return link.follow(module.facingSensorId(), target == null ? null : shared, SightMemory.enabled(module),
                    point -> true, point -> facingVisible(level, heart, pivot, target, point));
        }
        double range = module.value("facingRange");
        double rangeSquared = range * range;
        if (altitude ? module.value("facingSource") == 2
                : module.value("trigger") == 4 && heart.modules().moveTarget(module.id()) != null) {
            memories.remove(module.id());
            var inherited = heart.modules().moveAim(module.id());
            var target = inherited == null ? null : ModuleTargets.resolveForModule(level, inherited.id(), heart, module);
            if (target == null || !eligible(target, module)) {
                sourceLinks.remove(module.id());
                return null;
            }
            boolean sight = SightMemory.enabled(module);
            var action = heart.modules().moveAction(module.id());
            if (action != null) {
                var link = sourceLinks.computeIfAbsent(module.id(), ignored -> new SightMemory.SourceLink());
                return link.follow(action.table(), inherited, sight, point -> point.distanceToSqr(pivot) <= rangeSquared,
                        point -> facingVisible(level, heart, pivot, target, point));
            }
            sourceLinks.remove(module.id());
            if (inherited.point().distanceToSqr(pivot) > rangeSquared
                    || sight && !facingVisible(level, heart, pivot, target, inherited.point())) return null;
            return inherited.point();
        }
        sourceLinks.remove(module.id());
        int ticks = SightMemory.ticks(module);
        var lock = ticks > 0 ? memories.computeIfAbsent(module.id(), ignored -> new FacingLock()) : null;
        if (lock == null) memories.remove(module.id());
        else {
            var memory = lock.sight;
            long now = level.getGameTime();
            var last = memory.aimAt(now);
            var old = last == null ? null : ModuleTargets.resolveForModule(level, last.id(), heart, module);
            if (old != null && eligible(old, module)) {
                var point = SableBodyProbe.toWorld(level, old.getBoundingBox().getCenter());
                boolean withinCurrent = point.distanceToSqr(pivot) <= rangeSquared;
                boolean withinLast = last.point().distanceToSqr(pivot) <= rangeSquared;
                if (withinCurrent || withinLast) {
                    if (SightMemory.canRecheck(pivot, point) && facingVisible(level, heart, pivot, old, point)) {
                        if (withinCurrent) return retainPoint(level, heart, module, pivot, rangeSquared, lock,
                                memory.see(old.getUUID(), point), now);
                    } else if (withinLast) {
                        var recalled = memory.remember(now, ticks);
                        if (recalled != null) return retainPoint(level, heart, module, pivot, rangeSquared, lock, recalled, now);
                    }
                }
            }
            memory.clear();
            lock.damageRanked = false;
        }
        var target = selectTarget(level, heart, module, pivot);
        if (target == null) return null;
        var point = SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter());
        if (lock != null) {
            lock.damageRanked = ModuleTargets.inherits(module) && heart.relations().targetDamagePriority()
                    && heart.targetDamageScore(target.getUUID(), level.getGameTime()) > 0;
            lock.sight.see(target.getUUID(), point);
        }
        return point;
    }

    private static Vec3 retainPoint(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 pivot,
                                    double rangeSquared, FacingLock lock, SightMemory.Target retained, long now) {
        if (!ModuleTargets.inherits(module) || !heart.relations().targetDamagePriority()) {
            lock.damageRanked = false;
            return retained.point();
        }
        if (lock.damageRanked && heart.damagePriorityCooldown(now) > 0) {
            lock.damageRanked = false;
            var fallback = selectTarget(level, heart, module, pivot);
            return fallback == null ? retained.point() : lock.sight.see(fallback.getUUID(),
                    SableBodyProbe.toWorld(level, fallback.getBoundingBox().getCenter())).point();
        }
        if (Math.floorMod(now, 5) != Math.floorMod(module.id().hashCode(), 5)) return retained.point();
        var candidates = ModuleTargets.damageChallengers(level, heart, retained.id(), module);
        if (candidates.isEmpty()) return retained.point();
        var ownBodies = new HashSet<>(SableBodyProbe.inspect(level, heart.getBlockPos()).connectedBodies());
        var challenger = candidates.stream().filter(target -> eligible(target, module))
                .filter(target -> SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter()).distanceToSqr(pivot) <= rangeSquared)
                .filter(target -> SensorGeometry.visible(level, heart.creatureId(), pivot,
                        SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter()),
                        target instanceof ModuleTargets.LifeTarget ? target.getUUID() : null, ownBodies))
                .min(ModuleTargets.comparator(heart, module, target ->
                        SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter()).distanceToSqr(pivot))
                        .thenComparing(target -> target.getUUID().toString())).orElse(null);
        if (challenger == null) return retained.point();
        lock.damageRanked = true;
        return lock.sight.see(challenger.getUUID(), SableBodyProbe.toWorld(level, challenger.getBoundingBox().getCenter())).point();
    }

    public void tick(HeartBlockEntity heart,boolean movementBusy){tick(heart,movementBusy,false);}
    public void tick(HeartBlockEntity heart,boolean movementBusy,boolean preserveTranslation){
        tick(heart,movementBusy,preserveTranslation,false,false);
    }
    void tick(HeartBlockEntity heart,boolean movementBusy,boolean preserveTranslation,boolean yawClaimed,boolean pitchClaimed){
        if(!(heart.getLevel() instanceof ServerLevel level))return;
        if(!heart.operational()||!heart.wireless().master()){clear();return;}
        if (revision != heart.modules().revision()) { memories.clear(); sourceLinks.clear(); }
        revision = heart.modules().revision();
        if(tick==level.getGameTime())return;tick=level.getGameTime();var keep=new HashSet<UUID>();
        Quaterniond pending=null;
        Vec3 pendingPivot=null;
        List<LinearMovementGeometry.Body> bodies=null, destination=null;
        boolean checkCollision=false;
        var hover = heart.modules().hoverAnchor();
        var locks = hover.locks();
        for(var module:heart.modules().all()){
            boolean follow = module.type().equals(RelativeFollow.TYPE);
            if(follow ? heart.modules().follow().direction(module)==null : !module.type().equals("auto_facing"))continue;
            keep.add(module.id());
            boolean horizontal = module.value("facingHorizontal") == 1;
            boolean vertical = module.value("facingVertical") == 1;
            if ((!horizontal && !vertical) || !HeartModules.triggered(module, heart)) {
                memories.remove(module.id());
                sourceLinks.remove(module.id());
                states.put(module.id(), !horizontal && !vertical ? "axes_off" : "idle");
                continue;
            }
            boolean controlled=(!horizontal || yawClaimed) && (!vertical || pitchClaimed);
            horizontal &= !locks.yaw() && !yawClaimed;
            vertical &= !locks.pitch() && !pitchClaimed;
            if (!horizontal && !vertical && !controlled) { states.put(module.id(),"busy"); continue; }
            if ((movementBusy || controlled) && !memories.containsKey(module.id()) && !sourceLinks.containsKey(module.id())) { states.put(module.id(), "busy"); continue; }
            var center=SableBodyProbe.toWorld(level,heart.getBlockPos().getCenter());
            var aim=follow ? null : facingPoint(level,heart,module,center);
            var pivot=hover.active() ? hover.rotationPivot(heart) : center;
            if (pivot==null) { states.put(module.id(),"blocked"); continue; }
            if(movementBusy||controlled){states.put(module.id(),"busy");continue;}
            var target=follow ? pivot.add(heart.modules().follow().direction(module)) : aim;
            if(target==null){states.put(module.id(),"no_target");continue;}
            yawClaimed |= horizontal;
            pitchClaimed |= vertical;
            var anchor=module.anchors().getFirst();var marked=anchor.body(heart);if(marked==null)continue;
            var orientation=new Quaterniond(marked.logicalPose().orientation());
            if (pending!=null) orientation.premul(pending);
            var localFront=Vec3.atLowerCornerOf(anchor.face().getNormal());
            var front=ContactBox.rotate(orientation,localFront);
            if(!vertical&&front.x*front.x+front.z*front.z<1e-8){states.put(module.id(),"front_invalid");continue;}
            if (bodies==null) bodies=LinearMovementGeometry.capture(heart);
            if(bodies.isEmpty()){states.put(module.id(),"blocked");continue;}
            double radius=AutoFacingGeometry.radius(bodies,pivot);
            boolean collision = module.value("facingCollision") != 0;
            double degrees = module.value("facingSpeed") / 20;
            if (collision) degrees = Math.min(degrees, Math.toDegrees(4 / radius));
            var desired = target.subtract(pivot);
            Quaterniond turn;
            if (!horizontal) {
                var markedUp = AutoFacingGeometry.aimOffset(orientation, localFront, 0, 1);
                turn = AutoFacingGeometry.pitchOnly(front, desired, markedUp, module.value("facingOffsetUp"), degrees);
            } else {
                var offset = AutoFacingGeometry.aimOffset(orientation, localFront, module.value("facingOffsetLeft"),
                        vertical ? module.value("facingOffsetUp") : 0);
                var reference = AutoFacingGeometry.aimReference(front, desired, offset, vertical);
                turn = reference == null ? null : AutoFacingGeometry.turn(reference, desired, vertical, degrees);
            }
            if (turn == null) { states.put(module.id(), "offset_unreachable"); continue; }
            double angle=2*Math.acos(Math.min(1,Math.abs(turn.w)));if(angle<1e-5){states.put(module.id(),"tracking");continue;}
            collision |= checkCollision;
            if (pending!=null) turn.mul(pending);
            boolean clear=!collision || (pending==null ? AutoFacingGeometry.clearTurn(level,bodies,pivot,turn,radius)
                    : AutoFacingGeometry.clearCombinedTurn(level,bodies,pivot,turn,radius)),verticalBlocked=false;
            if(!clear && vertical && horizontal){
                // A blocked pitch must not veto an otherwise safe horizontal turn.
                var horizontalOffset=AutoFacingGeometry.aimOffset(orientation,localFront,module.value("facingOffsetLeft"),0);
                var horizontalReference=AutoFacingGeometry.aimReference(front,desired,horizontalOffset,false);
                if(horizontalReference==null){states.put(module.id(),"offset_unreachable");continue;}
                turn=AutoFacingGeometry.turn(horizontalReference,desired,false,degrees);
                clear=AutoFacingGeometry.clearTurn(level,bodies,pivot,turn,radius);verticalBlocked=clear;
                if(clear&&2*Math.acos(Math.min(1,Math.abs(turn.w)))<1e-5){states.put(module.id(),"vertical_blocked");continue;}
            }
            var physics=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(level);
            if(!clear||physics==null){states.put(module.id(),CollisionWorkBudget.exhausted(level)?"budget":"blocked");continue;}
            var rotated=AutoFacingGeometry.rotated(bodies,pivot,turn);
            if(!LinearMovementGeometry.loadedDestination(level,rotated)){states.put(module.id(),"blocked");continue;}
            pending=turn;
            pendingPivot=pivot;
            destination=rotated;
            checkCollision=collision;
            states.put(module.id(),verticalBlocked?"vertical_blocked":"tracking");
        }
        if (pending!=null) {
            var pipeline=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(level).getPipeline();
            for (var body:destination) {
                var velocity=preserveTranslation ? pipeline.getLinearVelocity(body.body(),new Vector3d())
                        : new Vector3d(body.body().latestLinearVelocity);
                pipeline.resetVelocity(body.body());
                pipeline.teleport(body.body(),body.position(),body.rotation());
                pipeline.addLinearAndAngularVelocity(body.body(),velocity,new Vector3d());
            }
            heart.modules().movementTurned(heart,pendingPivot,pending);
            dev.sablelife.ownership.LoadedCoreIndex.geometryChanged(level);
        }
        states.keySet().retainAll(keep);memories.keySet().retainAll(keep);sourceLinks.keySet().retainAll(keep);
    }
}
