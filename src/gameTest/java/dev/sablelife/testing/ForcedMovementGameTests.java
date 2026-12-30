package dev.sablelife.testing;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.*;
@GameTestHolder("sablelife_control_tests") @PrefixGameTestTemplate(false)
public final class ForcedMovementGameTests {
 private static HeartBlockEntity fixture(GameTestHelper h){return fixture(h,12);}
 private static HeartBlockEntity fixture(GameTestHelper h,int height){var l=h.getLevel();var p=h.absolutePos(new BlockPos(3,height,3));l.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());l.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());var b=SubLevelAssemblyHelper.assembleBlocks(l,p,List.of(p,p.east()),new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY(),p.getZ()));return (HeartBlockEntity)l.getBlockEntity(b.getPlot().getCenterBlock());}
 private static VirtualModule move(HeartBlockEntity c){var m=c.modules().add("linear_movement");m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.NORTH)));m.edit("trigger",0,"");m.edit("chargeTime",0,"");m.edit("moveDistance",6,"");m.edit("interval",1000,"");c.tryActivate(TestActors.creative((net.minecraft.server.level.ServerLevel)c.getLevel()));return m;}
 private static void wall(GameTestHelper h,Vec3 origin){var p=BlockPos.containing(origin.add(0,0,-2));for(int x=-2;x<=3;x++)for(int y=-4;y<=4;y++)h.getLevel().setBlockAndUpdate(p.offset(x,y,0),Blocks.STONE.defaultBlockState());}
 private static String phase(HeartBlockEntity c){return c.modules().snapshot(c,true).getList("Modules",10).getCompound(0).getString("MovementPhase");}
 @GameTest(template="combat",batch="force_teleport",timeoutTicks=25) public static void DefaultTeleportStopsAtWallButForcedTeleportCrossesWithoutBreakingIt(GameTestHelper h){
  var c=fixture(h);var m=move(c);var origin=ModuleArena.corePosition(c);wall(h,origin);c.modules().tick(c);h.assertTrue(phase(c).equals("blocked")&&m.value("moveForce")==0,"Default teleport stopped respecting the wall");m.edit("moveForce",1,"");c.modules().clearRuntime();c.modules().tick(c);h.assertTrue(phase(c).equals("arrived"),"Force teleport did not bypass path obstruction");h.runAfterDelay(4,()->{var end=ModuleArena.corePosition(c);h.assertTrue(Math.abs(end.z-origin.z+6)<.15,"Forced body did not reach the far side");h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(origin.add(0,0,-2))).is(Blocks.STONE),"Force teleport destroyed terrain");h.succeed();});
 }
 @GameTest(template="combat",batch="force_travel",timeoutTicks=40) public static void ForcedTravelKeepsPlannedProgressDespiteWallContact(GameTestHelper h){
  var c=fixture(h);var m=move(c);m.edit("linearMode",1,"");m.edit("travelSpeed",10,"");m.edit("moveForce",1,"");var origin=ModuleArena.corePosition(c);wall(h,origin);c.modules().tick(c);
  for(int i=1;i<=14;i++)h.runAfterDelay(i,()->c.modules().tick(c));h.runAfterDelay(16,()->{var end=ModuleArena.corePosition(c);h.assertTrue(phase(c).equals("arrived")&&Math.abs(end.z-origin.z+6)<.2,"Forced Travel stalled or lost planned progress: "+phase(c)+" / "+(end.z-origin.z));h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(origin.add(0,0,-2))).is(Blocks.STONE),"Force Travel destroyed terrain");h.succeed();});
 }
 @GameTest(template="combat",batch="force_geometry") public static void PlannedDestinationIgnoresPushbackButPreservesWorldBoundsAndSavedDefaults(GameTestHelper h){
  var c=fixture(h);var m=move(c);var start=LinearMovementGeometry.capture(c);var displaced=start.stream().map(b->new LinearMovementGeometry.Body(b.body(),new org.joml.Vector3d(b.position()).add(0,0,10),b.rotation(),b.box().move(0,0,10))).toList();var planned=LinearMovementGeometry.forcedDestination(start,displaced,new Vec3(0,0,-2));h.assertTrue(Math.abs(planned.getFirst().position().z-start.getFirst().position().z+2)<1e-6,"Pushback changed the next planned translation");h.assertTrue(!LinearMovementGeometry.loadedDestination(h.getLevel(),LinearMovementGeometry.forcedDestination(start,start,new Vec3(100000000,0,0))),"Force mode bypassed world border");m.edit("moveForce",1,"");var tag=m.save();h.assertTrue(VirtualModule.load(tag).value("moveForce")==1,"Force flag did not persist");tag.getCompound("Settings").remove("moveForce");h.assertTrue(VirtualModule.load(tag).value("moveForce")==0,"Legacy module unexpectedly forced movement");h.succeed();
 }

 private static void signal(GameTestHelper h,HeartBlockEntity c,int trigger,int strength){
  if(trigger==1){
   var plate=Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState().setValue(
       net.minecraft.world.level.block.WeightedPressurePlateBlock.POWER,strength);
   h.getLevel().setBlock(c.getBlockPos().above(),plate,2);
  }else c.wireless().programOutputs("travel_test",strength==0?Map.of():Map.of(0,strength));
 }

 private static void scaledTravel(GameTestHelper h,int trigger,boolean forced,boolean scaled){
  // Keep the measured path clear of the surrounding GameTest structures.
  var c=fixture(h,80);
  var m=move(c);
  int channel=c.wireless().add();
  c.wireless().channel(channel).set(0,1);
  c.wireless().channel(channel).set(6,3);
  m.edit("linearMode",1,"");
  m.edit("moveDistance",32,"");
  m.edit("travelSpeed",15,"");
  m.edit("moveForce",forced?1:0,"");
  m.edit("trigger",trigger,"");
  if(trigger==2)m.edit("channel",channel+1,"");
  if(scaled)h.assertTrue(m.edit("scaleTravelSpeed",1,""),"Cannot enable scaling");
  c.modules().changed();
  signal(h,c,trigger,1);
  var origin=ModuleArena.corePosition(c);
  c.modules().tick(c);
  int[] levels={1,8,15,0};
  double[] last={origin.z};
  for(int i=0;i<levels.length;i++){
   int stage=i;
   h.runAfterDelay(5*(stage+1),()->{
    double z=ModuleArena.corePosition(c).z;
    double expected=levels[stage]==0?0:(scaled?levels[stage]:15)*5/20.0;
    h.assertTrue(Math.abs(last[0]-z-expected)<.075,"Input "+trigger+" level "+levels[stage]+" moved "+(last[0]-z)+" expected "+expected+" phase "+phase(c));
    last[0]=z;
    if(stage+1==levels.length){h.succeed();return;}
    signal(h,c,trigger,levels[stage+1]);
    c.modules().tick(c);
   });
  }
 }
 @GameTest(template="combat",batch="travel_anchor_scale",timeoutTicks=40)
 public static void anchorSpeedChangesDuringTravel(GameTestHelper h){scaledTravel(h,1,false,true);}
 @GameTest(template="combat",batch="travel_channel_scale",timeoutTicks=40)
 public static void channelSpeedChangesDuringForcedTravel(GameTestHelper h){scaledTravel(h,2,true,true);}
 @GameTest(template="combat",batch="travel_fixed_speed",timeoutTicks=40)
 public static void defaultTravelIgnoresSignalStrength(GameTestHelper h){scaledTravel(h,2,false,false);}
 @GameTest(template="combat",batch="travel_low_strength",timeoutTicks=165)
 public static void lowInputDoesNotExpireStepTravel(GameTestHelper h){
  var c=fixture(h,80);
  var m=move(c);
  m.edit("linearMode",1,"");
  m.edit("travelSpeed",15,"");
  m.edit("moveDistance",7,"");
  m.edit("moveStep",1,"");
  m.edit("scaleTravelSpeed",1,"");
  m.edit("trigger",1,"");
  signal(h,c,1,1);
  c.modules().changed();
  double start=ModuleArena.corePosition(c).z;
  c.modules().tick(c);
  for(int i=1;i<=145;i++)h.runAfterDelay(i,()->c.modules().tick(c));
  h.runAfterDelay(146,()->{
   double distance=start-ModuleArena.corePosition(c).z;
   h.assertTrue(phase(c).equals("arrived") && Math.abs(distance-7)<.08,"Slow travel "+phase(c)+" at "+distance);
   h.succeed();
  });
 }
 @GameTest(template="combat",batch="travel_settings")
 public static void travelSpeedSettings(GameTestHelper h){
  var m=new VirtualModule("linear_movement");
  String key="scaleTravelSpeed";
  h.assertTrue(!ModuleLinearMovement.visible(m,key) && m.value(key)==0,"Teleport shows scaling");
  m.edit("linearMode",1,"");
  m.edit("travelSpeed",12,"");
  m.edit("moveForce",1,"");
  m.edit(key,1,"");
  var tag=m.save();
  h.assertTrue(ModuleLinearMovement.visible(m,key) && VirtualModule.load(tag).value(key)==1 && ModulePreset.create(tag).value(key)==1,"Scale setting lost");
  tag.getCompound("Settings").remove(key);
  var old=VirtualModule.load(VirtualModule.load(tag).save());
  h.assertTrue(old.value(key)==0 && old.value("travelSpeed")==12 && old.value("moveForce")==1,"Legacy travel changed");
  h.succeed();
 }
}
