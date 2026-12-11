package dev.sablelife.heart;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.module.LinearMovementGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaterniond;
import java.util.*;

/** Main-thread, shape-aware contact clearing. Never uses a whole body bound as proof of a hit. */
public final class TerrainBreaker {
 public static final int BREAKS_PER_TICK=128,WORK_PER_TICK=32768;
 private record Pending(BlockState state,long start,long seen){}
 private final Map<BlockPos,Pending> pending=new HashMap<>();private final Map<UUID,Long> cursors=new HashMap<>();
 private long tick=Long.MIN_VALUE;private int work,broken;private boolean waiting;
 private List<LinearMovementGeometry.Body> supportBodies=List.of();
 private ManualFootProtection.Coverage manualFeet=ManualFootProtection.Coverage.EMPTY;
 public boolean brokeThisTick(long now){return tick==now&&broken>0;}
 private static final class WorldBudget {long tick=Long.MIN_VALUE;int remaining;}
 private static final Map<ServerLevel,WorldBudget> budgets=new WeakHashMap<>();
 public void clear(){pending.clear();cursors.clear();supportBodies=List.of();manualFeet=ManualFootProtection.Coverage.EMPTY;tick=Long.MIN_VALUE;}
 private boolean spend(ServerLevel level){var budget=budgets.computeIfAbsent(level,l->new WorldBudget());if(budget.tick!=level.getGameTime()){budget.tick=level.getGameTime();budget.remaining=131072;}if(budget.remaining<=0)work=0;if(work<=0)return false;work--;budget.remaining--;return true;}
 public void tick(HeartBlockEntity heart){
  if(!ready(heart)){clear();return;}
  if(disabledBySignal(heart))return;
  var bodies=LinearMovementGeometry.capture(heart);
  // Travel can run before turning. Refresh marked volumes from the poses used by the later physics pass.
  if(tick==heart.getLevel().getGameTime()&&!heart.terrainSettings().footAreas().isEmpty())
   refreshSupport(heart,bodies);
  for(var body:bodies){
   var velocity=body.body().latestLinearVelocity;
   var step=new Vec3(velocity.x,velocity.y,velocity.z).scale(.05);
   if(step.length()>2)step=step.normalize().scale(2);
   advance(heart,List.of(body),step);
  }
 }
 private void refreshSupport(HeartBlockEntity heart,List<LinearMovementGeometry.Body> bodies){
  supportBodies=bodies;
  manualFeet=ManualFootProtection.captureCoverage(heart);
  if(manualFeet.wholeParts().isEmpty())return;
  var all=new ArrayList<>(bodies);
  for(var part:manualFeet.wholeParts().values())
   if(!part.isRemoved()&&bodies.stream().noneMatch(body->body.body()==part))all.add(LinearMovementGeometry.captureBody(part));
  supportBodies=List.copyOf(all);
 }
 private boolean ready(HeartBlockEntity heart){return heart.getLevel() instanceof ServerLevel&&!heart.isControlCore()&&!heart.isSurvivalCore()&&heart.operational()&&heart.terrainSettings().enabled();}
 private boolean disabledBySignal(HeartBlockEntity heart) {
  int selected = heart.terrainSettings().disableChannel();
  if (selected == 0 || heart.wireless().resetStrength(selected - 1) == 0) return false;
  pending.clear();
  waiting = false;
  return true;
 }
 /** True means a known breakable contact is waiting: Travel should not climb that obstacle yet. */
 public boolean advance(HeartBlockEntity heart,List<LinearMovementGeometry.Body> bodies,Vec3 requested){
  if(!ready(heart)||disabledBySignal(heart))return false;var level=(ServerLevel)heart.getLevel();long now=level.getGameTime();
  boolean protectFloor=heart.terrainSettings().floor();
  if(tick!=now){tick=now;work=WORK_PER_TICK;broken=0;waiting=false;refreshSupport(heart,LinearMovementGeometry.capture(heart));var kept=new HashSet<UUID>();supportBodies.forEach(b->kept.add(b.body().getUniqueId()));cursors.keySet().retainAll(kept);pending.entrySet().removeIf(e->now-e.getValue().seen>10);}
  if(!Double.isFinite(requested.lengthSqr())||requested.length()>8)return waiting;
  var fullyProtected=manualFeet.fullyProtectedParts();
  for(var body:bodies){if(body.body().isRemoved()||work<=0)break;var bodyId=body.body().getUniqueId();if(fullyProtected.contains(bodyId))continue;var area=body.box().expandTowards(requested).inflate(.09);if(!Double.isFinite(area.getCenter().lengthSqr()+area.getSize()))continue;int minX=(int)Math.floor(area.minX),maxX=(int)Math.floor(area.maxX),minY=Math.max(level.getMinBuildHeight(),(int)Math.floor(area.minY)),maxY=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(area.maxY)),minZ=(int)Math.floor(area.minZ),maxZ=(int)Math.floor(area.maxZ);
   long nx=(long)maxX-minX+1,ny=(long)maxY-minY+1,nz=(long)maxZ-minZ+1,total=nx*ny*nz;if(nx<=0||ny<=0||nz<=0||nx>4096||ny>4096||nz>4096||total>16777216)continue;
   long cursor=cursors.getOrDefault(bodyId,0L)%total;int scans=(int)Math.min(total,4096);int axis=Math.abs(requested.x)>=Math.abs(requested.z)?0:2;boolean positive=axis==0?requested.x>=0:requested.z>=0;
   int visited=0;for(int i=0;i<scans&&work>0;i++){visited++;
    long at=(cursor+i)%total;int x,y,z;if(axis==0){long layer=at/(ny*nz);x=positive?maxX-(int)layer:minX+(int)layer;y=minY+(int)(at%ny);z=minZ+(int)(at/ny%nz);}else{long layer=at/(nx*ny);z=positive?maxZ-(int)layer:minZ+(int)layer;x=minX+(int)(at%nx);y=minY+(int)(at/nx%ny);}
    if(!spend(level))break;var pos=new BlockPos(x,y,z);if(!level.hasChunkAt(pos)||!level.getWorldBorder().isWithinBounds(pos)||Sable.HELPER.getContaining(level,pos)!=null)continue;var state=level.getBlockState(pos);
    if(state.isAir()||state.getDestroySpeed(level,pos)<0||heart.terrainSettings().protects(state))continue;
    var collision=state.getCollisionShape(level,pos);boolean solid=!collision.isEmpty();
    var shapes=(solid?collision:TerrainBlockShapes.outline(level,pos,state)).toAabbs();if(shapes.isEmpty())continue;
    boolean hit=false,support=false,checkFloor=solid&&protectFloor;Vec3 point=pos.getCenter();
    for(var shape:shapes){var box=shape.move(pos);var contact=contact(level,body,box,requested,checkFloor);if(contact!=null){hit=true;support|=contact.support;point=contact.point;}}
    if(hit&&!support&&(checkFloor||!fullyProtected.isEmpty())){
     if(checkFloor) support=manualFeet.wholeParts().containsKey(bodyId)
             ||ManualFootProtection.protects(manualFeet.frames(),bodyId,requested,pos,shapes);
     if(!support)support=protectedByOtherBody(level,pos,shapes,body,checkFloor);
     if(!support&&checkFloor)support=continuousFloor(level,pos,collision.max(Direction.Axis.Y),shapes,body);
    }
    if(support){pending.remove(pos);continue;}
    if(!hit||work<=0)continue;
    var old=pending.get(pos);if(old==null||old.state!=state||now-old.seen>10)old=new Pending(state,now,now);
    if(pending.size()<512||pending.containsKey(pos))pending.put(pos,new Pending(state,old.start,now));else continue;
    if(now-old.start<heart.terrainSettings().delay()||broken>=BREAKS_PER_TICK){waiting=true;continue;}
    if(!level.getBlockState(pos).equals(state))continue;
    var linear=body.body().latestLinearVelocity;var angular=motion(body,point).subtract(linear.x,linear.y,linear.z).scale(.05);Vec3 direction=requested.lengthSqr()>1e-8?requested.add(angular):motion(body,point).scale(.05);if(direction.lengthSqr()<1e-8)direction=pos.getCenter().subtract(body.box().getCenter());if(direction.lengthSqr()<1e-8)direction=new Vec3(0,1,0);
    if(level.destroyBlock(pos,heart.terrainSettings().drops())){broken++;pending.remove(pos);if(heart.terrainSettings().debris())debris(level,pos,state,direction);}
   }
   cursors.put(bodyId,(cursor+visited)%total);
  }return waiting;
 }
 private record Contact(Vec3 point,boolean support){}

 private boolean protectedByOtherBody(ServerLevel level,BlockPos pos,List<AABB> shapes,
                                       LinearMovementGeometry.Body striking,boolean checkFloor){
  if(supportBodies.size()==1&&supportBodies.getFirst().body()==striking.body())return false;
  var cell=new AABB(pos);
  for(var other:supportBodies){
   if(other.body()==striking.body()||other.body().isRemoved())continue;
   var id=other.body().getUniqueId();
   boolean complete=manualFeet.fullyProtectedParts().contains(id);
   if((!checkFloor&&!complete)||!other.box().inflate(.1).intersects(cell))continue;
   boolean whole=complete||manualFeet.wholeParts().containsKey(id);
   for(var shape:shapes){
    var touching=contact(level,other,shape.move(pos),Vec3.ZERO,!whole);
    if(touching!=null&&(whole||touching.support))return true;
    if(work<=0)return false;
   }
  }
  return false;
 }

 /** Preserve a shallow foot scrape on a continuous exposed floor when the exact contact is ambiguous. */
 private boolean continuousFloor(ServerLevel level, BlockPos pos, double height, List<AABB> shapes, LinearMovementGeometry.Body body) {
  double penetration=pos.getY()+height-body.box().minY;
  if(penetration<0||penetration>Math.min(.5,body.box().getYsize()/2)||!flatTop(shapes,height)||!spend(level))return false;
  var above=pos.above();
  if(!level.getBlockState(above).getCollisionShape(level,above).isEmpty())return false;
  return (floorNeighbor(level,pos.east(),height)||floorNeighbor(level,pos.west(),height))
          &&(floorNeighbor(level,pos.north(),height)||floorNeighbor(level,pos.south(),height));
 }

 private boolean floorNeighbor(ServerLevel level, BlockPos pos, double height) {
  if(!spend(level)||!level.hasChunkAt(pos))return false;
  var shape=level.getBlockState(pos).getCollisionShape(level,pos);
  if(shape.isEmpty()||Math.abs(shape.max(Direction.Axis.Y)-height)>1e-5||!flatTop(shape.toAabbs(),height))return false;
  var above=pos.above();
  return level.getBlockState(above).getCollisionShape(level,above).isEmpty();
 }

 private static boolean flatTop(List<AABB> shapes, double height) {
  for(var shape:shapes)if(Math.abs(shape.maxY-height)<=1e-5&&shape.minX<=0&&shape.maxX>=1&&shape.minZ<=0&&shape.maxZ>=1)return true;
  return false;
 }

 private enum FootContact { NONE, CURRENT_SUPPORT, SWEPT_SUPPORT, SIDE }
 private Contact contact(ServerLevel level,LinearMovementGeometry.Body body,AABB target,Vec3 step,boolean protectFloor){
  var bounds=body.body().getPlot().getBoundingBox();if(bounds==null)return null;
  var pose=body.body().logicalPose();
  var previous=protectFloor?body.body().lastPose():null;
  var scale=pose.scale();
  double sx=Math.abs(scale.x()),sy=Math.abs(scale.y()),sz=Math.abs(scale.z());
  if(!Double.isFinite(sx+sy+sz)||sx==0||sy==0||sz==0)return null;
  var padding=new Vec3(.025*Math.min(1,sx),.025*Math.min(1,sy),.025*Math.min(1,sz));
  var rotation=new Quaterniond(pose.orientation());int samples=Math.min((int)Math.ceil(step.length()/.25),32);boolean hit=false,sideSeen=false;Vec3 point=target.getCenter();
  for(int n=0;n<=samples;n++){if(!spend(level))return null;var shift=n==0?Vec3.ZERO:step.scale(n/(double)samples);double x0=Double.POSITIVE_INFINITY,y0=x0,z0=x0,x1=Double.NEGATIVE_INFINITY,y1=x1,z1=x1;
   boolean sweptSupport=false;
   for(int i=0;i<8;i++){var p=new Vec3((i&1)==0?target.minX:target.maxX,(i&2)==0?target.minY:target.maxY,(i&4)==0?target.minZ:target.maxZ).subtract(shift);p=pose.transformPositionInverse(p);x0=Math.min(x0,p.x);y0=Math.min(y0,p.y);z0=Math.min(z0,p.z);x1=Math.max(x1,p.x);y1=Math.max(y1,p.y);z1=Math.max(z1,p.z);}
   int minX=Math.max(bounds.minX(),(int)Math.floor(x0-.04)),maxX=Math.min(bounds.maxX(),(int)Math.floor(x1+.04)),minY=Math.max(bounds.minY(),(int)Math.floor(y0-.04)),maxY=Math.min(bounds.maxY(),(int)Math.floor(y1+.04)),minZ=Math.max(bounds.minZ(),(int)Math.floor(z0-.04)),maxZ=Math.min(bounds.maxZ(),(int)Math.floor(z1+.04));
   if(minX>maxX||minY>maxY||minZ>maxZ)continue;
   if((long)(maxX-minX+1)*(maxY-minY+1)*(maxZ-minZ+1)>512)continue;
   for(var local:BlockPos.betweenClosed(minX,minY,minZ,maxX,maxY,maxZ)){if(!spend(level))return null;if(!level.hasChunkAt(local))continue;var state=level.getBlockState(local);if(state.isAir())continue;
    for(var shape:state.getCollisionShape(level,local).toAabbs()){var localCenter=shape.getCenter().add(local.getX(),local.getY(),local.getZ());var start=pose.transformPosition(localCenter);var center=start.add(shift);var half=new Vec3(shape.getXsize()*sx/2,shape.getYsize()*sy/2,shape.getZsize()*sz/2);
     if(!ContactBox.intersects(center,half.add(padding),rotation,target))continue;
     hit=true;point=center;
     if(protectFloor){
      var foot=footContact(start,half,rotation,target,step,shift,center);
      if(foot==FootContact.CURRENT_SUPPORT)return new Contact(point,true);
      if(n==0&&foot!=FootContact.SWEPT_SUPPORT&&supportedByPreviousPose(previous,pose,localCenter,shape,start,half,target))
       foot=FootContact.SWEPT_SUPPORT;
      sweptSupport|=foot==FootContact.SWEPT_SUPPORT;
      sideSeen|=foot==FootContact.SIDE;
     }
    }
   }
   // Higher voxels can reach a wall's top after a lower voxel has already struck its side.
   if(sweptSupport&&!sideSeen)return new Contact(point,true);
  }return hit?new Contact(point,false):null;
 }
 private static FootContact footContact(Vec3 start,Vec3 half,Quaterniond rotation,AABB target,Vec3 step,Vec3 shift,Vec3 center){
  var extent=extent(rotation,half);
  var world=new AABB(center.subtract(extent),center.add(extent));
  double gap=target.maxY-world.minY;
  double verticalTolerance=.08*Math.min(1,world.getYsize());
  if(support(world,target)){
   if(shift.lengthSqr()==0)return FootContact.CURRENT_SUPPORT;
   // Near-level grazing onto the next floor block is support even if horizontal overlap starts later.
   if(Math.abs(gap)<=verticalTolerance&&Math.abs(gap+shift.y)<=verticalTolerance)return FootContact.SWEPT_SUPPORT;
  }
  if(step.y<0&&target.maxY<=start.y&&ContactBox.firstContactSupports(start,half,rotation,target,step))
   return FootContact.SWEPT_SUPPORT;
  return gap>verticalTolerance?FootContact.SIDE:FootContact.NONE;
 }
 /** Classify real current contacts that may already have sunk past the top after the physics step. */
 private static boolean supportedByPreviousPose(Pose3dc previous,Pose3d current,Vec3 localCenter,AABB shape,
                                                 Vec3 center,Vec3 half,AABB target){
  if(previous==null)return false;
  var previousCenter=previous.transformPosition(localCenter);
  var displacement=center.subtract(previousCenter);
  if(!(displacement.lengthSqr()<=4)||target.maxY>previousCenter.y)return false;

  var previousRotation=new Quaterniond(previous.orientation());
  var previousScale=previous.scale();
  var previousHalf=scaledHalf(shape,previousScale);
  var previousExtent=extent(previousRotation,previousHalf);
  var previousBounds=new AABB(previousCenter.subtract(previousExtent),previousCenter.add(previousExtent));
  boolean rotated=Math.abs(previousRotation.dot(current.orientation()))<1-1e-7;
  boolean resized=previousHalf.distanceToSqr(half)>1e-12;
  if(!rotated&&!resized&&displacement.lengthSqr()<1e-12)return false;

  if(support(previousBounds,target)&&ContactBox.intersects(previousCenter,previousHalf,previousRotation,target))return true;
  if(previousBounds.minY<target.maxY-1e-5)return false;
  if(!rotated&&!resized)
   return displacement.y<0&&ContactBox.firstContactSupports(previousCenter,previousHalf,previousRotation,target,displacement);

  if(!ContactBox.intersects(center,half,current.orientation(),target))return false;
  // Find first contact with the full collision shape. The first overlap must include its upper face.
  var sample=new Pose3d();
  double low=0,high=1;
  for(int i=0;i<8;i++){
   double middle=(low+high)/2;
   previous.lerp(current,middle,sample);
   var sampleCenter=sample.transformPosition(localCenter);
   var sampleHalf=scaledHalf(shape,sample.scale());
   if(ContactBox.intersects(sampleCenter,sampleHalf,sample.orientation(),target))high=middle;
   else low=middle;
  }
  previous.lerp(current,high,sample);
  var sampleCenter=sample.transformPosition(localCenter);
  var sampleHalf=scaledHalf(shape,sample.scale());
  double faceDepth=Math.min(.02,target.getYsize()/4);
  var top=new AABB(target.minX,target.maxY-faceDepth,target.minZ,target.maxX,target.maxY,target.maxZ);
  return ContactBox.intersects(sampleCenter,sampleHalf,sample.orientation(),top);
 }
 private static Vec3 scaledHalf(AABB shape,org.joml.Vector3dc scale){
  return new Vec3(shape.getXsize()*Math.abs(scale.x())/2,shape.getYsize()*Math.abs(scale.y())/2,
          shape.getZsize()*Math.abs(scale.z())/2);
 }
 public static boolean support(AABB body,AABB block){
  double x=Math.min(body.maxX,block.maxX)-Math.max(body.minX,block.minX);
  double y=Math.min(body.maxY,block.maxY)-Math.max(body.minY,block.minY);
  double z=Math.min(body.maxZ,block.maxZ)-Math.max(body.minZ,block.minZ);
  double heightScale=Math.min(1,body.getYsize());
  return block.maxY<=body.getCenter().y+.03*heightScale&&x>.04*Math.min(1,body.getXsize())
          &&z>.04*Math.min(1,body.getZsize())&&y<=Math.min(x,z)+.08*heightScale;
 }
 private static Vec3 extent(Quaterniond q,Vec3 half){var a=ContactBox.rotate(q,new Vec3(1,0,0));var b=ContactBox.rotate(q,new Vec3(0,1,0));var c=ContactBox.rotate(q,new Vec3(0,0,1));return new Vec3(Math.abs(a.x)*half.x+Math.abs(b.x)*half.y+Math.abs(c.x)*half.z,Math.abs(a.y)*half.x+Math.abs(b.y)*half.y+Math.abs(c.y)*half.z,Math.abs(a.z)*half.x+Math.abs(b.z)*half.y+Math.abs(c.z)*half.z);}
 private static Vec3 motion(LinearMovementGeometry.Body body,Vec3 point){var p=body.body().logicalPose().position();var r=point.subtract(p.x(),p.y(),p.z());var v=body.body().latestLinearVelocity;var a=body.body().latestAngularVelocity;return new Vec3(v.x,v.y,v.z).add(new Vec3(a.x,a.y,a.z).cross(r));}
 private static void debris(ServerLevel level,BlockPos pos,BlockState state,Vec3 direction){double speed=Math.clamp(direction.length(),.15,1);var packet=new dev.sablelife.module.TerrainDebrisPacket(pos.getCenter(),direction.normalize().scale(speed),Block.getId(state));for(var p:level.players())if(p.position().distanceToSqr(pos.getCenter())<80*80&&dev.sablelife.module.VisualBudget.allow(p,8))net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,packet);}
}
