package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import dev.ryanhcode.sable.api.physics.constraint.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** World is frame one: selected linear axes stay world-aligned even while the body swings. */
public final class ModuleHoverAnchor {
    record Locks(boolean yaw, boolean pitch, boolean roll) {
        static final Locks FREE = new Locks(false, false, false);
        static Locks of(VirtualModule m) {
            return new Locks(m.value("hoverYaw")==1, m.value("hoverPitch")==1, m.value("hoverRoll")==1);
        }
        boolean all() { return yaw && pitch && roll; }
        boolean any() { return yaw || pitch || roll; }
        boolean locked(ConstraintJointAxis axis) {
            return switch (axis) {
                case ANGULAR_X -> pitch;
                case ANGULAR_Y -> yaw;
                case ANGULAR_Z -> roll;
                default -> false;
            };
        }
    }
    private record Settings(boolean x, boolean y, boolean z, Locks locks, boolean elastic,
                            double strength, double damping, double offset, double angle) {
        static Settings of(VirtualModule m) {
            boolean elastic = m.value("hoverMode")==1;
            return new Settings(m.value("hoverX")==1, m.value("hoverY")==1, m.value("hoverZ")==1,
                    Locks.of(m), elastic, m.value("hoverStrength"), m.value("hoverDamping"), m.value("hoverOffset"),
                    elastic ? Math.toRadians(m.value("hoverAngle")) : 0);
        }
        boolean constrains(){return x||y||z||locks.any()||damping>0;}
        boolean axis(int i){return i==0?x:i==1?y:z;}
    }
    private UUID moduleId;
    private ModuleAnchor anchor;
    private GenericConstraintHandle joint, angularJoint;
    private ServerLevel level;
    private Vec3 point;
    private Quaterniond reference;
    private Settings settings;
    public boolean active(){return joint!=null;}
    public boolean active(UUID id){return joint!=null && id.equals(moduleId);}
    boolean locksPosition() {
        return active() && settings != null && settings.x && settings.y && settings.z;
    }
    boolean blocksTranslation(Vec3 delta) {
        if (!active() || settings == null) return false;
        // Joint axes are in world space. Ignore solver noise on an otherwise free route.
        double tolerance = 1e-5 * Math.max(1, delta.length());
        return settings.x && Math.abs(delta.x) > tolerance
                || settings.y && Math.abs(delta.y) > tolerance
                || settings.z && Math.abs(delta.z) > tolerance;
    }
    boolean locksY(){return active() && settings!=null && settings.y;}
    Locks locks(){return active() && settings!=null ? settings.locks : Locks.FREE;}
    public boolean locksRotation(){return locks().all();}
    /** Rotate around the marked point's current position, preserving elastic/free-axis displacement. */
    public Vec3 rotationPivot(HeartBlockEntity heart){return active() && anchor!=null?anchor.world(heart,false):null;}
    private void removeJoint(){
        // Shutdown destroys the entire physics scene; do not call a retired native scene.
        if (level!=null && level.getServer().isRunning()) {
            if (angularJoint!=null && angularJoint.isValid()) angularJoint.remove();
            if (joint!=null && joint.isValid()) joint.remove();
        }
        angularJoint=null;
        joint=null;
    }
    public void clear(){removeJoint();moduleId=null;anchor=null;level=null;point=null;reference=null;settings=null;}
    public boolean tick(HeartBlockEntity heart){
        if(!(heart.getLevel() instanceof ServerLevel server) || !server.getServer().isRunning()
                || !heart.operational() || !heart.wireless().master()){clear();return false;}
        VirtualModule chosen = null;
        Settings next = null;
        for (var module : heart.modules().all()) {
            if (!module.type().equals("hover_anchor") || !HeartModules.triggered(module,heart)) continue;
            var candidate = Settings.of(module);
            if (!candidate.constrains()) continue;
            chosen = module;
            next = candidate;
            break;
        }
        if (chosen == null) { clear(); return false; }
        var mark = chosen.anchors().getFirst();
        if (moduleId != null && (level != server || !chosen.id().equals(moduleId) || !mark.equals(anchor)
                || joint != null && !joint.isValid() || angularJoint != null && !angularJoint.isValid())) clear();
        if (settings != null && !settings.equals(next)) {
            // An unlocked axis may have travelled far from the original pin. Capture
            // only newly locked coordinates and leave the other joint targets intact.
            if (point != null && (next.x && !settings.x || next.y && !settings.y || next.z && !settings.z)) {
                var here = mark.world(heart, false);
                if (here == null || !PhysicsModuleSupport.finite(here)) { clear(); return false; }
                point = new Vec3(next.x && !settings.x ? here.x : point.x,
                        next.y && !settings.y ? here.y : point.y,
                        next.z && !settings.z ? here.z : point.z);
            }
            if (!settings.locks.equals(next.locks)) reference = null;
            removeJoint();
        }
        if(joint==null){
            var body=mark.body(heart);var physics=SubLevelPhysicsSystem.get(server);
            if(!(body instanceof ServerSubLevel sub) || body.isRemoved() || physics==null){clear();return false;}
            if (point==null) point=mark.world(heart,false);
            if (reference==null) reference=new Quaterniond(body.logicalPose().orientation()).normalize().invert();
            if(point==null)return false;
            var local=mark.position(body).getCenter();var locks=EnumSet.noneOf(ConstraintJointAxis.class);
            for(int i=0;i<3;i++)if(next.axis(i)&&(!next.elastic||next.offset==0))locks.add(ConstraintJointAxis.LINEAR[i]);
            // Unequal pitch/roll locks need the marked forward direction. Keep positional
            // constraints in world space even if that direction is diagonal.
            boolean oriented = next.locks.pitch != next.locks.roll
                    || next.angle > 0 && (next.locks.pitch || next.locks.roll);
            boolean split = oriented && (next.x || next.y || next.z);
            var angularFrame = oriented ? headingFrame(mark) : new Quaterniond();
            var frame = split ? new Quaterniond() : angularFrame;
            var angularLocks = split ? EnumSet.noneOf(ConstraintJointAxis.class) : locks;
            // A zero angle preserves rigid locks, including existing elastic position pins.
            if (next.angle == 0) for (var axis : ConstraintJointAxis.ANGULAR)
                if (next.locks.locked(axis)) angularLocks.add(axis);
            var world = new Vector3d(point.x,point.y,point.z);
            var pivot = new Vector3d(local.x,local.y,local.z);
            joint=physics.getPipeline().addConstraint(null,sub,new GenericConstraintConfiguration(
                    world,pivot,frame,new Quaterniond(reference).mul(frame),locks));
            if(joint==null){clear();return false;}
            level=server;moduleId=chosen.id();anchor=mark;settings=next;
            if (split) {
                angularJoint=physics.getPipeline().addConstraint(null,sub,new GenericConstraintConfiguration(
                        world,pivot,angularFrame,new Quaterniond(reference).mul(angularFrame),angularLocks));
                if (angularJoint==null) { clear(); return false; }
            }
            for(int i=0;i<3;i++)if(next.axis(i)&&next.elastic&&next.offset>0){
                joint.setLimit(ConstraintJointAxis.LINEAR[i],-next.offset,next.offset);
                joint.setMotor(ConstraintJointAxis.LINEAR[i],0,next.strength,next.damping,false,0);
            }
            var rotation = split ? angularJoint : joint;
            for (var axis : ConstraintJointAxis.ANGULAR) {
                if (next.locks.locked(axis)) {
                    if (next.angle > 0) {
                        rotation.setLimit(axis, -next.angle, next.angle);
                        rotation.setMotor(axis, 0, next.strength, next.damping, false, 0);
                    }
                } else if (next.damping > 0) {
                    // Free axes retain damping but have neither a limit nor a preferred angle.
                    rotation.setMotor(axis, 0, 0, next.damping, false, 0);
                }
            }
        }
        return true;
    }

    private Quaterniond headingFrame(ModuleAnchor mark) {
        var face = mark.face();
        var pose = new Quaterniond(reference).invert();
        var front = pose.transform(new Vector3d(face.getStepX(),face.getStepY(),face.getStepZ()));
        if (Math.hypot(front.x,front.z)<1e-6) front = pose.transform(new Vector3d(0,0,-1));
        if (Math.hypot(front.x,front.z)<1e-6) front = pose.transform(new Vector3d(1,0,0));
        return new Quaterniond().rotationY(Math.atan2(front.x,front.z));
    }
}
