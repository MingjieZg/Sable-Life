package dev.sablelife.testing;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.*;
import org.joml.Vector3d;
import java.util.*;
@GameTestHolder("sablelife_facing_tests") @PrefixGameTestTemplate(false)
public final class HoverAnchorGameTests {
 @GameTest(template="combat",batch="hover_lock_compat")
 public static void OldFlagAndIndependentLocksRoundTrip(GameTestHelper h) {
  var core=fixture(h);var m=anchor(core);
  var player=TestActors.creative(h.getLevel());player.setPos(ModuleArena.corePosition(core));
  var menu=new HeartDashboardMenu(2,player.getInventory(),core);
  var keys=List.of("hoverYaw","hoverPitch","hoverRoll");
  for(int old : new int[]{1,0}){
   var nbt=m.save();var settings=nbt.getCompound("Settings");
   keys.forEach(settings::remove);settings.remove("hoverAngle");settings.putDouble("hoverRotation",old);
   for(var restored:List.of(VirtualModule.load(nbt),ModulePreset.create(nbt))){
    h.assertTrue(restored.value("hoverAngle")==0,"Legacy lock became elastic");
    for(var k:keys)h.assertTrue(restored.value(k)==old,"Lost legacy lock "+k);
   }
  }
  int revision=core.modules().revision();
  h.assertTrue(!menu.action(player,revision,m.id(),"edit","hoverPitch",.5,"")
    && menu.action(player,revision,m.id(),"edit","hoverPitch",1,"")
    && !menu.action(player,revision,m.id(),"edit","hoverPitch",0,""),"Lock edit validation");
  h.assertTrue(m.edit("hoverAngle",95,"") && m.value("hoverAngle")==90
    && m.edit("hoverAngle",-1,"") && m.value("hoverAngle")==0
    && !m.edit("hoverAngle",Double.NaN,""),"Angle validation");
  h.assertTrue(menu.action(player,core.modules().revision(),m.id(),"edit","hoverAngle",15.5,""),"Angle edit");
  for(int mask=0;mask<8;mask++){
   for(int i=0;i<3;i++)m.edit(keys.get(i),(mask>>i)&1,"");
   for(var restored:List.of(VirtualModule.load(m.save()),ModulePreset.create(m.save()))){
    h.assertTrue(restored.value("hoverAngle")==15.5,"Lost configured angle");
    for(var k:keys)h.assertTrue(m.value(k)==restored.value(k),"Changed axis "+k+" for mask "+mask);
    h.assertTrue(restored.value("hoverRotation")== (mask==7?1:0),"Legacy flag drift");
   }
  }
  h.succeed();
 }
 @GameTest(template="combat",batch="hover_elastic_yaw",timeoutTicks=65)
 public static void ElasticYawHasTravelAndRestoresHeading(GameTestHelper h){
  angularPin(h,"hoverYaw",Direction.NORTH,new Vector3d(0,5,0),12);
 }
 @GameTest(template="combat",batch="hover_elastic_pitch",timeoutTicks=65)
 public static void ElasticPitchUsesMarkedHeading(GameTestHelper h){
  angularPin(h,"hoverPitch",Direction.EAST,new Vector3d(0,0,5),8);
 }
 @GameTest(template="combat",batch="hover_elastic_roll",timeoutTicks=65)
 public static void ElasticRollReturnsWithoutPositionPin(GameTestHelper h){
  angularPin(h,"hoverRoll",Direction.NORTH,new Vector3d(0,0,5),18);
 }
 @GameTest(template="combat",batch="hover_zero_angle",timeoutTicks=65)
 public static void OldElasticPinKeepsRigidRotation(GameTestHelper h){
  angularPin(h,"hoverYaw",Direction.NORTH,new Vector3d(0,5,0),0);
 }
 private static void angularPin(GameTestHelper h,String key,Direction face,Vector3d spin,int angle){
  var level=h.getLevel();
  var p=h.absolutePos(new BlockPos(3,40,3));
  level.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
  var body=SubLevelAssemblyHelper.assembleBlocks(level,p,List.of(p),
    new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX(),p.getY(),p.getZ()));
  var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
  var m=anchor(core);
  m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),face)));
  m.edit(key,1,"");
  m.edit("hoverMode",1,"");
  m.edit("hoverStrength",80,"");
  m.edit("hoverDamping",8,"");
  m.edit("hoverOffset",0,"");
  if(key.equals("hoverRoll")) for(var axis:List.of("hoverX","hoverY","hoverZ"))m.edit(axis,0,"");
  if(angle>0) h.assertTrue(m.edit("hoverAngle",angle,""),"Angle edit");
  core.tryActivate(TestActors.creative(level));
  core.modules().tick(core);
  h.assertTrue(active(core,m),"Missing anchor");
  var reference=new org.joml.Quaterniond(body.logicalPose().orientation()).invert();
  SubLevelPhysicsSystem.get(level).getPipeline().addLinearAndAngularVelocity(body,new Vector3d(),spin);
  double[] peak={0};
  for(int i=1;i<=32;i++){
   final int tick=i;
   h.runAfterDelay(i,()->{
    var q=new org.joml.Quaterniond(reference).mul(body.logicalPose().orientation()).normalize();
    double degrees=Math.toDegrees(2*Math.acos(Math.min(1,Math.abs(q.w))));
    peak[0]=Math.max(peak[0],degrees);
    if(tick==32){
     System.out.println("ANCHOR "+key+" limit="+angle+" peak="+peak[0]+" final="+degrees);
     h.assertTrue(peak[0]<=angle+1,"Exceeded rotation limit "+angle+" with "+peak[0]);
     h.assertTrue(angle==0 || peak[0]>angle*.4,"No elastic travel "+peak[0]);
     h.assertTrue(degrees<1,"No angular return "+degrees);
     core.forceDeath();
     core.modules().tick(core);
     h.assertTrue(!active(core,m),"Stale angular joint");
     h.succeed();
    }
   });
  }
 }

 @GameTest(template="combat",batch="hover_auto_yaw",timeoutTicks=50)
 public static void AutoFacingTurnsAroundOffsetPinWithoutTilting(GameTestHelper h) { auto(h,true); }
 @GameTest(template="combat",batch="hover_auto_pitch",timeoutTicks=50)
 public static void AutoFacingPitchesWithoutChangingHeading(GameTestHelper h) { auto(h,false); }
 private static void auto(GameTestHelper h,boolean yaw){
  var core=fixture(h);var trim=anchor(core);
  trim.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().north(),Direction.NORTH)));
  trim.edit("hoverYaw",yaw?0:1,"");trim.edit("hoverPitch",yaw?1:0,"");trim.edit("hoverRoll",1,"");
  var m=core.modules().add("auto_facing");m.anchors(trim.anchors());
  m.edit("target",1,"");m.edit("facingVertical",1,"");m.edit("facingSpeed",90,"");
  var pin=trim.anchors().getFirst().world(core,false);
  var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());cow.setNoAi(true);cow.setNoGravity(true);
  cow.setPos(pin.add(6,6,-6));h.getLevel().addFreshEntity(cow);
  core.tryActivate(TestActors.creative(h.getLevel()));
  h.runAfterDelay(16,()->{
   var mark=trim.anchors().getFirst();
   var front=new org.joml.Quaterniond(mark.body(core).logicalPose().orientation()).transform(new Vector3d(0,0,-1));
   cow.discard();
   h.assertTrue(yaw ? front.x>.45&&Math.abs(front.y)<.02 : front.y>.35&&Math.abs(front.x)<.02,
            "Auto facing ignored free/locked axis "+yaw+": "+front);
   h.assertTrue(mark.world(core,false).distanceTo(pin)<.12,"Off-center pin moved");
   core.forceDeath();core.modules().tick(core);h.assertTrue(!active(core,trim),"Anchor not released");h.succeed();
  });
 }
 @GameTest(template="combat",batch="hover_physics_roll",timeoutTicks=45)
 public static void EastFacingNoseAllowsRollOnly(GameTestHelper h) { impulse(h,true); }
 @GameTest(template="combat",batch="hover_physics_pitch",timeoutTicks=45)
 public static void EastFacingNoseAllowsPitchOnly(GameTestHelper h) { impulse(h,false); }
 private static void impulse(GameTestHelper h,boolean roll) {
  var c=fixture(h,true);var m=anchor(c);
  m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.EAST)));
  m.edit("hoverYaw",1,"");m.edit("hoverPitch",roll?1:0,"");m.edit("hoverRoll",roll?0:1,"");
  var a=m.anchors().getFirst();var body=(ServerSubLevel)a.body(c);
  var pipeline=SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
  var start=a.world(c,false);c.modules().tick(c);
  pipeline.addLinearAndAngularVelocity(body,new Vector3d(),new Vector3d(3,3,3));
  h.runAfterDelay(7,()->{
   var q=new org.joml.Quaterniond(body.logicalPose().orientation());
   h.assertTrue(Math.abs(q.y)<.03 && (roll ? Math.abs(q.x)>.1&&Math.abs(q.z)<.03 : Math.abs(q.z)>.1&&Math.abs(q.x)<.03),
          "Wrong physical rotation for east-facing roll="+roll+": "+q);
   h.assertTrue(start.distanceTo(a.world(c,false))<.12,"Pin drifted");
   m.edit("hoverRotation",1,"");c.modules().tick(c);
   h.runAfterDelay(5,()->{
    h.assertTrue(Math.abs(q.dot(body.logicalPose().orientation()))>.99,"New lock snapped to old posture");
    m.edit("enabled",0,"");c.modules().tick(c);pipeline.resetVelocity(body);
    pipeline.addLinearAndAngularVelocity(body,new Vector3d(),new Vector3d(0,3,0));
    h.runAfterDelay(6,()->{h.assertTrue(body.latestAngularVelocity.length()>.4&&!active(c,m),"Rotation constraint leaked");h.succeed();});
   });
  });
 }
 @GameTest(template="combat",batch="hover_gyro_pin",timeoutTicks=50)
 public static void FreePinAndGyroscopeShareOffCentrePivot(GameTestHelper h){combined(h,0);}
 @GameTest(template="combat",batch="hover_gyro_height",timeoutTicks=50)
 public static void HeightOnlyPinAndGyroscopeKeepHeight(GameTestHelper h){combined(h,1);}
 @GameTest(template="combat",batch="hover_gyro_elastic",timeoutTicks=50)
 public static void ElasticPinAndGyroscopeCanRecoverTogether(GameTestHelper h){combined(h,2);}
 @GameTest(template="combat",batch="hover_gyro_control",timeoutTicks=50)
 public static void ControlCoreAlsoSharesHoverAndGyroscope(GameTestHelper h){combined(h,3);}
 private static void combined(GameTestHelper h,int mode){
  var c=fixture(h,mode==3);var m=anchor(c);m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos().north(),Direction.DOWN)));
  if(mode==1){m.edit("hoverX",0,"");m.edit("hoverZ",0,"");}
  if(mode==2){m.edit("hoverMode",1,"");m.edit("hoverOffset",.3,"");m.edit("hoverStrength",80,"");m.edit("hoverDamping",8,"");}
  var gyro=c.modules().add("gyroscope");gyro.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.DOWN)));gyro.gyroDown(new net.minecraft.world.phys.Vec3(1,0,0));gyro.edit("gyroTilt",10,"");gyro.edit("gyroSpeed",180,"");gyro.edit("gyroCollision",0,"");
  c.tryActivate(TestActors.creative(h.getLevel()));var pin=m.anchors().getFirst().world(c,false);c.modules().tick(c);
  h.assertTrue(active(c,m)&&gyroState(c,gyro).equals("recovering"),"Free anchor still blocks gyroscope: "+gyroState(c,gyro));
  h.runAfterDelay(18,()->{
   var now=m.anchors().getFirst().world(c,false);double tilt=ModuleGyroscope.tilt(ModuleGyroscope.down(c,gyro));
   h.assertTrue(tilt<12,"Combined controllers failed to recover tilt: "+tilt+" state="+gyroState(c,gyro));
   h.assertTrue(mode==1?Math.abs(now.y-pin.y)<.2:now.distanceTo(pin)<(mode==2?.6:.2),"Gyroscope displaced pinned mark: "+now.subtract(pin));
   h.assertTrue(active(c,m),"Gyroscope released the anchor");c.forceDeath();c.modules().tick(c);h.succeed();
  });
 }
 private static String gyroState(HeartBlockEntity c,VirtualModule m){return c.modules().snapshot(c,true).getList("Modules",10).getCompound(c.modules().all().indexOf(m)).getString("GyroState");}
 @GameTest(template="combat",batch="hover_gyro_lock",timeoutTicks=50)
 public static void RotationLockOwnsPostureUntilUnlocked(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);m.edit("hoverRotation",1,"");var gyro=c.modules().add("gyroscope");gyro.anchors(m.anchors());gyro.gyroDown(new net.minecraft.world.phys.Vec3(1,0,0));gyro.edit("gyroSpeed",180,"");gyro.edit("gyroCollision",0,"");c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);
  h.assertTrue(gyroState(c,gyro).equals("busy"),"Locked rotation did not own posture");
  h.runAfterDelay(2,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,gyro))>85,"Gyroscope fought rotation lock");m.edit("hoverRotation",0,"");c.modules().tick(c);});
  h.runAfterDelay(4,()->h.assertTrue(gyroState(c,gyro).equals("recovering"),"Unlock did not resume gyro on the next tick: "+gyroState(c,gyro)));
  h.runAfterDelay(20,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,gyro))<12,"Unlocked gyro failed recovery");c.forceDeath();c.modules().tick(c);h.succeed();});
 }
 private static HeartBlockEntity fixture(GameTestHelper h){return fixture(h,false);}
 private static HeartBlockEntity fixture(GameTestHelper h,boolean control){var l=h.getLevel();var p=h.absolutePos(new BlockPos(3,40,3));l.setBlockAndUpdate(p,(control?SableLife.REDSTONE_CORE.get():SableLife.HEART.get()).defaultBlockState());l.setBlockAndUpdate(p.north(),Blocks.IRON_BLOCK.defaultBlockState());var b=SubLevelAssemblyHelper.assembleBlocks(l,p,List.of(p,p.north()),new BoundingBox3i(p.getX(),p.getY(),p.getZ()-1,p.getX(),p.getY(),p.getZ()));return (HeartBlockEntity)l.getBlockEntity(b.getPlot().getCenterBlock());}
 private static VirtualModule anchor(HeartBlockEntity c){var m=c.modules().add("hover_anchor");m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.NORTH)));return m;}
 private static boolean active(HeartBlockEntity c,VirtualModule m){return c.modules().snapshot(c,true).getList("Modules",10).getCompound(c.modules().all().indexOf(m)).getBoolean("HoverActive");}
 @GameTest(template="combat",batch="hover_native",timeoutTicks=70)
 public static void PinKeepsBlockCentreButAllowsRotationAndReleasesGravity(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);var pivot=m.anchors().getFirst().world(c,false);var body=(ServerSubLevel)m.anchors().getFirst().body(c);var orientation=new org.joml.Quaterniond(body.logicalPose().orientation());c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);
  h.assertTrue(active(c,m),"Native pin not created");SubLevelPhysicsSystem.get(h.getLevel()).getPipeline().addLinearAndAngularVelocity(body,new Vector3d(1,0,0),new Vector3d(0,0,1));
  h.runAfterDelay(18,()->{h.assertTrue(pivot.distanceTo(m.anchors().getFirst().world(c,false))<.2,"Pinned block drifted");h.assertTrue(Math.abs(orientation.dot(body.logicalPose().orientation()))<.999,"Angular axes locked");m.edit("enabled",0,"");c.modules().tick(c);h.assertTrue(!active(c,m),"Disabled pin retained");});
  h.runAfterDelay(32,()->{var now=m.anchors().getFirst().world(c,false);h.assertTrue(now.y<pivot.y-.3,"Released pin did not fall");m.edit("enabled",1,"");c.modules().tick(c);var fresh=m.anchors().getFirst().world(c,false);h.runAfterDelay(8,()->{h.assertTrue(fresh.distanceTo(m.anchors().getFirst().world(c,false))<.25,"Reactivation reused old world anchor");c.forceDeath();c.modules().tick(c);h.assertTrue(!active(c,m),"Death retained pin");h.succeed();});});
 }
 @GameTest(template="combat",batch="hover_lifecycle",timeoutTicks=30)
 public static void MasterClearReloadAndDeletedMarksReleaseNativeJoint(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);h.assertTrue(active(c,m),"No initial pin");c.wireless().master(false);c.modules().tick(c);h.assertTrue(!active(c,m),"Master off retained joint");c.wireless().master(true);c.modules().tick(c);h.assertTrue(active(c,m),"Master on did not repin");var saved=c.modules().save();c.modules().load(saved);var loaded=c.modules().find(m.id());h.assertTrue(!active(c,loaded)&&loaded.anchors().size()==1,"Reload saved runtime world joint or lost mark");c.modules().tick(c);h.assertTrue(active(c,loaded),"Reload failed to pin current position");loaded.clearMarks();c.modules().tick(c);h.assertTrue(!active(c,loaded),"Lost mark kept pin");c.modules().clearRuntime();h.succeed();
 }
 @GameTest(template="combat",batch="hover_ownership",timeoutTicks=35)
 public static void FirstAnchorOwnsTranslationAndUnloadClearsIt(GameTestHelper h){
  var c=fixture(h);var first=anchor(c);first.edit("hoverRotation",1,"");var second=anchor(c);second.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos().north(),Direction.DOWN)));
  var linear=c.modules().add("linear_movement");linear.anchors(first.anchors());linear.edit("chargeTime",0,"");var gyro=c.modules().add("gyroscope");gyro.anchors(first.anchors());gyro.gyroDown(new net.minecraft.world.phys.Vec3(1,0,0));
  c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);h.assertTrue(active(c,first)&&!active(c,second),"More than one anchor claimed the body");var rows=c.modules().snapshot(c,true).getList("Modules",10);h.assertTrue(rows.getCompound(2).getString("MovementPhase").equals("idle")&&rows.getCompound(3).getString("GyroState").equals("busy"),"Pose controller fought world joint");
  first.edit("enabled",0,"");c.modules().tick(c);h.assertTrue(active(c,second)&&!active(c,first),"Next pin did not take over");c.onChunkUnloaded();h.assertTrue(!active(c,second),"Unloading retained native handle");h.succeed();
 }
 @GameTest(template="combat",batch="hover_world_y",timeoutTicks=55)
 public static void HeightOnlyKeepsWorldHeightWhileMovingHorizontallyAndTurning(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);m.edit("hoverX",0,"");m.edit("hoverZ",0,"");var a=m.anchors().getFirst();var p=a.world(c,false);var body=(ServerSubLevel)a.body(c);c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);SubLevelPhysicsSystem.get(h.getLevel()).getPipeline().addLinearAndAngularVelocity(body,new Vector3d(2,0,0),new Vector3d(0,0,2));
  h.runAfterDelay(20,()->{var now=a.world(c,false);h.assertTrue(Math.abs(now.y-p.y)<.2,"Y-only constraint rotated out of world vertical");h.assertTrue(Math.abs(now.x-p.x)>.3,"Y-only constraint blocked horizontal travel");c.forceDeath();c.modules().tick(c);h.succeed();});
 }
 @GameTest(template="combat",batch="hover_full_lock",timeoutTicks=55)
 public static void FullLockHoldsActivationPostureAndXZOnlyAllowsFalling(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);m.edit("hoverRotation",1,"");var a=m.anchors().getFirst();var p=a.world(c,false);var body=(ServerSubLevel)a.body(c);var physics=SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();physics.teleport(body,new Vector3d(body.logicalPose().position()),new org.joml.Quaterniond().rotateZ(.4));
  h.runAfterDelay(2,()->{var q=new org.joml.Quaterniond(body.logicalPose().orientation());c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);var pin=a.world(c,false);physics.addLinearAndAngularVelocity(body,new Vector3d(2,1,1),new Vector3d(2,1,3));h.runAfterDelay(15,()->{h.assertTrue(pin.distanceTo(a.world(c,false))<.2&&Math.abs(q.dot(body.logicalPose().orientation()))>.999,"Full lock changed activation position/posture");m.edit("enabled",0,"");c.modules().tick(c);m.edit("hoverRotation",0,"");m.edit("hoverY",0,"");m.edit("enabled",1,"");c.modules().tick(c);var start=a.world(c,false);h.runAfterDelay(12,()->{var now=a.world(c,false);h.assertTrue(now.y<start.y-.2&&Math.abs(now.x-start.x)<.2&&Math.abs(now.z-start.z)<.2,"XZ-only did not allow vertical fall");c.forceDeath();c.modules().tick(c);h.succeed();});});});
 }
 @GameTest(template="combat",batch="hover_elastic",timeoutTicks=100)
 public static void ElasticAxisMovesWithinLimitAndReturnsThenAllOffReleases(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);m.edit("hoverX",0,"");m.edit("hoverY",0,"");m.edit("hoverMode",1,"");m.edit("hoverStrength",80,"");m.edit("hoverDamping",8,"");m.edit("hoverOffset",.6,"");var a=m.anchors().getFirst();var body=(ServerSubLevel)a.body(c);var start=a.world(c,false);c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);SubLevelPhysicsSystem.get(h.getLevel()).getPipeline().addLinearAndAngularVelocity(body,new Vector3d(0,0,5),new Vector3d());
  h.runAfterDelay(3,()->{double offset=Math.abs(a.world(c,false).z-start.z);h.assertTrue(offset>.02&&offset<.8,"Elastic axis was hard locked or exceeded limit: "+offset);});
  h.runAfterDelay(25,()->{double offset=Math.abs(a.world(c,false).z-start.z);h.assertTrue(offset<.15,"Elastic axis did not return: "+offset);m.edit("hoverZ",0,"");m.edit("hoverDamping",0,"");c.modules().tick(c);h.assertTrue(!active(c,m),"All Off retained joint");var saved=VirtualModule.load(m.save());h.assertTrue(saved.value("hoverMode")==1&&saved.value("hoverStrength")==80&&saved.value("hoverOffset")==.6&&!saved.anchors().isEmpty(),"Anchor settings not saved");c.forceDeath();h.succeed();});
 }

 @GameTest(template="combat",batch="hover_damping",timeoutTicks=60)
 public static void DampingReducesFreeAngularVelocityWithoutLockingRotation(GameTestHelper h){
  var c=fixture(h);var m=anchor(c);var a=m.anchors().getFirst();var body=(ServerSubLevel)a.body(c);var physics=SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();c.tryActivate(TestActors.creative(h.getLevel()));c.modules().tick(c);physics.addLinearAndAngularVelocity(body,new Vector3d(),new Vector3d(0,2,0));
  h.runAfterDelay(8,()->{double free=body.latestAngularVelocity.length();h.assertTrue(free>.5,"Undamped pin suppressed spin");m.edit("hoverDamping",30,"");c.modules().tick(c);physics.resetVelocity(body);physics.addLinearAndAngularVelocity(body,new Vector3d(),new Vector3d(0,2,0));h.runAfterDelay(8,()->{h.assertTrue(body.latestAngularVelocity.length()<free*.5,"Damping failed to reduce spin");c.forceDeath();c.modules().tick(c);h.succeed();});});
 }

}
