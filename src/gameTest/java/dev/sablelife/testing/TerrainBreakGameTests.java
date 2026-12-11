package dev.sablelife.testing;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;
import java.util.*;
@GameTestHolder("sablelife_terrain_tests") @PrefixGameTestTemplate(false)
public final class TerrainBreakGameTests {
 private record Fixture(HeartBlockEntity core,BlockPos world){List<LinearMovementGeometry.Body> bodies(){return LinearMovementGeometry.capture(core);}}
 private static Fixture fixture(GameTestHelper h,boolean hollow){var level=h.getLevel();var p=h.absolutePos(new BlockPos(4,8,4));level.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());var blocks=new ArrayList<BlockPos>();blocks.add(p);if(hollow){level.setBlockAndUpdate(p.east(4),Blocks.IRON_BLOCK.defaultBlockState());blocks.add(p.east(4));}var b=SubLevelAssemblyHelper.assembleBlocks(level,p,blocks,new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+(hollow?4:0),p.getY(),p.getZ()));var core=(HeartBlockEntity)level.getBlockEntity(b.getPlot().getCenterBlock());for(var f:BlockPos.betweenClosed(p.offset(-2,-1,-2),p.offset(7,-1,2)))level.setBlockAndUpdate(f,Blocks.STONE.defaultBlockState());core.tryActivate(TestActors.creative(level));core.terrainSettings().edit("crushEnabled",1,"");return new Fixture(core,p);}
 @GameTest(template="combat",batch="terrain_defaults") public static void SettingsDefaultsValidationPersistenceAndTags(GameTestHelper h){
  var s=new TerrainBreakSettings();h.assertTrue(!s.enabled()&&s.floor()&&s.debris()&&!s.drops()&&s.delay()==0,"Unsafe terrain defaults");h.assertTrue(!s.edit("crushDelay",Double.NaN,"")&&!s.edit("crushDelay",-1,"")&&!s.edit("crushEnabled",2,"")&&!s.edit("crushProtectAdd",0,"missing:block"),"Malformed configuration accepted");
  h.assertTrue(s.edit("crushProtectAdd",0,"minecraft:stone")&&s.edit("crushProtectAdd",0,"#minecraft:planks")&&s.protects(Blocks.STONE.defaultBlockState())&&s.protects(Blocks.OAK_PLANKS.defaultBlockState()),"Block/tag protections failed");s.edit("crushDelay",.35,"");s.edit("crushEnabled",1,"");var restored=new TerrainBreakSettings();restored.load(s.save());h.assertTrue(restored.enabled()&&restored.delay()==7&&restored.entries().size()==2&&restored.protects(Blocks.OAK_PLANKS.defaultBlockState()),"Protection settings lost on reload");h.assertTrue(!s.edit("crushProtectRemove",0,"#minecraft:planks")&&s.entries().size()==2,"Stale removal deleted another protection");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_front") public static void InstantContactBreaksFrontWallButKeepsFloor(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(h.getLevel().getBlockState(wall).isAir(),"Front wall did not break instantly");h.assertTrue(h.getLevel().getBlockState(f.world.below()).is(Blocks.STONE),"Support floor was destroyed");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_landing")
 public static void DescendingFootKeepsFloorDuringDiagonalWallImpact(GameTestHelper h){
  var f=fixture(h,false);
  var level=h.getLevel();
  var floor=f.world.below();
  var wall=f.world.east();
  level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
  h.assertTrue(LinearMovementGeometry.move(level,f.bodies(),new Vec3(-.35,.25,0)),"Could not position airborne test body");
  var step=new Vec3(.75,-.4,0);
  f.core.terrainBreaker().advance(f.core,f.bodies(),step);
  h.assertTrue(level.getBlockState(floor).is(Blocks.STONE),"Anticipated landing erased the support below the foot");
  h.assertTrue(level.getBlockState(wall).isAir(),"A side collision was misclassified as a landing");
  f.core.terrainSettings().edit("crushFloor",0,"");
  f.core.terrainBreaker().advance(f.core,f.bodies(),step);
  h.assertTrue(level.getBlockState(floor).isAir(),"Disabling floor protection still prevented landing break");
  h.succeed();
 }
 @GameTest(template="combat",batch="terrain_landing")
 public static void DescendingFootKeepsLowerSlab(GameTestHelper h){
  var f=fixture(h,false);
  var level=h.getLevel();
  var floor=f.world.below();
  level.setBlockAndUpdate(floor,Blocks.STONE_SLAB.defaultBlockState());
  h.assertTrue(LinearMovementGeometry.move(level,f.bodies(),new Vec3(0,.2,0)),"Could not position airborne test body");
  f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(0,-.85,0));
  h.assertTrue(level.getBlockState(floor).is(Blocks.STONE_SLAB),"Anticipated landing ignored the slab's collision height");
  h.succeed();
 }
 @GameTest(template="combat",batch="terrain_landing")
 public static void HorizontalSweepKeepsTheNextFloorBlock(GameTestHelper h){
  var f=fixture(h,false);
  var level=h.getLevel();
  var floor=f.world.east().below();
  f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.4,0,0));
  h.assertTrue(level.getBlockState(floor).is(Blocks.STONE),"Flat floor beyond the current footprint was erased");
  h.succeed();
 }
 @GameTest(template="combat",batch="terrain_landing")
 public static void ScaledRotatedFootKeepsNarrowSupport(GameTestHelper h){
  var f=fixture(h,false);
  var level=h.getLevel();
  var floor=f.world.below();
  var chain=Blocks.CHAIN.defaultBlockState();
  level.setBlockAndUpdate(floor,chain);
  var shape=chain.getCollisionShape(level,floor).bounds();
  h.assertTrue(shape.getXsize()<.25,"Test support must be narrower than an unscaled voxel");

  var body=f.bodies().getFirst().body();
  var pose=body.logicalPose();
  pose.scale().set(.125,.25,.125);
  pose.orientation().rotationY(Math.PI/4);
  var center=pose.transformPosition(f.core.getBlockPos().getCenter());
  var planted=floor.getCenter().add(0,shape.maxY-.5+.125,0);
  pose.position().add(planted.x-center.x,planted.y-center.y,planted.z-center.z);
  f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);
  h.assertTrue(level.getBlockState(floor).is(Blocks.CHAIN),"The reduced rotating foot erased its supporting chain");

  f.core.terrainSettings().edit("crushFloor",0,"");
  f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);
  h.assertTrue(level.getBlockState(floor).isAir(),"Fixture did not make genuine scaled contact with the chain");
  h.succeed();
 }
 @GameTest(template="combat",batch="terrain_landing")
 public static void TiltedFootKeepsTerrainReachedFromAbove(GameTestHelper h){
  var f=fixture(h,false);
  var level=h.getLevel();
  var floor=f.world.below();
  var wall=f.world.east();
  level.setBlockAndUpdate(floor,Blocks.CHAIN.defaultBlockState());
  level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
  var body=f.bodies().getFirst().body();
  var pose=body.logicalPose();
  pose.position().add(0,.15,0);
  body.updateLastPose();
  pose.orientation().rotationZ(.65);
  var center=pose.transformPosition(f.core.getBlockPos().getCenter());
  var landed=f.world.getCenter().add(0,-.23,0);
  pose.position().add(landed.x-center.x,landed.y-center.y,landed.z-center.z);
  f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);
  h.assertTrue(level.getBlockState(floor).is(Blocks.CHAIN),"A just-landed tilted foot erased its support");
  h.assertTrue(level.getBlockState(wall).isAir(),"Past-pose support protected the separate side wall");
  body.updateLastPose();
  f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);
  h.assertTrue(level.getBlockState(floor).isAir(),"The static embedded pose did not exercise past-pose support");
  h.succeed();
 }
 @GameTest(template="combat",batch="terrain_hollow") public static void EmptySpaceInsideBodyBoundsIsNotAContact(GameTestHelper h){
  var f=fixture(h,true);var inside=f.world.east(2);h.getLevel().setBlockAndUpdate(inside,Blocks.STONE.defaultBlockState());f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);h.assertTrue(h.getLevel().getBlockState(inside).is(Blocks.STONE),"Whole body bounds erased an empty interior");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_protected") public static void ProtectedWallAndBedrockRemainPhysicalObstacles(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();f.core.terrainSettings().edit("crushProtectAdd",0,"minecraft:stone");h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());h.assertTrue(!f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0))&&h.getLevel().getBlockState(wall).is(Blocks.STONE),"Protected wall was destroyed or marked as pending break");h.getLevel().setBlockAndUpdate(wall,Blocks.BEDROCK.defaultBlockState());f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(h.getLevel().getBlockState(wall).is(Blocks.BEDROCK),"Unbreakable terrain was erased");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_disabled") public static void DisabledAndDormantCoreNeverBreakTerrain(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());f.core.terrainSettings().edit("crushEnabled",0,"");f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(h.getLevel().getBlockState(wall).is(Blocks.STONE),"Disabled setting still destroyed blocks");f.core.resetForCreative(TestActors.creative(h.getLevel()));f.core.terrainSettings().edit("crushEnabled",1,"");f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(h.getLevel().getBlockState(wall).is(Blocks.STONE),"Dormant core destroyed blocks");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_delay",timeoutTicks=30) public static void PositiveDelayWaitsForContactAndThenBreaks(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());f.core.terrainSettings().edit("crushDelay",.2,"");h.assertTrue(f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0))&&h.getLevel().getBlockState(wall).is(Blocks.STONE),"Delay did not hold the contact");h.runAfterDelay(7,()->{f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(h.getLevel().getBlockState(wall).isAir(),"Delayed contact never broke");h.succeed();});
 }
 @GameTest(template="combat",batch="terrain_floor_optout") public static void FloorProtectionCanBeDisabledExplicitly(GameTestHelper h){var f=fixture(h,false);f.core.terrainSettings().edit("crushFloor",0,"");f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);h.assertTrue(h.getLevel().getBlockState(f.world.below()).isAir(),"Disabling support protection had no effect");h.succeed();}
 @GameTest(template="combat",batch="terrain_step_priority") public static void DestructionPrecedesAssistStepAndProtectedWallsStillStep(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());var move=new VirtualModule("linear_movement");move.edit("linearMode",1,"");move.edit("moveGravity",1,"");move.edit("moveStep",1,"");move.edit("moveStepHeight",1,"");double before=f.bodies().getFirst().body().logicalPose().position().y();h.assertTrue(GravityTravel.drive(h.getLevel(),f.core,move,f.bodies(),new Vec3(1,0,0),4,new GravityTravel.Session()),"Gravity drive failed");h.assertTrue(h.getLevel().getBlockState(wall).isAir()&&Math.abs(f.bodies().getFirst().body().logicalPose().position().y()-before)<1e-6,"Step lifted body before crushing wall");
  h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());f.core.terrainSettings().edit("crushProtectAdd",0,"minecraft:stone");var session=new GravityTravel.Session();var step=GravityTravel.step(h.getLevel(),move,f.bodies(),new Vec3(1,0,0),4,session);h.assertTrue(step.lift()>0&&h.getLevel().getBlockState(wall).is(Blocks.STONE),"Protected wall could not use ordinary step assist");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_drops") public static void DropsAreOptionalAndDebrisPacketRoundTrips(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();var box=new AABB(wall).inflate(1);h.getLevel().setBlockAndUpdate(wall,Blocks.DIRT.defaultBlockState());f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,box).isEmpty(),"Drops disabled still spawned block items");
  f.core.terrainSettings().edit("crushDrops",1,"");h.getLevel().setBlockAndUpdate(wall,Blocks.DIRT.defaultBlockState());f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));h.assertTrue(!h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,box).isEmpty(),"Drops enabled spawned no item");var packet=new TerrainDebrisPacket(wall.getCenter(),new Vec3(.3,.1,0),net.minecraft.world.level.block.Block.getId(Blocks.DIRT.defaultBlockState()));var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());TerrainDebrisPacket.CODEC.encode(buffer,packet);h.assertTrue(TerrainDebrisPacket.CODEC.decode(buffer).equals(packet),"Debris direction/material packet changed");buffer.release();h.succeed();
 }
 @GameTest(template="combat",batch="terrain_core_menu") public static void SixthPageAndConfigurationCopyKeepTerrainSettings(GameTestHelper h){
  var f=fixture(h,false);var p=TestActors.creative(h.getLevel());p.setPos(ModuleArena.corePosition(f.core));var menu=new HeartSettingsMenu(4,p.getInventory(),f.core,5);h.assertTrue(menu.snapshot().getInt("InitialPage")==5&&menu.action(p,"viewPage",5,"")&&menu.action(p,"crushDelay",.25,"")&&menu.action(p,"crushProtectAdd",0,"minecraft:stone"),"Sixth page/core mutation unavailable");h.assertTrue(!menu.action(p,"crushEnabled",4,"")&&!menu.action(p,"crushProtectAdd",0,"bad block id"),"Core accepted malformed terrain settings");var copied=f.core.copyConfiguration();f.core.resetForCreative(p);h.assertTrue(f.core.pasteConfiguration(p,copied)&&f.core.terrainSettings().enabled()&&f.core.terrainSettings().delay()==5&&f.core.terrainSettings().protects(Blocks.STONE.defaultBlockState()),"Core copy lost terrain configuration");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_rotated") public static void RotatedBodyDoesNotEraseItsEmptyBoundingCorners(GameTestHelper h){
  var f=fixture(h,false);var body=f.bodies().getFirst();var physics=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(h.getLevel());physics.getPipeline().teleport(body.body(),body.position(),new org.joml.Quaterniond().rotationY(Math.PI/4));var corner=f.world.east().south();var front=f.world.east();h.getLevel().setBlockAndUpdate(corner,Blocks.DIRT.defaultBlockState());h.getLevel().setBlockAndUpdate(front,Blocks.STONE.defaultBlockState());f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);h.assertTrue(h.getLevel().getBlockState(corner).is(Blocks.DIRT)&&h.getLevel().getBlockState(front).isAir(),"Rotated OBB contact erased a bounding corner or missed its true face");h.succeed();
 }
 @GameTest(template="combat",batch="terrain_departure",timeoutTicks=30) public static void LeavingContactDoesNotDestroyTheOldWallLater(GameTestHelper h){
  var f=fixture(h,false);var wall=f.world.east();h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());f.core.terrainSettings().edit("crushDelay",.2,"");f.core.terrainBreaker().advance(f.core,f.bodies(),new Vec3(.2,0,0));LinearMovementGeometry.move(h.getLevel(),f.bodies(),new Vec3(-3,0,0));h.runAfterDelay(7,()->{f.core.terrainBreaker().advance(f.core,f.bodies(),Vec3.ZERO);h.assertTrue(h.getLevel().getBlockState(wall).is(Blocks.STONE),"A stale delayed contact destroyed a distant wall");h.succeed();});
 }
 @GameTest(template="combat",batch="terrain_tall_wall") public static void UpperBodyVoxelCornersAreNotMistakenForSupportingFloors(GameTestHelper h){
  var level=h.getLevel();var p=h.absolutePos(new BlockPos(4,8,4));var blocks=List.of(p,p.above(),p.above(2));for(var b:blocks)level.setBlockAndUpdate(b,b.equals(p)?SableLife.HEART.get().defaultBlockState():Blocks.IRON_BLOCK.defaultBlockState());var body=SubLevelAssemblyHelper.assembleBlocks(level,p,blocks,new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX(),p.getY()+2,p.getZ()));var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());core.tryActivate(TestActors.creative(level));core.terrainSettings().edit("crushEnabled",1,"");level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());for(int i=0;i<3;i++)level.setBlockAndUpdate(p.east().above(i),Blocks.STONE.defaultBlockState());core.terrainBreaker().advance(core,LinearMovementGeometry.capture(core),new Vec3(.2,0,0));for(int i=0;i<3;i++)h.assertTrue(level.getBlockState(p.east().above(i)).isAir(),"Upper side contact protected a wall block as floor");h.assertTrue(level.getBlockState(p.below()).is(Blocks.STONE),"Tall body lost its real floor");h.succeed();
 }

 @GameTest(template="combat",batch="terrain_floor_plane")
 public static void AShallowFootScrapePreservesContinuousFloorAndClearsTheWall(GameTestHelper h) {
  var f=fixture(h,false);
  var level=h.getLevel();
  var edge=f.world.below();
  var wall=f.world.east(2);
  for(var floor:List.of(edge,edge.east(),edge.north(),edge.east().north()))
   level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
  level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
  h.assertTrue(LinearMovementGeometry.move(level,f.bodies(),new Vec3(.8,-.42,0)),"Could not position scraping foot");
  var bodies=LinearMovementGeometry.capture(f.core);
  bodies.forEach(body->body.body().updateLastPose());
  f.core.terrainBreaker().advance(f.core,bodies,new Vec3(.35,0,0));
  h.assertTrue(level.getBlockState(edge).is(Blocks.STONE),"Shallow contact removed an exposed floor cell under the foot edge");
  h.assertTrue(level.getBlockState(wall).isAir(),"Floor continuity protected a raised wall in front");
  h.succeed();
 }
}
