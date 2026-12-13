package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.attack.ContactBox;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** A stored local gravity axis, rather than an absolute heading. Linear movement owns poses first. */
public final class ModuleGyroscope {
    public static final Vec3 DOWN = new Vec3(0,-1,0);
    record Recovery(List<LinearMovementGeometry.Body> bodies, Vec3 pivot, double radius,
                    Quaterniond turn, boolean collision, boolean preserveTranslation, Vec3 correctionAxis) {}

    enum Mode { BOTH, PITCH, ROLL, OFF }
    static Mode mode(VirtualModule module) {
        return mode(module, ModuleHoverAnchor.Locks.FREE);
    }
    private static Mode mode(VirtualModule module, ModuleHoverAnchor.Locks locks) {
        boolean pitch = !locks.pitch() && module.value("gyroPitch") == 1;
        boolean roll = !locks.roll() && module.value("gyroRoll") == 1;
        return pitch ? (roll ? Mode.BOTH : Mode.PITCH) : (roll ? Mode.ROLL : Mode.OFF);
    }

    // The projection of the marked face onto the calibrated level plane defines the nose.
    // For single-axis recovery, project gravity onto the plane that axis can reach.
    record Alignment(Vec3 down, Vec3 target, Vec3 axis) {
        double angle() {
            return Math.toDegrees(Math.acos(Math.clamp(down.dot(target), -1, 1)));
        }
        Vec3 boundary(double radians) {
            return target.scale(Math.cos(radians)).add(axis.cross(target).scale(Math.sin(radians)));
        }
        Quaterniond turn(double degrees) {
            if (axis == null) return AutoFacingGeometry.turn(down, DOWN, true, degrees);
            double signed = Math.copySign(Math.toRadians(degrees), axis.dot(down.cross(target)));
            return new Quaterniond().rotationAxis(signed, axis.x, axis.y, axis.z);
        }
    }
    static Alignment alignment(HeartBlockEntity heart, VirtualModule module, Mode mode) {
        if (mode == Mode.OFF || module.gyroDown() == null || module.anchors().isEmpty()) return null;
        var mark = module.anchors().getFirst();
        var body = mark.body(heart);
        if (body == null || body.isRemoved()) return null;
        var pose = new Quaterniond(body.logicalPose().orientation());
        var down = ContactBox.rotate(pose, module.gyroDown()).normalize();
        if (mode == Mode.BOTH) return new Alignment(down, DOWN, null);
        var front = ContactBox.rotate(pose, Vec3.atLowerCornerOf(mark.face().getNormal()));
        var side = down.cross(front);
        if (side.lengthSqr() < 1e-8) return null;
        var axis = (mode == Mode.PITCH ? side : side.cross(down)).normalize();
        var target = DOWN.subtract(axis.scale(axis.dot(DOWN)));
        // Looking straight up/down leaves no roll reference. Wait without imposing a turn.
        return new Alignment(down, target.lengthSqr() < 1e-8 ? down : target.normalize(), axis);
    }
    static double measuredTilt(HeartBlockEntity heart, VirtualModule module) {
        var alignment = alignment(heart, module, mode(module, heart.modules().hoverAnchor().locks()));
        return alignment == null ? Double.NaN : alignment.angle();
    }

    private final Map<UUID,String> states = new HashMap<>();
    private final Map<UUID, Mode> recovering = new HashMap<>();
    private long lastTick = Long.MIN_VALUE;
    private boolean controlled;
    private boolean pitchClaimed;
    boolean correctsPitch() { return controlled && pitchClaimed; }
    public void clear() { states.clear(); recovering.clear(); lastTick=Long.MIN_VALUE; controlled=false; }
    public String state(UUID id) { return states.getOrDefault(id,"idle"); }
    public static boolean calibrate(HeartBlockEntity heart,VirtualModule module) {
        if (!(heart.getLevel() instanceof ServerLevel) || module == null || !module.type().equals("gyroscope")
                || !List.of("valid","disabled").contains(HeartModules.status(module,heart))) return false;
        var body=module.anchors().getFirst().body(heart);
        if (body==null || body.isRemoved()) return false;
        var local=new Quaterniond(body.logicalPose().orientation()).normalize().invert().transform(new Vector3d(0,-1,0));
        return module.gyroDown(new Vec3(local.x,local.y,local.z));
    }
    public static Vec3 down(HeartBlockEntity heart,VirtualModule module) {
        if (module.gyroDown()==null || module.anchors().isEmpty()) return null;
        var body=module.anchors().getFirst().body(heart);
        return body==null || body.isRemoved() ? null : ContactBox.rotate(new Quaterniond(body.logicalPose().orientation()),module.gyroDown()).normalize();
    }
    public static double tilt(Vec3 down) { return down==null ? Double.NaN : Math.toDegrees(Math.acos(Math.clamp(down.normalize().dot(DOWN),-1,1))); }
    public boolean tick(HeartBlockEntity heart,boolean movementBusy) {return tick(heart,movementBusy,false);}
    public boolean tick(HeartBlockEntity heart,boolean movementBusy,boolean preserveTranslation) {
        return tick(heart,movementBusy,preserveTranslation,null);
    }
    public boolean tick(HeartBlockEntity heart,boolean movementBusy,boolean preserveTranslation,Vec3 rotationPivot) {
        return tick(heart, movementBusy, preserveTranslation, rotationPivot, null);
    }
    boolean tick(HeartBlockEntity heart, boolean movementBusy, boolean preserveTranslation, Vec3 rotationPivot,
                 ModuleSignalTurn signalTurn) {
        if (!(heart.getLevel() instanceof ServerLevel level) || !heart.operational() || !heart.wireless().master()) { clear(); return false; }
        if (lastTick==level.getGameTime()) return controlled;
        lastTick=level.getGameTime(); controlled=false; var keep=new HashSet<UUID>();
        for (var module:heart.modules().all()) {
            if (!module.type().equals("gyroscope")) continue;
            var id=module.id(); keep.add(id);
            if (!HeartModules.triggered(module,heart)) { recovering.remove(id); states.put(id,"idle"); continue; }
            var mode = mode(module, heart.modules().hoverAnchor().locks());
            if (mode == Mode.OFF) {
                recovering.remove(id);
                states.put(id, mode(module) == Mode.OFF ? "axes_off" : "busy");
                continue;
            }
            var alignment = alignment(heart, module, mode);
            if (alignment == null) {
                recovering.remove(id);
                states.put(id, module.gyroDown() == null ? "uncalibrated" : "front_invalid");
                continue;
            }
            if (movementBusy || controlled) { states.put(id,"busy"); continue; }
            double angle=alignment.angle(),limit=module.value("gyroTilt");
            if (angle > limit + .1) recovering.put(id, mode);
            double target=module.value("gyroReturn")==0 ? 0 : Math.max(0,limit-3);
            if (recovering.get(id) != mode || angle<=target+.05) { recovering.remove(id); states.put(id,"stable"); continue; }
            controlled=true;
            pitchClaimed=mode != Mode.ROLL;
            var bodies=LinearMovementGeometry.capture(heart);var physics=SubLevelPhysicsSystem.get(level);
            if (bodies.isEmpty() || physics==null) { states.put(id,"blocked"); continue; }
            var pivot=rotationPivot!=null?rotationPivot:SableBodyProbe.toWorld(level,heart.getBlockPos().getCenter());
            double radius=AutoFacingGeometry.radius(bodies,pivot),degrees=Math.min(module.value("gyroSpeed")/20,angle-target);
            boolean collision=module.value("gyroCollision")==1;
            if (collision) degrees=Math.min(degrees,Math.toDegrees(4/radius));
            var turn=alignment.turn(degrees);
            if (signalTurn != null && signalTurn.tickWithGyroscope(heart,
                    new Recovery(bodies, pivot, radius, turn, collision, preserveTranslation, alignment.axis()))) {
                states.put(id,"recovering");
                continue;
            }
            if (collision && !AutoFacingGeometry.clearTurn(level,bodies,pivot,turn,radius)) { states.put(id,CollisionWorkBudget.exhausted(level)?"budget":"blocked"); continue; }
            var rotated=AutoFacingGeometry.rotated(bodies,pivot,turn);
            if (!LinearMovementGeometry.loadedDestination(level,rotated)) { states.put(id,"blocked"); continue; }
            applyRecovery(physics, rotated, preserveTranslation, alignment.axis());
            heart.modules().movementTurned(heart, pivot, turn);
            dev.sablelife.ownership.LoadedCoreIndex.geometryChanged(level);states.put(id,"recovering");
        }
        states.keySet().retainAll(keep);recovering.keySet().retainAll(keep);return controlled;
    }
    static void applyRecovery(SubLevelPhysicsSystem physics, List<LinearMovementGeometry.Body> rotated,
                              boolean preserveTranslation, Vec3 correctionAxis) {
        var pipeline = physics.getPipeline();
        for (var body : rotated) {
            var angular = preserveTranslation ? pipeline.getAngularVelocity(body.body(), new Vector3d())
                    : body.body().latestAngularVelocity;
            // Full leveling damps pitch and roll. A single axis must leave the other spin intact.
            var damping = new Vector3d(-angular.x, 0, -angular.z);
            if (correctionAxis != null) {
                damping.set(correctionAxis.x, correctionAxis.y, correctionAxis.z);
                damping.mul(-damping.dot(angular));
            }
            if (preserveTranslation) {
                // Keep the drive and step assist already applied by Linear movement this tick.
                pipeline.teleport(body.body(), body.position(), body.rotation());
                pipeline.addLinearAndAngularVelocity(body.body(), new Vector3d(), damping);
            } else {
                var velocity = new Vector3d(body.body().latestLinearVelocity);
                var spin = damping.add(angular);
                pipeline.resetVelocity(body.body());
                pipeline.teleport(body.body(), body.position(), body.rotation());
                pipeline.addLinearAndAngularVelocity(body.body(), velocity, spin);
            }
        }
    }
    public static void preview(net.minecraft.server.level.ServerPlayer player,HeartBlockEntity heart,VirtualModule module) {
        var center=module.anchors().getFirst().world(heart,false);var current=down(heart,module);
        // Use existing short-lived outline slots and the shared shader-compatible line material.
        // Different arrow lengths keep both tips readable when the calibrated axis is level.
        MarkOutline.send(player,MarkOutline.Kind.ALIGN_DOWN,0x33CCFF,arrow(center,DOWN,2.6));
        MarkOutline.send(player,MarkOutline.Kind.DETAIL,0xFF9933,current==null?List.of():arrow(center,current,2.2));
        var mode = mode(module);
        double angle = Math.toRadians(module.value("gyroTilt"));
        if (mode != Mode.BOTH) {
            var alignment = alignment(heart, module, mode);
            var edges = new ArrayList<Vec3>();
            if (alignment != null) {
                var previous = center;
                for (int i = 0; i <= 48; i++) {
                    var point = center.add(alignment.boundary(angle * (i / 24.0 - 1)).scale(2));
                    edges.add(previous);
                    edges.add(point);
                    previous = point;
                }
                edges.add(previous);
                edges.add(center);
            }
            MarkOutline.send(player, MarkOutline.Kind.VOLUME, 0x33FF66, edges);
            String label = mode == Mode.OFF ? "state_axes_off" : current == null ? "state_uncalibrated"
                    : alignment == null ? "state_front_invalid" : "axis_preview";
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.gyro_" + label),true);
            return;
        }
        double radius=2*Math.sin(angle),height=-2*Math.cos(angle);
        var edges=new ArrayList<Vec3>(104);
        if(Math.abs(radius)<1E-6){
            var tip=center.add(0,height,0);edges.add(tip.add(-.12,0,0));edges.add(tip.add(.12,0,0));
            edges.add(tip.add(0,0,-.12));edges.add(tip.add(0,0,.12));edges.add(center);edges.add(tip);
        }else{
            for(int n=0;n<48;n++){
                double a=n*Math.PI*2/48,b=(n+1)*Math.PI*2/48;
                edges.add(center.add(Math.cos(a)*radius,height,Math.sin(a)*radius));
                edges.add(center.add(Math.cos(b)*radius,height,Math.sin(b)*radius));
            }
            for(int n=0;n<4;n++){double a=n*Math.PI/2;edges.add(center);edges.add(center.add(Math.cos(a)*radius,height,Math.sin(a)*radius));}
        }
        MarkOutline.send(player,MarkOutline.Kind.VOLUME,0x33FF66,edges);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.gyro_preview_help"),true);
    }
    private static List<Vec3> arrow(Vec3 center,Vec3 direction,double length){
        var axis=direction.normalize();var tip=center.add(axis.scale(length));
        var u=axis.cross(Math.abs(axis.y)>.9?new Vec3(0,0,1):new Vec3(0,1,0)).normalize();var v=axis.cross(u);
        var base=tip.subtract(axis.scale(.28));var edges=new ArrayList<Vec3>(10);edges.add(center);edges.add(tip);
        for(var side:List.of(u,u.scale(-1),v,v.scale(-1))){edges.add(tip);edges.add(base.add(side.scale(.13)));}
        return edges;
    }
}
