package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.attack.AttackVolume;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import org.joml.Quaterniond;
import java.util.*;

/** Conservative full-limb bounds prevent terrain penetration, including swept Travel steps. */
public final class LinearMovementGeometry {
    public record Body(ServerSubLevel body, Vector3d position, Quaterniond rotation, AABB box) {}
    /** Small fixed contact skin: a one-block bound becomes 0.9, without shrinking large machines by 10%. */
    public static AABB contactBounds(AABB box) {
        return box.deflate(Math.min(.05,box.getXsize()*.25),Math.min(.05,box.getYsize()*.25),Math.min(.05,box.getZsize()*.25));
    }
    public static Vec3 direction(HeartBlockEntity heart,VirtualModule module){
        var forward=ModuleCombat.direction(heart,module);var anchor=module.anchors().getFirst();
        var bodyUp=dev.sablelife.attack.ContactBox.rotate(new Quaterniond(anchor.body(heart).logicalPose().orientation()),new Vec3(0,1,0));
        var right=forward.cross(bodyUp);if(right.lengthSqr()<.001)right=dev.sablelife.attack.ContactBox.rotate(new Quaterniond(anchor.body(heart).logicalPose().orientation()),new Vec3(1,0,0));
        right=right.normalize();var up=right.cross(forward).normalize();double yaw=Math.toRadians(module.value("moveHorizontal")),pitch=Math.toRadians(module.value("moveVertical"));
        return forward.scale(Math.cos(yaw)*Math.cos(pitch)).add(right.scale(Math.sin(yaw)*Math.cos(pitch))).add(up.scale(Math.sin(pitch))).normalize();
    }
    public static List<Body> capture(HeartBlockEntity heart){
        var root=Sable.HELPER.getContaining(heart.getLevel(),heart.getBlockPos());if(root==null||root.isRemoved())return List.of();
        var result=new ArrayList<Body>();
        for(var limb:SubLevelHelper.getConnectedChain(root)){
            if(!(limb instanceof ServerSubLevel server)||limb.isRemoved()||result.size()>=64)return List.of();
            result.add(captureBody(server));
        }return List.copyOf(result);
    }
    public static Body captureBody(ServerSubLevel body) {
        body.updateBoundingBox();
        var bounds = body.boundingBox();
        return new Body(body, new Vector3d(body.logicalPose().position()), new Quaterniond(body.logicalPose().orientation()),
                contactBounds(new AABB(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ())));
    }
    public static boolean connected(HeartBlockEntity heart,List<Body> bodies){var current=capture(heart);var own=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<ServerSubLevel,Boolean>());bodies.forEach(b->own.add(b.body()));return current.size()==bodies.size()&&current.stream().allMatch(b->own.contains(b.body()));}
    public static boolean clear(ServerLevel level,List<Body> bodies,Vec3 from,Vec3 to,boolean swept){
        return clear(level, bodies, from, to, swept, Sweep.BOUNDS);
    }
    private enum Sweep { BOUNDS, LIFT, FOLLOW }

    static boolean clearFollow(ServerLevel level,List<Body> bodies,Vec3 step){
        return clear(level,bodies,Vec3.ZERO,step,true,Sweep.FOLLOW);
    }

    /** Sweep every occupied shoulder of a stepped or hollow body, not just its highest face. */
    static boolean clearLift(ServerLevel level, List<Body> bodies, double rise) {
        return Double.isFinite(rise) && rise > 0
                && clear(level, bodies, Vec3.ZERO, new Vec3(0, rise, 0), true, Sweep.LIFT);
    }
    private static boolean clear(ServerLevel level,List<Body> bodies,Vec3 from,Vec3 to,boolean swept,Sweep mode){
        boolean precise=mode!=Sweep.BOUNDS;
        var budget=CollisionWorkBudget.begin(level);
        if(bodies.isEmpty())return false;
        var boxes=new ArrayList<AABB>();AABB total=null;long checked=0;
        for(var body:bodies){
            var box=swept?body.box().move(from).expandTowards(to.subtract(from)):body.box().move(to);
            if(box.minY<level.getMinBuildHeight()||box.maxY>level.getMaxBuildHeight()||!level.getWorldBorder().isWithinBounds(box))return false;
            int x0=(int)Math.floor(box.minX),x1=(int)Math.floor(box.maxX),y0=(int)Math.floor(box.minY),y1=(int)Math.floor(box.maxY),z0=(int)Math.floor(box.minZ),z1=(int)Math.floor(box.maxZ);
            long dx=(long)x1-x0+1,dy=(long)y1-y0+1,dz=(long)z1-z0+1;
            if(dx<=0||dy<=0||dz<=0||dx>262144||dy>262144||dz>262144||dx>262144/dy||dx*dy>262144/dz)return false;
            checked+=dx*dy*dz;if(checked>262144)return false;
            for(int x=x0>>4;x<=x1>>4;x++)for(int z=z0>>4;z<=z1>>4;z++)if(!level.hasChunk(x,z))return false;
            boxes.add(box);total=total==null?box:total.minmax(box);
        }
        // Capture other bodies once per check, not once for every limb. Do not cache moving poses across ticks.
        var own=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<ServerSubLevel,Boolean>());bodies.forEach(b->own.add(b.body()));
        var blockers=new ArrayList<dev.ryanhcode.sable.sublevel.SubLevel>();var container=SubLevelContainer.getContainer(level);
        if(container!=null)for(var other:container.getAllSubLevels()){
            if(other.isRemoved()||own.contains(other))continue;if(!budget.spend(1))return false;
            other.updateBoundingBox();var b=other.boundingBox();var box=new AABB(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ());
            if(box.intersects(total))blockers.add(other);
        }
        int[] bodyVisits={0};
        for(int i=0;i<boxes.size();i++){
            var box = boxes.get(i);
            var moving = precise ? bodies.get(i).body() : null;
            int x0=(int)Math.floor(box.minX),x1=(int)Math.floor(box.maxX),y0=(int)Math.floor(box.minY),y1=(int)Math.floor(box.maxY),z0=(int)Math.floor(box.minZ),z1=(int)Math.floor(box.maxZ);
            int volume=(x1-x0+1)*(y1-y0+1)*(z1-z0+1),visited=0;
            if(!budget.spend(volume))return false;
            try{
                for(var pos:BlockPos.betweenClosed(x0,y0,z0,x1,y1,z1)){
                    visited++;var state=level.getBlockState(pos);if(state.isAir())continue;
                    for(var shape:state.getCollisionShape(level,pos).toAabbs()) {
                        var hit = shape.move(pos);
                        if (!hit.intersects(box)) continue;
                        if (!precise) return false;
                        // Sweep the stationary voxel back through the current pose. A small contact
                        // skin keeps a resting sole or a flush riser from obstructing upward travel.
                        var inset = hit.deflate(Math.min(.02,hit.getXsize()*.2),
                                Math.min(.02,hit.getYsize()*.2),Math.min(.02,hit.getZsize()*.2));
                        var obstacle = new AttackVolume(inset.getCenter(), new Vec3(inset.getXsize()/2,0,0),
                                new Vec3(0,inset.getYsize()/2,0),new Vec3(0,0,inset.getZsize()/2));
                        if(sweepContact(level,moving,obstacle,to,budget,bodyVisits,mode)!=ShapeCheck.CLEAR)return false;
                    }
                }
            }finally{budget.refund(volume-visited);}
            for(var other:blockers) {
                var result = bodyShapeCheck(level, other, box, budget, bodyVisits, precise
                        ? obstacle -> sweepContact(level,moving,obstacle,to,budget,bodyVisits,mode)
                        : null);
                if (result != ShapeCheck.CLEAR) return false;
            }
        }
        return true;
    }
    /** Other bodies' enclosing boxes only select candidates; their air is never a collider. */
    enum ShapeCheck { CLEAR, OVERLAP, INCOMPLETE }

    // Test each pair independently. An existing side or sole contact may separate during
    // the lift, but another voxel of the very same stepped body can still hit a shelf.
    private static ShapeCheck sweepContact(ServerLevel level, ServerSubLevel moving, AttackVolume obstacle,
                                          Vec3 step, CollisionWorkBudget.Budget budget, int[] visits, Sweep mode) {
        return bodyShapeCheck(level, moving, obstacle.bounds().expandTowards(-step.x,-step.y,-step.z), budget, visits,
                voxel -> (mode!=Sweep.LIFT || !voxel.intersects(obstacle)) && voxel.intersectsWhileMoving(obstacle, step)
                        ? ShapeCheck.OVERLAP : ShapeCheck.CLEAR);
    }

    static ShapeCheck bodyShapeCheck(ServerLevel level,dev.ryanhcode.sable.sublevel.SubLevel other,AABB target,
            CollisionWorkBudget.Budget budget,int[] visits){
        return bodyShapeCheck(level, other, target, budget, visits, null);
    }
    private static ShapeCheck bodyShapeCheck(ServerLevel level,dev.ryanhcode.sable.sublevel.SubLevel other,AABB target,
            CollisionWorkBudget.Budget budget,int[] visits,java.util.function.Function<AttackVolume, ShapeCheck> narrowPhase){
        var worldBounds=other.boundingBox();
        if(!new AABB(worldBounds.minX(),worldBounds.minY(),worldBounds.minZ(),worldBounds.maxX(),worldBounds.maxY(),worldBounds.maxZ()).intersects(target))return ShapeCheck.CLEAR;
        var plot=other.getPlot().getBoundingBox();if(plot==null)return ShapeCheck.CLEAR;
        var pose=other.logicalPose();double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
        for(int corner=0;corner<8;corner++){
            var local=pose.transformPositionInverse(new Vec3((corner&1)==0?target.minX:target.maxX,(corner&2)==0?target.minY:target.maxY,(corner&4)==0?target.minZ:target.maxZ));
            if(!Double.isFinite(local.lengthSqr()))return ShapeCheck.INCOMPLETE;
            minX=Math.min(minX,local.x);minY=Math.min(minY,local.y);minZ=Math.min(minZ,local.z);
            maxX=Math.max(maxX,local.x);maxY=Math.max(maxY,local.y);maxZ=Math.max(maxZ,local.z);
        }
        int x0=(int)Math.max(plot.minX(),Math.floor(minX)),x1=(int)Math.min(plot.maxX(),Math.floor(maxX));
        int y0=(int)Math.max(plot.minY(),Math.floor(minY)),y1=(int)Math.min(plot.maxY(),Math.floor(maxY));
        int z0=(int)Math.max(plot.minZ(),Math.floor(minZ)),z1=(int)Math.min(plot.maxZ(),Math.floor(maxZ));
        if(x0>x1||y0>y1||z0>z1)return ShapeCheck.CLEAR;
        long dx=(long)x1-x0+1,dy=(long)y1-y0+1,dz=(long)z1-z0+1;int limit=32768-visits[0];
        if(dx>limit||dy>limit||dz>limit||dx>limit/dy||dx*dy>limit/dz)return ShapeCheck.INCOMPLETE;
        int count=(int)(dx*dy*dz);if(!budget.spend(count))return ShapeCheck.INCOMPLETE;
        visits[0]+=count;int checked=0;
        var area=new AttackVolume(target.getCenter(),new Vec3(target.getXsize()/2,0,0),new Vec3(0,target.getYsize()/2,0),new Vec3(0,0,target.getZsize()/2));
        try{
            for(var pos:BlockPos.betweenClosed(x0,y0,z0,x1,y1,z1)){
                checked++;if(!level.hasChunkAt(pos))return ShapeCheck.INCOMPLETE;
                var state=level.getBlockState(pos);if(state.isAir())continue;
                for(var shape:state.getCollisionShape(level,pos).toAabbs()){
                    if(!budget.spend(1))return ShapeCheck.INCOMPLETE;
                    var local=shape.getCenter().add(pos.getX(),pos.getY(),pos.getZ());var center=pose.transformPosition(local);
                    // Transform each half-axis as well: rotated or scaled bodies retain their actual shape.
                    var voxel=new AttackVolume(center,
                            pose.transformPosition(local.add(shape.getXsize()/2,0,0)).subtract(center),
                            pose.transformPosition(local.add(0,shape.getYsize()/2,0)).subtract(center),
                            pose.transformPosition(local.add(0,0,shape.getZsize()/2)).subtract(center));
                    if (!area.intersects(voxel)) continue;
                    if (narrowPhase == null) return ShapeCheck.OVERLAP;
                    var result = narrowPhase.apply(voxel);
                    if (result != ShapeCheck.CLEAR) return result;
                }
            }
        }finally{budget.refund(count-checked);}
        return ShapeCheck.CLEAR;
    }

    /** Force mode skips colliders but never loads chunks or moves outside the world's valid destination. */
    public static boolean loadedDestination(ServerLevel level,List<Body> bodies){
        if(bodies.isEmpty())return false;
        for(var b:bodies){var box=b.box();if(box.minY<level.getMinBuildHeight()||box.maxY>level.getMaxBuildHeight()||!level.getWorldBorder().isWithinBounds(box))return false;
            int x0=((int)Math.floor(box.minX))>>4,x1=((int)Math.floor(box.maxX))>>4,z0=((int)Math.floor(box.minZ))>>4,z1=((int)Math.floor(box.maxZ))>>4;
            if((long)(x1-x0+1)*(z1-z0+1)>4096)return false;
            for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)if(!level.hasChunk(x,z))return false;
        }return true;
    }
    public static List<Body> forcedDestination(List<Body> start,List<Body> current,Vec3 offset){
        return forcedDestination(start,current,offset,false);
    }
    static List<Body> forcedDestination(List<Body> start,List<Body> current,Vec3 offset,boolean freeY){
        var result=new ArrayList<Body>();
        for(var now:current){
            var original=start.stream().filter(b->b.body()==now.body()).findFirst().orElse(null);
            if(original==null)return List.of();
            var pos=new Vector3d(original.position()).add(offset.x,offset.y,offset.z);
            if(freeY)pos.y=now.position().y;
            var delta=new Vec3(pos.x-now.position().x,pos.y-now.position().y,pos.z-now.position().z);
            result.add(new Body(now.body(),pos,now.rotation(),now.box().move(delta)));
        }
        return List.copyOf(result);
    }
    public static boolean move(ServerLevel level,List<Body> bodies,Vec3 delta){
        return move(level,bodies,delta,false);
    }
    static boolean move(ServerLevel level,List<Body> bodies,Vec3 delta,boolean freeY){
        var system=SubLevelPhysicsSystem.get(level);
        if(system==null||bodies.isEmpty()||bodies.stream().anyMatch(b->b.body().isRemoved()))return false;
        var pipeline=system.getPipeline();
        for(var b:bodies){
            double vy=freeY ? pipeline.getLinearVelocity(b.body(),new Vector3d()).y : 0;
            pipeline.resetVelocity(b.body());
            pipeline.teleport(b.body(),new Vector3d(b.position()).add(delta.x,delta.y,delta.z),new Quaterniond(b.rotation()));
            if(vy!=0 && Double.isFinite(vy))pipeline.addLinearAndAngularVelocity(b.body(),new Vector3d(0,vy,0),new Vector3d());
        }
        dev.sablelife.ownership.LoadedCoreIndex.geometryChanged(level);
        return true;
    }
}
