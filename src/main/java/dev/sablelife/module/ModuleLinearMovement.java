package dev.sablelife.module;

import dev.sablelife.api.core.OwnerIdentity;
import dev.sablelife.heart.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** At most one displacement controls a connected machine; Forced paths use frozen translation origins so terrain response cannot erase forward progress. */
public final class ModuleLinearMovement {
    private static final class State {
        boolean powered, redirected;
        Vec3 sound;
        double range;
        CommandTarget.Order lastDestination;
        long request=Long.MIN_VALUE;
        double travelEnd;
        int inputLevel;
        long ready,chargeEnd; boolean paused,gravity,holdStepHeight,altitudeLastTick,builtInStepping,steerable,worldDestination,commanded; final GravityTravel.Session stepping=new GravityTravel.Session(); int phase,configuredAim; Vec3 offset=Vec3.ZERO,direction,goal,forceOrigin,lastCore; double distance,progress,driveSpeed; List<LinearMovementGeometry.Body> bodies=List.of(),forceStart=List.of(); String status="idle"; OwnerIdentity followOwner=OwnerIdentity.EMPTY; }
    public boolean gravityActive(){return gravityMovedThisTick||states.values().stream().anyMatch(s->s.phase>0&&s.gravity);}
    public boolean locksRotation(){return blocksTurning();}
    private boolean controlsHeight;
    private double teleportDistance;
    boolean controlsHeight(){return controlsHeight;}
    public record Plan(Vec3 delta, Vec3 goal, boolean worldDestination, boolean commanded) {
        public Plan(Vec3 delta, Vec3 goal) { this(delta, goal, false, false); }
    }
    private final Map<UUID,State> states=new HashMap<>();
    private long lastTick=Long.MIN_VALUE;
    private boolean movedThisTick,gravityMovedThisTick,teleportedThisTick;
    boolean canDodge(long now) {
        return !(lastTick == now && teleportedThisTick)
                && states.values().stream().noneMatch(s -> s.phase > 0 && (!s.steerable || s.paused));
    }

    boolean dodge(ServerLevel level, HeartBlockEntity heart, List<LinearMovementGeometry.Body> bodies, Vec3 delta) {
        if (!LinearMovementGeometry.move(level, bodies, delta)) return false;
        // Impacts can arrive on either side of the motion tick. Reserve this tick so a
        // scheduled Travel cannot overwrite the teleport before physics publishes its pose.
        lastTick = level.getGameTime();
        movedThisTick = teleportedThisTick = true;
        teleportDistance = delta.length();
        for (var entry : states.entrySet()) {
            var state = entry.getValue();
            if (state.phase == 0) continue;
            var travel = heart.modules().find(entry.getKey());
            if (travel != null) pauseTravel(level, heart, state, travel);
        }
        return true;
    }

    public void clear(){controlsHeight=false;states.clear();lastTick=Long.MIN_VALUE;movedThisTick=false;gravityMovedThisTick=false;teleportedThisTick=false;}
    public boolean busy(){return movedThisTick||states.values().stream().anyMatch(s->s.phase>0);}
    public boolean blocksTurning(){return teleportedThisTick||states.values().stream().anyMatch(s->s.phase>0&&!s.steerable);}
    public boolean preserveTranslation(){return busy()||gravityMovedThisTick;}
    private static Vec3 corePoint(HeartBlockEntity heart){return dev.sablelife.compat.sable.SableBodyProbe.toWorld(heart.getLevel(),heart.getBlockPos().getCenter());}
    /** Carry the frozen route through a rotation, rather than snapping limbs back to old offsets. */
    public void turned(HeartBlockEntity heart,Vec3 pivot,org.joml.Quaterniond turn){
        for(var e:states.entrySet()){
            var s=e.getValue();if(s.phase!=2)continue;
            if(!s.gravity){s.forceStart=AutoFacingGeometry.rotated(s.forceStart,pivot,turn);s.offset=dev.sablelife.attack.ContactBox.rotate(turn,s.offset);}
            else if(s.goal==null&&heart.getLevel() instanceof ServerLevel level){
                var m=heart.modules().find(e.getKey());if(m==null)continue;
                var direction=GravityTravel.horizontal(fixedDirection(heart,m)).normalize();
                var change=direction.subtract(s.direction).scale(s.driveSpeed);
                var physics=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(level);
                if(physics!=null)for(var body:s.bodies)physics.getPipeline().addLinearAndAngularVelocity(body.body(),new org.joml.Vector3d(change.x,0,change.z),new org.joml.Vector3d());
                s.direction=direction;
            }
        }
    }
    public String phase(UUID id){var s=states.get(id);return s==null?"idle":s.status;}
    boolean hasActiveWorldPlan(UUID id) {
        var state = states.get(id);
        return state != null && state.phase > 0 && state.worldDestination && state.commanded && state.configuredAim == 2;
    }
    public static boolean worldDestination(VirtualModule module) {
        return module.type().equals("linear_movement") && module.value("moveAim") == 2;
    }
    public static boolean hasWorldDestination(HeartBlockEntity heart, VirtualModule module) {
        return module.arenaCenter() != null && heart.getLevel().dimension().location().toString().equals(module.arenaDimension());
    }
    private static boolean horizontalDestination(VirtualModule module, boolean worldDestination) {
        return GravityTravel.enabled(module) || !worldDestination && module.value("moveTargetVertical") == 0;
    }
    public static boolean visible(VirtualModule module, String key) {
        boolean travel = module.value("linearMode") == 1;
        boolean gravity = GravityTravel.enabled(module);
        double aim = module.value("moveAim");
        return switch (key) {
            case "target", "moveTargetRange", "facingCreative" -> aim == 1;
            case "facingSensor" -> aim == 4;
            case "moveStopDistance" -> aim == 1 || aim == 3 || aim == 4;
            case "moveTargetVertical" -> (aim == 1 || aim == 3 || aim == 4) && !gravity;
            case "moveDistance", "moveHorizontal", "direction" -> aim == 0;
            case "moveVertical" -> aim == 0 && !gravity;
            case "travelSpeed", "scaleTravelSpeed", "moveGravity" -> travel;
            case "moveStep" -> travel && (aim != 2 || gravity);
            case "moveStepHeight", "moveStepCooldown" -> travel && (aim != 2 || gravity) && module.value("moveStep") == 1;
            case "moveObstruction" -> !travel && module.value("moveForce") == 0;
            case "moveForce" -> !gravity;
            default -> true;
        };
    }
    private static Vec3 point(HeartBlockEntity heart, VirtualModule module, boolean worldDestination) {
        return worldDestination ? corePoint(heart) : module.anchors().getFirst().world(heart,true);
    }
    private static dev.ryanhcode.sable.sublevel.SubLevel sourceBody(HeartBlockEntity heart, VirtualModule module, State s) {
        return s.worldDestination ? dev.ryanhcode.sable.Sable.HELPER.getContaining(heart.getLevel(), heart.getBlockPos())
                : module.anchors().getFirst().body(heart);
    }
    private static Vec3 plannedPoint(HeartBlockEntity heart,VirtualModule module,State s){
        var marked = sourceBody(heart, module, s);
        var current=s.bodies.stream().filter(b->b.body()==marked).findFirst().orElse(null);
        var start=s.forceStart.stream().filter(b->b.body()==marked).findFirst().orElse(null);
        if(current==null||start==null)return null;
        return point(heart,module,s.worldDestination).add(start.position().x+s.offset.x-current.position().x,start.position().y+s.offset.y-current.position().y,start.position().z+s.offset.z-current.position().z);
    }
    public static Vec3 towards(Vec3 start,Vec3 target,double stopDistance){var delta=target.subtract(start);double distance=delta.length();return distance<=Math.max(0,stopDistance)||distance<.00001?Vec3.ZERO:delta.scale((distance-Math.max(0,stopDistance))/distance);}
    // A grounded frame can jitter by ~0.004 degrees. A nominally horizontal
    // marker must not request a locked axis or take height away from Altitude.
    private static final double AXIS_NOISE = 2e-4;
    private static Vec3 fixedDirection(HeartBlockEntity heart, VirtualModule module) {
        Vec3 dir = LinearMovementGeometry.direction(heart, module);
        if (!heart.modules().hoverAnchor().active()) return dir;
        return new Vec3(Math.abs(dir.x) < AXIS_NOISE ? 0 : dir.x,
                Math.abs(dir.y) < AXIS_NOISE ? 0 : dir.y,
                Math.abs(dir.z) < AXIS_NOISE ? 0 : dir.z).normalize();
    }
    public static Plan plan(HeartBlockEntity heart, VirtualModule module) {
        var order = heart.getLevel() instanceof ServerLevel server
                ? heart.modules().commandTarget().current(server, CommandTarget.LINEAR_MOVEMENT) : null;
        return plan(heart, module, order, false);
    }
    private static Plan plan(HeartBlockEntity heart, VirtualModule module, CommandTarget.Order order, boolean starting) {
        if (order != null && order.destination() != null) {
            var start = corePoint(heart);
            var aim = order.resolve((ServerLevel) heart.getLevel(), false);
            return aim == null ? null : worldPlan(module, start, aim.point(), true);
        }
        if(module.value("moveAim")==0){var dir=fixedDirection(heart,module);if(GravityTravel.enabled(module))dir=GravityTravel.horizontal(dir).normalize();return new Plan(dir.scale(module.value("moveDistance")),null);}
        if(!(heart.getLevel() instanceof ServerLevel level))return null;
        if (worldDestination(module)) {
            if (!hasWorldDestination(heart, module)) return null;
            return worldPlan(module, corePoint(heart), module.arenaCenter(), false);
        }
        var start=point(heart,module,false);
        if (order != null) {
            var aim = order.resolve(level, module.value("facingCreative") == 1);
            return aim == null ? null : targetPlan(module, start, aim.point(), true);
        }
        if (module.usesSound()) {
            var heard = heart.modules().sounds().destination(heart,module,false);
            return heard == null ? null : targetPlan(module,start,heard,false);
        }
        if (module.value("moveAim") == 4) {
            var events = heart.modules().events();
            var aim = starting ? events.sensorAim(heart, module.facingSensorId())
                    : events.previewSensorAim(heart, module.facingSensorId());
            return aim == null ? null : targetPlan(module, start, aim.point(), false);
        }
        double range=module.value("moveTargetRange");
        var target=ModuleTargets.queryForModule(level,heart,module,new net.minecraft.world.phys.AABB(start,start).inflate(range),e->
            e instanceof Player p&&p.isCreative()?module.value("facingCreative")==1&&p.isAlive()&&!p.isSpectator()&&(module.value("target")==0||module.value("target")==2||module.value("target")==4):ModuleTargets.matches(e,module))
            .stream().filter(e->dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,e.getBoundingBox().getCenter()).distanceToSqr(start)<=range*range).min(ModuleTargets.comparator(heart, module,e->dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,e.getBoundingBox().getCenter()).distanceToSqr(start))).map(e->dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,e.getBoundingBox().getCenter())).orElse(null);
        return target == null ? null : targetPlan(module, start, target, false);
    }
    private static Plan worldPlan(VirtualModule module, Vec3 start, Vec3 destination, boolean commanded) {
        if (horizontalDestination(module, true)) destination = new Vec3(destination.x, start.y, destination.z);
        return new Plan(destination.subtract(start), destination, true, commanded);
    }
    private static Plan targetPlan(VirtualModule module, Vec3 start, Vec3 target, boolean commanded) {
        if (horizontalDestination(module, false)) target = new Vec3(target.x, start.y, target.z);
        var delta = towards(start, target, module.value("moveStopDistance"));
        return new Plan(delta, start.add(delta), false, commanded);
    }
    private static void effect(ServerLevel level,VirtualModule module,String stage,Vec3 point,boolean sound){
        for(var particle:module.movementParticles(stage).particleEntries())ModuleParticles.send(level,particle,point.x,point.y,point.z,16,.4,.4,.4,.03);
        if(sound){String key="move"+stage+"Sound";ModuleAudio.play(level,module,key,point);}
    }
    private static void finish(HeartBlockEntity heart,VirtualModule module,State s,String status){
        if (s.sound != null) {
            boolean arrived = "arrived".equals(status) || "close".equals(status);
            heart.modules().sounds().finish(module, arrived && !s.commanded ? s.sound : null);
            s.sound = null;
        }
        if (s.gravity && s.phase==2 && heart.getLevel() instanceof ServerLevel level) GravityTravel.stop(level,s.bodies);
        s.stepping.clear();
        s.paused=false;
        s.phase=0;
        s.status=status;
        s.bodies=List.of();
        s.forceStart=List.of();
        heart.modules().hurtTriggers.completed(module);
    }
    public void tick(HeartBlockEntity heart){
        tick(heart, false, false, null);
    }
    // Fixed travel follows the actual marker direction. Target travel can explicitly
    // ignore Y, whereas a world destination must retain its configured altitude.
    private static boolean ownsHeight(State s, VirtualModule module) {
        if (!s.steerable) return true;
        if (s.gravity) return false;
        if (s.goal != null) return !horizontalDestination(module, s.worldDestination);
        return Math.abs(s.direction.y) >= AXIS_NOISE;
    }
    void tick(HeartBlockEntity heart, boolean externalStep, boolean liftedLastTick, ModuleAltitude altitude){
        var hover = heart.modules().hoverAnchor();
        boolean allowBuiltInStep = !externalStep && !hover.locksY();
        if(!(heart.getLevel() instanceof ServerLevel level))return;
        if(!heart.operational()||!heart.wireless().master()){clear();return;}
        long now=level.getGameTime();if(lastTick==now)return;lastTick=now;controlsHeight=false;movedThisTick=false;teleportedThisTick=false;gravityMovedThisTick=states.values().stream().anyMatch(s->s.phase>0&&s.gravity);var keep=new HashSet<UUID>();
        VirtualModule travel=null, teleport=null;
        var modules=heart.modules().all();
        boolean pending=false, teleportReady=false, ready=false;
        for(var module:modules){
            if(!module.type().equals("linear_movement"))continue;
            if(heart.isControlCore())RedstoneCorePolicy.constrainMovement(module);
            keep.add(module.id());
            var s=states.computeIfAbsent(module.id(),ignored->new State());
            boolean route=module.value("linearMode")==1;
            s.inputLevel=HeartModules.triggerLevel(module,heart,route && module.value("scaleTravelSpeed")==1);
            boolean powered=s.inputLevel>0;
            if(!powered || !route) s.request=Long.MIN_VALUE;
            else if(!s.powered && now>=s.ready) s.request=now;
            s.powered=powered;
            if(s.phase>0&&(s.gravity!=GravityTravel.enabled(module)||s.steerable!=route
                    ||(s.configuredAim==3)!=module.usesSound()||(s.configuredAim==2)!=worldDestination(module))){
                finish(heart,module,s,"cancelled");
                s.ready=Math.max(s.ready,now+1);
                continue;
            }
            if(!powered){if(s.phase>0)finish(heart,module,s,"cancelled");continue;}
            if (module.usesSound() && !s.commanded && heart.modules().sounds().destination(heart,module,s.phase>0)==null
                    && heart.modules().commandTarget().current(level,CommandTarget.LINEAR_MOVEMENT)==null) {
                if (s.phase>0) finish(heart,module,s,"no_target");
                s.powered=false;
                s.request=Long.MIN_VALUE;
                continue;
            }
            if(s.phase>0&&!s.commanded&&module.value("target")==4&&module.value("moveAim")==1
                    &&(!s.followOwner.equals(heart.relations().owner())||plan(heart,module,null,false)==null)){
                finish(heart,module,s,"no_target");
                s.ready=Math.max(s.ready,now+1);
                continue;
            }
            if(s.phase==0){
                ready |= now>=s.ready;
                pending |= s.request!=Long.MIN_VALUE;
                teleportReady |= !route && now>=s.ready;
            } else if(s.steerable)travel=module;
            else teleport=module;
        }
        states.keySet().retainAll(keep);
        if(keep.isEmpty())return;

        // Teleport keeps its pause/resume semantics. A still-powered Travel request
        // waits through the charge, but a pulse that ends during it expires.
        boolean canStartTeleport=travel==null || (teleportReady && !states.get(travel.id()).paused);
        if(teleport==null && ready && (pending || canStartTeleport)){
            var candidates=new ArrayList<VirtualModule>();
            for(var module:modules){
                var s=states.get(module.id());
                if(s==null || !s.powered || s.phase!=0 || now<s.ready)continue;
                if(module.value("linearMode")==1){
                    if(travel!=null && s.request==Long.MIN_VALUE)continue;
                }else if(!canStartTeleport)continue;
                candidates.add(module);
            }
            // Stable sort keeps list order on simultaneous triggers. On a moving
            // core, Teleport can temporarily pause even a newly requested route.
            if(pending && candidates.size()>1){
                long tpPriority=travel==null ? now : Long.MAX_VALUE;
                candidates.sort(Comparator.comparingLong((VirtualModule m)->
                        m.value("linearMode")==0 ? tpPriority : states.get(m.id()).request).reversed());
            }
            for(var module:candidates){
                var s=states.get(module.id());
                s.request=Long.MIN_VALUE;
                if(!begin(level,heart,module,s,now))continue;
                if(s.steerable){
                    if(travel!=null)finish(heart,travel,states.get(travel.id()),"cancelled");
                    travel=module;
                }else teleport=module;
                break;
            }
            // Consume losing edges too. A held signal must not reclaim control next tick.
            if(pending && teleport==null)
                for(var module:candidates)states.get(module.id()).request=Long.MIN_VALUE;
        }
        if(teleport!=null){
            var tp=states.get(teleport.id());
            advance(level,heart,teleport,tp,now,allowBuiltInStep,externalStep,liftedLastTick,altitude);
            if(tp.phase!=0 || teleportedThisTick){
                if(travel!=null)pauseTravel(level,heart,states.get(travel.id()),travel);
                return;
            }
        }
        if(travel!=null){
            var route=states.get(travel.id());
            advance(level,heart,travel,route,now,allowBuiltInStep,externalStep,liftedLastTick,altitude);
        }
    }

    private static boolean begin(ServerLevel level, HeartBlockEntity heart, VirtualModule module, State s, long now){
        var hover=heart.modules().hoverAnchor();
        var order=heart.modules().commandTarget().current(level, CommandTarget.LINEAR_MOVEMENT);
        var plan=plan(heart,module,order,true);if(plan==null){s.status="no_target";s.ready=now+5;if(ModuleHurt.once(module))heart.modules().hurtTriggers.finish(module.id());return false;}
        if(hover.blocksTranslation(plan.delta()))return false;
        if(!heart.modules().hurtTriggers.start(module))return false;
        s.gravity=GravityTravel.enabled(module);s.steerable=module.value("linearMode")==1;s.worldDestination=plan.worldDestination();s.commanded=plan.commanded();s.configuredAim=(int)module.value("moveAim");s.progress=0;s.driveSpeed=0;s.lastCore=null;s.holdStepHeight=false;s.altitudeLastTick=false;s.stepping.clear();s.goal=plan.goal();s.followOwner=heart.relations().owner();s.ready=now+(long)module.value("interval");
        if (module.usesSound() && !s.commanded) s.sound=heart.modules().sounds().destination(heart,module,true);
        if(plan.delta().lengthSqr()<.00000001){finish(heart,module,s,"close");return false;}
        s.bodies=LinearMovementGeometry.capture(heart);s.offset=Vec3.ZERO;
        if(s.bodies.isEmpty()){finish(heart,module,s,"blocked");s.ready=now+20;return false;}
        s.direction=plan.delta().normalize();s.distance=plan.delta().length();s.phase=1;s.status="charging";
        s.range=s.distance;
        s.redirected=false;
        s.lastDestination=order!=null && order.destination()!=null ? order : null;
        s.chargeEnd=now+(long)module.value("chargeTime");
        var source = point(heart, module, s.worldDestination);
        effect(level, module, "Charge", source, false);
        ModuleAudio.playAttached(level, module, "moveChargeSound", source, sourceBody(heart, module, s));
        return true;
    }

    private static void redirectSound(ServerLevel level, HeartBlockEntity heart, VirtualModule module, State s) {
        if (s.sound == null || s.commanded) return;
        var heard = heart.modules().sounds().destination(heart,module,true);
        if (heard == null || heard.equals(s.sound)) return;
        var start = point(heart,module,false);
        var plan = targetPlan(module,start,heard,false);
        s.sound = heard;
        s.goal = plan.goal();
        s.distance = plan.delta().length();
        s.direction = plan.delta().normalize();
        s.range = s.progress + s.distance;
        if (s.phase == 2) {
            s.travelEnd = level.getGameTime() + travelTimeout(module,s.distance);
            s.stepping.clear();
            s.holdStepHeight = false;
            s.forceStart = s.bodies;
            s.forceOrigin = start;
            s.offset = Vec3.ZERO;
        }
    }

    private static long travelTimeout(VirtualModule module, double distance) {
        return Math.max(100,(long)Math.ceil(distance/module.value("travelSpeed")*80)+40);
    }

    // A coordinate order changes the destination of this Travel, never its start
    // time or range. Consume each order once, including a rejected destination.
    private static void redirect(ServerLevel level, HeartBlockEntity heart, VirtualModule module, State s) {
        if (s.sound != null && heart.modules().commandTarget().current(level,CommandTarget.LINEAR_MOVEMENT)==null)
            redirectSound(level,heart,module,s);
        if (!s.steerable) return;
        var order = heart.modules().commandTarget().movementDestination(level);
        if (order == null || order == s.lastDestination) return;
        s.lastDestination = order;
        var aim = order.resolve(level, false);
        if (aim == null || !level.isInWorldBounds(order.destination())
                || !level.getWorldBorder().isWithinBounds(order.destination())) return;
        var start = corePoint(heart);
        var delta = worldPlan(module, start, aim.point(), true).delta();
        double remaining = Math.max(0, s.range - s.progress);
        if (delta.length() > remaining) delta = delta.normalize().scale(remaining);
        if (heart.modules().hoverAnchor().blocksTranslation(delta)) return;
        var bodies = s.phase == 1 ? LinearMovementGeometry.capture(heart) : s.bodies;
        if (!LinearMovementGeometry.loadedDestination(level,
                LinearMovementGeometry.forcedDestination(bodies, bodies, delta))) return;

        s.redirected = true;
        s.worldDestination = true;
        s.commanded = true;
        s.goal = start.add(delta);
        s.direction = delta.normalize();
        s.stepping.clear();
        s.holdStepHeight = false;
        // Forced Travel measures offsets from a frozen pose. Rebase all parts
        // together without resetting the distance already spent.
        s.forceStart = bodies;
        s.forceOrigin = start;
        s.offset = Vec3.ZERO;
    }

    private static double available(State s, double distance) {
        return s.redirected ? Math.min(distance, Math.max(0, s.range - s.progress)) : distance;
    }

    private static void recordGravityProgress(HeartBlockEntity heart,State s){
        var current=corePoint(heart);
        if(s.lastCore!=null){
            var moved=GravityTravel.horizontal(current.subtract(s.lastCore));
            s.progress+=s.goal==null ? Math.max(0,moved.dot(s.direction)) : moved.length();
        }
        s.lastCore=current;
    }

    private void pauseTravel(ServerLevel level,HeartBlockEntity heart,State s,VirtualModule travel){
        heart.modules().hurtTriggers.pauseOnce(travel);
        if(s.phase==1)s.chargeEnd++;
        else {
            s.travelEnd++;
            // Extend the timeout only by the detour, never restart the whole route timer.
            if(teleportedThisTick && s.goal!=null)
                s.travelEnd+=(long)Math.ceil(teleportDistance/travel.value("travelSpeed")*20);
            if(!s.paused && s.gravity){
                recordGravityProgress(heart,s);
                // A successful teleport already reset velocity. Stop the drive during charge only.
                if(!teleportedThisTick)GravityTravel.stop(level,s.bodies);
                s.driveSpeed=0;
                s.lastCore=null;
            }
        }
        s.paused=true;
    }

    private void advance(ServerLevel level,HeartBlockEntity heart,VirtualModule module,State s,long now,
                         boolean allowBuiltInStep,boolean externalStep,boolean liftedLastTick,ModuleAltitude altitude){
        var hover=heart.modules().hoverAnchor();
        boolean charging=s.phase==1;
        if(charging){
            redirect(level,heart,module,s);
            s.paused=false;
            if(now%5==0)effect(level,module,"Charge",point(heart,module,s.worldDestination),false);
            if(now<s.chargeEnd){controlsHeight=ownsHeight(s,module);return;}
            s.bodies=LinearMovementGeometry.capture(heart);s.offset=Vec3.ZERO;
            if(s.goal==null){s.direction=fixedDirection(heart,module);if(s.gravity)s.direction=GravityTravel.horizontal(s.direction).normalize();}
            if(s.goal!=null){if(horizontalDestination(module,s.worldDestination))s.goal=new Vec3(s.goal.x,point(heart,module,s.worldDestination).y,s.goal.z);var remaining=s.goal.subtract(point(heart,module,s.worldDestination));s.distance=available(s,remaining.length());s.direction=remaining.normalize();if(s.distance<.0001){finish(heart,module,s,"arrived");return;}}
            var end=s.direction.scale(s.distance);boolean teleport=module.value("linearMode")==0;boolean force=module.value("moveForce")==1&&!s.gravity;
            if(hover.blocksTranslation(end)){finish(heart,module,s,"blocked");return;}
            s.forceStart=s.bodies;s.forceOrigin=point(heart,module,s.worldDestination);
            if (s.worldDestination && !teleport && !LinearMovementGeometry.loadedDestination(level,
                    LinearMovementGeometry.forcedDestination(s.bodies, s.bodies, end))) {
                finish(heart, module, s, "blocked");
                return;
            }
            boolean clear=s.gravity?LinearMovementGeometry.loadedDestination(level,s.bodies):force?LinearMovementGeometry.loadedDestination(level,LinearMovementGeometry.forcedDestination(s.bodies,s.bodies,teleport?end:Vec3.ZERO)):LinearMovementGeometry.clear(level,s.bodies,Vec3.ZERO,teleport?end:Vec3.ZERO,teleport&&module.value("moveObstruction")==0);
            if(!clear){if(!force&&CollisionWorkBudget.exhausted(level)){s.status="budget";return;}finish(heart,module,s,"blocked");return;}
            var depart=point(heart,module,s.worldDestination);
            if(teleport){
                controlsHeight=true;
                if(!LinearMovementGeometry.move(level,s.bodies,end)){finish(heart,module,s,"blocked");return;}
                movedThisTick=true;teleportedThisTick=true;teleportDistance=end.length();
                effect(level,module,"Departure",depart,true);effect(level,module,"Arrival",depart.add(end),true);finish(heart,module,s,"arrived");return;
            }
            s.travelEnd=now+travelTimeout(module,s.distance);s.phase=2;s.lastCore=corePoint(heart);s.status="travelling";effect(level,module,"Departure",depart,true);
        }
        if(s.phase==2){
            if(!LinearMovementGeometry.connected(heart,s.bodies)){finish(heart,module,s,"cancelled");return;}
            // Re-capture actual poses and bounds each tick, including blocks added during Travel.
            s.bodies=LinearMovementGeometry.capture(heart);
            var departure=point(heart,module,s.worldDestination);double next;Vec3 delta,step;
            if(s.paused){
                // Read poses after the physics step. Keep the distance already driven, but
                // never drag Forced Travel back to its pre-teleport origin or reuse old contacts.
                s.paused=false;
                s.stepping.clear();
                s.holdStepHeight=false;
                s.forceStart=s.bodies;
                s.offset=Vec3.ZERO;
                if(s.goal!=null){
                    var remaining=s.goal.subtract(departure);
                    if(horizontalDestination(module,s.worldDestination))remaining=GravityTravel.horizontal(remaining);
                    s.direction=remaining.normalize();
                }
            }
            if(s.gravity)recordGravityProgress(heart,s);
            if(!charging)redirect(level,heart,module,s);
            if(s.redirected && s.progress>=s.range-.0001){
                effect(level,module,"Arrival",corePoint(heart),true);
                finish(heart,module,s,"arrived");
                return;
            }
            // Drop any partial built-in lift once on handover. A later release
            // must not resume stale lift ticks or an obsolete height correction.
            if(s.builtInStepping && !allowBuiltInStep) {
                s.stepping.clear();
                s.holdStepHeight=false;
            }
            s.builtInStepping=allowBuiltInStep;
            // Charge and cooldown use real ticks. Consume the travel timeout in full-speed ticks.
            double speedFactor=s.inputLevel/15.0;
            double travelSpeed=module.value("travelSpeed")*speedFactor;
            s.travelEnd+=1-speedFactor;
            if(s.gravity){
                double remaining=s.goal==null?s.distance-s.progress:available(s,GravityTravel.horizontal(s.goal.subtract(departure)).length());
                if(remaining<=.05){effect(level,module,"Arrival",departure,true);finish(heart,module,s,"arrived");return;}
                if(now>=s.travelEnd){finish(heart,module,s,"blocked");return;}
                var driveDirection=s.goal==null?GravityTravel.horizontal(fixedDirection(heart,module)).normalize():GravityTravel.horizontal(s.goal.subtract(departure)).normalize();
                double speed=Math.min(travelSpeed,remaining*20);s.direction=driveDirection;s.driveSpeed=speed;
                if(hover.blocksTranslation(driveDirection)){finish(heart,module,s,"blocked");return;}
                if(!GravityTravel.drive(level,heart,module,s.bodies,driveDirection,speed,s.stepping,allowBuiltInStep)){finish(heart,module,s,"blocked");return;}
                movedThisTick=true;gravityMovedThisTick=true;s.status=CollisionWorkBudget.exhausted(level)?"budget":"travelling";return;
            }
            if(s.goal==null)s.direction=fixedDirection(heart,module);
            // Route Travel must retain its new height after a step, rather than sag back into the obstacle.
            controlsHeight=ownsHeight(s,module);
            if(!controlsHeight && s.goal!=null)s.goal=new Vec3(s.goal.x,departure.y,s.goal.z);
            if(hover.blocksTranslation(s.goal==null?s.direction:s.goal.subtract(departure))){finish(heart,module,s,"blocked");return;}
            boolean stepAssist = externalStep || (allowBuiltInStep && !s.worldDestination && module.value("moveStep") == 1);
            boolean altitudeActive = !controlsHeight && altitude != null && altitude.controlling(heart);
            // When the lift ends or Altitude releases Y, resume from the actual height.
            boolean resumeHeight = liftedLastTick || (s.altitudeLastTick && !altitudeActive);
            s.altitudeLastTick = altitudeActive;
            if(resumeHeight && module.value("moveForce")==1 && !hover.locksY()){
                var baseline=s.forceStart.getFirst();
                var live=s.bodies.stream().filter(b->b.body()==baseline.body()).findFirst().orElse(null);
                if(live==null){finish(heart,module,s,"cancelled");return;}
                double rise=live.position().y-baseline.position().y-s.offset.y;
                s.forceStart=LinearMovementGeometry.forcedDestination(s.forceStart,s.forceStart,new Vec3(0,rise,0));
            }
            if(stepAssist&&now>=s.travelEnd){finish(heart,module,s,"blocked");return;}
            if(altitudeActive) s.holdStepHeight=false;
            if(s.holdStepHeight&&module.value("moveForce")!=1){
                var baseline=s.forceStart.getFirst();var reference=s.bodies.stream().filter(b->b.body()==baseline.body()).findFirst().orElse(null);
                if(reference==null){finish(heart,module,s,"cancelled");return;}
                double correction=baseline.position().y+s.offset.y-reference.position().y;
                if(Math.abs(correction)>1e-6){
                    var aligned=LinearMovementGeometry.forcedDestination(s.bodies,s.bodies,new Vec3(0,correction,0));
                    if(heart.isControlCore()&&!LinearMovementGeometry.clear(level,s.bodies,Vec3.ZERO,new Vec3(0,correction,0),true)||!LinearMovementGeometry.loadedDestination(level,aligned)||!LinearMovementGeometry.move(level,aligned,Vec3.ZERO)){finish(heart,module,s,"blocked");return;}
                    s.bodies=LinearMovementGeometry.capture(heart);departure=point(heart,module,s.worldDestination);
                }
            }
            // Step is independent from gravity. Its lift is added to the route, never counted as travel distance.
            var stepDirection=GravityTravel.horizontal(s.direction).normalize();
            if(heart.terrainBreaker().advance(heart,s.bodies,s.direction.scale(travelSpeed/20))){s.status="travelling";return;}
            if(heart.terrainBreaker().brokeThisTick(now))s.stepping.clear();
            var stepping=!allowBuiltInStep || s.worldDestination ? new GravityTravel.StepResult(true, 0)
                    : GravityTravel.step(level,heart.isControlCore(),module,s.bodies,stepDirection,travelSpeed,s.stepping);
            if(!stepping.valid()){finish(heart,module,s,"blocked");return;}
            controlsHeight |= stepping.lift()>0;
            boolean freeY=altitudeActive && !controlsHeight;
            if(stepping.lift()>0){
                s.holdStepHeight=true;s.bodies=LinearMovementGeometry.capture(heart);departure=point(heart,module,s.worldDestination);movedThisTick=true;
                if(s.goal!=null)s.goal=s.goal.add(0,stepping.lift(),0);
                s.forceStart=LinearMovementGeometry.forcedDestination(s.forceStart,s.forceStart,new Vec3(0,stepping.lift(),0));
            }
            if(module.value("moveForce")==1){
                // Advance along the planned translation regardless of solver pushback during prior ticks.
                boolean arrived;
                if(s.goal!=null){
                    var planned=plannedPoint(heart,module,s);if(planned==null){finish(heart,module,s,"cancelled");return;}
                    if(horizontalDestination(module,s.worldDestination))s.goal=new Vec3(s.goal.x,planned.y,s.goal.z);
                    var remaining=s.goal.subtract(planned);double distance=available(s,remaining.length());s.direction=remaining.normalize();double advance=Math.min(distance,travelSpeed/20);
                    next=s.progress+advance;delta=s.offset.add(s.direction.scale(advance));arrived=distance<=advance+.0001;
                }else{next=Math.min(s.distance,s.progress+travelSpeed/20);delta=s.offset.add(s.direction.scale(next-s.progress));arrived=next>=s.distance-.0001;}
                var destination=LinearMovementGeometry.forcedDestination(s.forceStart,s.bodies,delta,freeY);
                if(!LinearMovementGeometry.loadedDestination(level,destination)||!LinearMovementGeometry.move(level,destination,Vec3.ZERO,freeY)){finish(heart,module,s,"blocked");return;}
                movedThisTick=true;s.progress=next;s.offset=delta;
                if(arrived){effect(level,module,"Arrival",point(heart,module,s.worldDestination),true);finish(heart,module,s,"arrived");}return;
            }
            if(s.goal!=null){if(horizontalDestination(module,s.worldDestination))s.goal=new Vec3(s.goal.x,departure.y,s.goal.z);var remaining=s.goal.subtract(departure);double distance=available(s,remaining.length());if(distance<.0001){finish(heart,module,s,"arrived");return;}s.direction=remaining.normalize();next=Math.min(distance,travelSpeed/20);step=s.direction.scale(next);delta=s.offset.add(step);}
            else {next=Math.min(s.distance,s.progress+travelSpeed/20);delta=s.offset.add(s.direction.scale(next-s.progress));step=delta.subtract(s.offset);}
            if(!LinearMovementGeometry.clear(level,s.bodies,Vec3.ZERO,step,true)){
                if(CollisionWorkBudget.exhausted(level)){s.status="budget";return;}
                if(stepping.lift()>0){s.status="travelling";return;}
                double low=0,high=step.length();for(int i=0;i<10;i++){double mid=(low+high)/2;if(LinearMovementGeometry.clear(level,s.bodies,Vec3.ZERO,s.direction.scale(mid),true))low=mid;else high=mid;}
                if(CollisionWorkBudget.exhausted(level)){s.status="budget";return;}
                var safe=s.direction.scale(low);if(low>.001){movedThisTick=LinearMovementGeometry.move(level,s.bodies,safe,freeY)||movedThisTick;s.offset=s.offset.add(safe);s.progress+=safe.length();}
                if(stepAssist){s.status="travelling";return;}
                effect(level,module,"Arrival",departure.add(safe),true);finish(heart,module,s,"blocked");return;
            }
            if(!LinearMovementGeometry.move(level,s.bodies,step,freeY)){finish(heart,module,s,"blocked");return;}
            movedThisTick=true;
            s.offset=delta;s.progress=s.goal==null?next:s.progress+next;
            if(s.goal!=null?departure.add(step).distanceToSqr(s.goal)<.00000001 || (s.redirected && s.progress>=s.range-.0001):next>=s.distance-.0001){effect(level,module,"Arrival",departure.add(step),true);finish(heart,module,s,"arrived");}
        }
    }
    public static void preview(ServerPlayer player,HeartBlockEntity heart,VirtualModule module){
        var level=(ServerLevel)heart.getLevel();var plan=plan(heart,module);if(plan==null){player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.no_cast_target"),true);return;}var start=point(heart,module,plan.worldDestination());var delta=plan.delta();var bodies=LinearMovementGeometry.capture(heart);
        boolean path=module.value("linearMode")==1||module.value("moveObstruction")==0;
        boolean clear=GravityTravel.enabled(module)?LinearMovementGeometry.loadedDestination(level,LinearMovementGeometry.forcedDestination(bodies,bodies,delta)):module.value("moveForce")==1?LinearMovementGeometry.loadedDestination(level,LinearMovementGeometry.forcedDestination(bodies,bodies,delta)):LinearMovementGeometry.clear(level,bodies,Vec3.ZERO,delta,path);
        MarkOutline.send(player,MarkOutline.Kind.DETAIL,clear?0x33FF33:0xFF1A33,List.of(start,start.add(delta)));
        if(!bodies.isEmpty())net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                new MovementPreview(level.dimension().location(),bodies.stream().map(b->b.body().getUniqueId()).toList(),delta,clear));
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(GravityTravel.enabled(module)?"dashboard.sablelife.move_gravity_preview":!plan.worldDestination()&&module.value("linearMode")==1&&module.value("moveStep")==1?"dashboard.sablelife.move_step_preview":"dashboard.sablelife.move_preview_"+(clear?"clear":"blocked")),true);
    }
}
