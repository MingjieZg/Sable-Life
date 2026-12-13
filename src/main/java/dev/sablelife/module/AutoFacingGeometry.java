package dev.sablelife.module;

import dev.sablelife.attack.ContactBox;
import net.minecraft.world.phys.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** Rotation about the core, keeping every connected limb's relative pose. */
public final class AutoFacingGeometry {
    /** Local aim-origin displacement, with positive values meaning left and up from the marked front. */
    public static Vec3 aimOffset(Quaterniond orientation,Vec3 localFront,double left,double up){
        if(left==0&&up==0)return Vec3.ZERO;
        var localUp=Math.abs(localFront.y)>.9?new Vec3(0,0,-1):new Vec3(0,1,0);
        var localLeft=localUp.cross(localFront).normalize();
        localUp=localFront.cross(localLeft).normalize();
        return ContactBox.rotate(orientation,localLeft.scale(left).add(localUp.scale(up)));
    }
    /** Reference vector whose rotation puts the displaced forward ray through the target. */
    public static Vec3 aimReference(Vec3 front,Vec3 desired,Vec3 offset,boolean vertical){
        if(!vertical){front=new Vec3(front.x,0,front.z);desired=new Vec3(desired.x,0,desired.z);offset=new Vec3(offset.x,0,offset.z);}
        if(front.lengthSqr()<1e-10||desired.lengthSqr()<1e-10)return null;
        front=front.normalize();double along=offset.dot(front),side=Math.max(0,offset.lengthSqr()-along*along);
        double remaining=desired.lengthSqr()-side;
        if(remaining<0)return null;
        double distance=Math.sqrt(remaining)-along;
        return distance<=1e-6?null:offset.add(front.scale(distance));
    }
    public static Quaterniond turn(Vec3 front,Vec3 desired,boolean vertical,double maximumDegrees){
        if(!vertical){front=new Vec3(front.x,0,front.z);desired=new Vec3(desired.x,0,desired.z);}
        if(front.lengthSqr()<1e-10||desired.lengthSqr()<1e-10)return new Quaterniond();
        front=front.normalize();desired=desired.normalize();Quaterniond delta;
        if(vertical)delta=new Quaterniond().rotationTo(front.x,front.y,front.z,desired.x,desired.y,desired.z);
        else delta=new Quaterniond().rotateY(Math.atan2(front.cross(desired).y,front.dot(desired)));
        double angle=2*Math.acos(Math.min(1,Math.abs(delta.w)));
        return angle<1e-9?new Quaterniond():new Quaterniond().slerp(delta,Math.min(1,Math.toRadians(maximumDegrees)/angle));
    }
    /** Match elevation around a horizontal axis perpendicular to the marked heading. */
    public static Quaterniond pitchOnly(Vec3 front, Vec3 desired, Vec3 markedUp, double upOffset, double maximumDegrees) {
        double distance = desired.length();
        if (distance < 1e-5) return null;
        double flat = front.horizontalDistance();
        // A vertical face has no azimuth. Use its own up direction to choose the plane, never the target's bearing.
        var heading = flat < 1e-8
                ? new Vec3(markedUp.x, 0, markedUp.z).normalize().scale(front.y > 0 ? -1 : 1)
                : new Vec3(front.x / flat, 0, front.z / flat);
        var pitchUp = heading.scale(-front.y).add(0, flat, 0);
        double offset = upOffset * markedUp.dot(pitchUp);
        if (Math.abs(offset) >= distance) return null;
        double elevation = Math.atan2(desired.y, desired.horizontalDistance()) - Math.asin(offset / distance);
        // Retain a horizontal projection straight above/below so the next step can recover the same heading.
        double limit = Math.PI / 2 - 1e-6;
        double delta = Math.clamp(elevation, -limit, limit) - Math.atan2(front.y, flat);
        double step = Math.toRadians(maximumDegrees);
        return new Quaterniond().rotateAxis(Math.clamp(delta, -step, step), -heading.z, 0, heading.x);
    }

    public static AABB rotatedBox(AABB box,Vec3 pivot,Quaterniond rotation){
        AABB result=null;
        for(int x=0;x<2;x++)for(int y=0;y<2;y++)for(int z=0;z<2;z++){
            var v=new Vec3(x==0?box.minX:box.maxX,y==0?box.minY:box.maxY,z==0?box.minZ:box.maxZ);
            var p=pivot.add(ContactBox.rotate(rotation,v.subtract(pivot)));var point=new AABB(p,p);
            result=result==null?point:result.minmax(point);
        }return result;
    }
    public static List<LinearMovementGeometry.Body> rotated(List<LinearMovementGeometry.Body> bodies,Vec3 pivot,Quaterniond turn){
        return bodies.stream().map(b->{var relative=new Vec3(b.position().x-pivot.x,b.position().y-pivot.y,b.position().z-pivot.z);var p=pivot.add(ContactBox.rotate(turn,relative));
            return new LinearMovementGeometry.Body(b.body(),new Vector3d(p.x,p.y,p.z),new Quaterniond(turn).mul(b.rotation()),rotatedBox(b.box(),pivot,turn));}).toList();
    }
    public static double radius(List<LinearMovementGeometry.Body> bodies,Vec3 pivot){
        double radius=1;for(var b:bodies){var box=b.box();for(int x=0;x<2;x++)for(int y=0;y<2;y++)for(int z=0;z<2;z++)radius=Math.max(radius,pivot.distanceTo(new Vec3(x==0?box.minX:box.maxX,y==0?box.minY:box.maxY,z==0?box.minZ:box.maxZ)));}return radius;
    }
    public static boolean clearTurn(net.minecraft.server.level.ServerLevel level,List<LinearMovementGeometry.Body> bodies,Vec3 pivot,Quaterniond turn,double radius){
        return clearTurn(level,bodies,pivot,turn,Math.clamp(turnSteps(turn,radius),1,16));
    }
    static boolean clearCombinedTurn(net.minecraft.server.level.ServerLevel level, List<LinearMovementGeometry.Body> bodies,
                                     Vec3 pivot, Quaterniond turn, double radius) {
        // Both controllers may contribute up to a full sweep. Keep the same sampling distance.
        int steps = turnSteps(turn, radius);
        return steps <= 32 && clearTurn(level, bodies, pivot, turn, Math.max(1, steps));
    }
    private static int turnSteps(Quaterniond turn, double radius) {
        double angle = 2 * Math.acos(Math.min(1, Math.abs(turn.w)));
        return (int) Math.ceil(angle * radius / .25 - 1e-9);
    }
    private static boolean clearTurn(net.minecraft.server.level.ServerLevel level, List<LinearMovementGeometry.Body> bodies,
                                     Vec3 pivot, Quaterniond turn, int steps) {
        for(int i=1;i<=steps;i++)if(!LinearMovementGeometry.clear(level,rotated(bodies,pivot,new Quaterniond().slerp(turn,i/(double)steps)),Vec3.ZERO,Vec3.ZERO,false))return false;
        return true;
    }
    private AutoFacingGeometry(){}
}
