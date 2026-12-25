package dev.sablelife.module;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Rotates a connected machine from directional signals or a single horizontal turn per activation. */
public final class ModuleSignalTurn {
    public static final List<String> DIRECTIONS=List.of("turnLeft","turnRight","turnUp","turnDown","turnClockwise","turnCounterclockwise");
    private final Map<UUID,String> states=new HashMap<>();
    private final Map<UUID, RandomTurn> randomTurns = new HashMap<>();
    private long lastTick=Long.MIN_VALUE;
    private boolean controlled,yawClaimed,pitchClaimed,rollClaimed;
    boolean claimsYaw() { return controlled && yawClaimed; }
    boolean claimsPitch() { return controlled && pitchClaimed; }
    public String state(UUID id){return states.getOrDefault(id,"idle");}
    public void clear(){states.clear();randomTurns.clear();lastTick=Long.MIN_VALUE;controlled=false;}

    private static final class RandomTurn {
        final long actionStart;
        double remainingDegrees;

        RandomTurn(long actionStart, double remainingDegrees) {
            this.actionStart = actionStart;
            this.remainingDegrees = remainingDegrees;
        }

        boolean complete() { return Math.abs(remainingDegrees) < 1e-6; }
    }

    public static boolean visible(VirtualModule module, String key) {
        boolean random = module.value("turnMode") == 1;
        if (key.equals("turnMinYaw") || key.equals("turnMaxYaw")) return random;
        return !random || !(key.endsWith("Source") || key.endsWith("Channel"));
    }

    private RandomTurn randomTurn(ServerLevel level, HeartBlockEntity heart, VirtualModule module) {
        long actionStart = heart.modules().moveActivation(module.id());
        var turn = randomTurns.get(module.id());
        if (turn != null && actionStart != Long.MIN_VALUE && actionStart < turn.actionStart) return null;
        if (turn == null || turn.actionStart != actionStart) {
            double first = module.value("turnMinYaw"), second = module.value("turnMaxYaw");
            double angle = Math.min(first, second) + level.random.nextDouble() * Math.abs(first - second);
            turn = new RandomTurn(actionStart, angle);
            randomTurns.put(module.id(), turn);
        }
        return turn;
    }

    public static int input(HeartBlockEntity heart,VirtualModule module,String direction){
        int channel=(int)module.value(direction+"Channel")-1;
        return module.value(direction+"Source")==0?heart.wireless().output(channel):heart.wireless().input(channel);
    }
    public boolean tick(HeartBlockEntity heart,boolean movementBusy){return tick(heart,movementBusy,false);}
    public boolean tick(HeartBlockEntity heart,boolean movementBusy,boolean preserveTranslation){
        return tick(heart, movementBusy, preserveTranslation, null);
    }

    boolean tickWithGyroscope(HeartBlockEntity heart, ModuleGyroscope.Recovery recovery) {
        return tick(heart, false, recovery.preserveTranslation(), recovery);
    }

    private boolean tick(HeartBlockEntity heart, boolean movementBusy, boolean preserveTranslation,
                         ModuleGyroscope.Recovery recovery) {
        if(!(heart.getLevel() instanceof ServerLevel level)||!heart.operational()||!heart.wireless().master()){clear();return false;}
        if(lastTick==level.getGameTime())return recovery == null && controlled;
        lastTick=level.getGameTime();controlled=false;var keep=new HashSet<UUID>();
        yawClaimed=pitchClaimed=rollClaimed=false;
        Axis[] axes=null;
        var hover = heart.modules().hoverAnchor();
        var locks = hover.locks();
        for(var module:heart.modules().all()){
            if(!module.type().equals("signal_turn"))continue;keep.add(module.id());
            boolean triggered = HeartModules.triggered(module, heart);
            boolean random = module.value("turnMode") == 1;
            if (!triggered || !random) randomTurns.remove(module.id());
            if (!triggered) { states.put(module.id(), "idle"); continue; }
            var randomTurn = random ? randomTurn(level, heart, module) : null;
            if (random && (randomTurn == null || randomTurn.complete())) {
                states.put(module.id(), "random_done");
                finishHurtTurn(heart, module);
                continue;
            }
            if (movementBusy || (yawClaimed && pitchClaimed && rollClaimed) || (recovery != null && module.value("turnWithGyro") != 1)) {
                states.put(module.id(), "busy");
                continue;
            }
            double speed = module.value("turnSpeed");
            double yaw, pitch, roll;
            if (randomTurn != null) {
                yaw = Math.clamp(randomTurn.remainingDegrees * 20, -speed, speed);
                pitch = roll = 0;
            } else {
                yaw = SignalTurnGeometry.rate(input(heart,module,"turnLeft"), input(heart,module,"turnRight"), speed);
                pitch = SignalTurnGeometry.rate(input(heart,module,"turnUp"), input(heart,module,"turnDown"), speed);
                roll = SignalTurnGeometry.rate(input(heart,module,"turnClockwise"), input(heart,module,"turnCounterclockwise"), speed);
            }
            if (yaw == 0 && pitch == 0 && roll == 0) { states.put(module.id(), random ? "no_speed" : "no_input"); continue; }
            if (locks.yaw() || yawClaimed) yaw=0;
            if (locks.pitch() || pitchClaimed) pitch=0;
            if (locks.roll() || rollClaimed) roll=0;
            if (yaw==0 && pitch==0 && roll==0) { states.put(module.id(),"busy"); continue; }
            controlled = true;
            yawClaimed |= yaw!=0;
            pitchClaimed |= pitch!=0;
            rollClaimed |= roll!=0;
            var anchor=module.anchors().getFirst();
            var marked=anchor.body(heart);
            if (marked==null) { states.put(module.id(),"blocked"); continue; }
            var pose=new Quaterniond(marked.logicalPose().orientation());
            if (recovery!=null) pose.premul(recovery.turn());
            var frame=SignalTurnGeometry.frame(pose,anchor.face());
            if (axes==null) axes=new Axis[3];
            if (yaw!=0) axes[0]=new Axis(module,random ? new Vec3(0,1,0) : frame.up(),yaw,randomTurn);
            if (pitch!=0) axes[1]=new Axis(module,frame.right(),pitch,null);
            if (roll!=0) axes[2]=new Axis(module,frame.front(),roll,null);
        }
        states.keySet().retainAll(keep);
        randomTurns.keySet().retainAll(keep);
        boolean applied=axes!=null && apply(heart,level,axes,preserveTranslation,recovery);
        return recovery==null ? controlled : applied;
    }

    private record Axis(VirtualModule module, Vec3 direction, double rate, RandomTurn random) {}

    private boolean blocked(Axis[] axes,String reason) {
        for (var axis:axes) if (axis!=null) states.put(axis.module.id(),reason);
        return false;
    }

    // Each owner supplies its own marked frame. Combine angular velocities before moving the
    // connected structure so recovery, collision checks and Travel see just one signal turn.
    private boolean apply(HeartBlockEntity heart,ServerLevel level,Axis[] axes,boolean preserveTranslation,
                          ModuleGyroscope.Recovery recovery) {
        var bodies=recovery==null ? LinearMovementGeometry.capture(heart) : recovery.bodies();
        var physics=SubLevelPhysicsSystem.get(level);
        if (bodies.isEmpty() || physics==null) return blocked(axes,"blocked");
        var pivot=recovery==null ? heart.modules().hoverAnchor().rotationPivot(heart) : recovery.pivot();
        if (pivot==null) pivot=SableBodyProbe.toWorld(level,heart.getBlockPos().getCenter());
        double radius=recovery==null ? AutoFacingGeometry.radius(bodies,pivot) : recovery.radius();
        boolean collision=recovery!=null && recovery.collision();
        Vec3 velocity=Vec3.ZERO;
        double maxRate=0;
        for (var axis:axes) if (axis!=null) {
            collision |= axis.module.value("turnCollision")==1;
            velocity=velocity.add(axis.direction.scale(axis.rate));
            maxRate=Math.max(maxRate,Math.abs(axis.rate));
        }
        double scale=collision ? Math.min(1,Math.toDegrees(4/radius)*20/Math.max(maxRate,velocity.length())) : 1;
        var turn=SignalTurnGeometry.rotation(velocity,scale);
        int accepted=7;
        if (recovery!=null) {
            turn.mul(recovery.turn());
            if (collision && !AutoFacingGeometry.clearCombinedTurn(level,bodies,pivot,turn,radius))
                return blocked(axes,CollisionWorkBudget.exhausted(level)?"budget":"blocked");
        } else if (collision && !AutoFacingGeometry.clearTurn(level,bodies,pivot,turn,radius)) {
            accepted=0;
            turn.identity();
            for (int i=0;i<axes.length;i++) {
                var axis=axes[i];
                if (axis==null) continue;
                var step=SignalTurnGeometry.rotation(axis.direction.scale(axis.rate),scale);
                var candidate=step.mul(turn);
                if (AutoFacingGeometry.clearTurn(level,bodies,pivot,candidate,radius)) {
                    turn=candidate;
                    accepted|=1<<i;
                }
            }
            if (accepted==0) return blocked(axes,CollisionWorkBudget.exhausted(level)?"budget":"blocked");
        }
        var rotated=AutoFacingGeometry.rotated(bodies,pivot,turn);
        if (!LinearMovementGeometry.loadedDestination(level,rotated)) return blocked(axes,"blocked");
        if (recovery!=null) ModuleGyroscope.applyRecovery(physics,rotated,preserveTranslation,recovery.correctionAxis());
        else {
            var pipeline=physics.getPipeline();
            for (var body:rotated) {
                var velocityBefore=preserveTranslation ? pipeline.getLinearVelocity(body.body(),new Vector3d())
                        : new Vector3d(body.body().latestLinearVelocity);
                pipeline.resetVelocity(body.body());
                pipeline.teleport(body.body(),body.position(),body.rotation());
                pipeline.addLinearAndAngularVelocity(body.body(),velocityBefore,new Vector3d());
            }
        }
        heart.modules().movementTurned(heart,pivot,turn);
        dev.sablelife.ownership.LoadedCoreIndex.geometryChanged(level);
        for (int i=0;i<axes.length;i++) {
            var axis=axes[i];
            if (axis==null) continue;
            var module=axis.module;
            if (axis.random!=null && (accepted&1)!=0) {
                axis.random.remainingDegrees-=axis.rate*scale/20;
                states.put(module.id(),axis.random.complete()?"random_done":"random_turning");
                if (axis.random.complete()) finishHurtTurn(heart,module);
            } else {
                int owned=0;
                for (int j=0;j<axes.length;j++) if (axes[j]!=null && axes[j].module==module) owned|=1<<j;
                states.put(module.id(),(owned&accepted)==0?"blocked":(owned&accepted)==owned?"turning":"partial");
            }
        }
        return true;
    }

    private void finishHurtTurn(HeartBlockEntity heart, VirtualModule module) {
        if (ModuleHurt.once(module)) {
            randomTurns.remove(module.id());
            heart.modules().hurtTriggers.finish(module.id());
        }
    }
}
