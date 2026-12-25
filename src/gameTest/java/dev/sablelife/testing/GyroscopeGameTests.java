package dev.sablelife.testing;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.attack.ContactBox;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;
@GameTestHolder("sablelife_facing_tests") @PrefixGameTestTemplate(false)
public final class GyroscopeGameTests {
 @GameTest(template="combat",batch="axis_signal_split",timeoutTicks=40)
 public static void threeSignalAxesAndOrderedHandoff(GameTestHelper h) {
  var c=fixture(h,false);
  GameTestCoreTicks.whenReady(h, c, () -> checkSignalAxes(h, c));
 }

 private static void checkSignalAxes(GameTestHelper h, HeartBlockEntity c) {
  var yaw=direction(c,"turnLeft",false);
  var pitch=direction(c,"turnUp",false);
  var roll=direction(c,"turnClockwise",false);
  var loser=direction(c,"turnRight",false);
  c.tryActivate(TestActors.creative(h.getLevel()));
  c.wireless().programOutputs("axes",Map.of(0,15));
  h.runAfterDelay(4,()->{
   var r=pose(c,yaw);
   h.assertTrue(r.x>.01 && r.y>.01 && r.z<-.01,"Missing axis "+r);
   for(var m:List.of(yaw,pitch,roll))h.assertTrue(state(c,m).getString("TurnState").equals("turning"),"Missing owner");
   h.assertTrue(state(c,loser).getString("TurnState").equals("busy"),"Same-axis conflict");
   yaw.edit("enabled",0,"");
  });
  h.runAfterDelay(7,()->{
   h.assertTrue(state(c,loser).getString("TurnState").equals("turning"),"Yaw never released");
   h.succeed();
  });
 }

 private static Quaterniond pose(HeartBlockEntity c,VirtualModule m) {
  return new Quaterniond(m.anchors().getFirst().body(c).logicalPose().orientation());
 }

 private static VirtualModule direction(HeartBlockEntity c,String key,boolean recover) {
  if(c.modules().all().stream().noneMatch(m->m.type().equals("signal_turn"))) {
   int channel=c.wireless().add();
   c.wireless().channel(channel).set(0,1);
   c.wireless().channel(channel).set(6,3);
  }
  var m=c.modules().add("signal_turn");
  m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.NORTH)));
  m.edit(key+"Channel",1,"");
  m.edit("turnSpeed",60,"");
  m.edit("turnWithGyro",recover?1:0,"");
  return m;
 }

 @GameTest(template="combat",batch="axis_signal_recovery",timeoutTicks=40)
 public static void independentRecoveryPermissionPerSignal(GameTestHelper h) {
  var c=fixture(h,false);
  var gyro=gyro(c);
  h.assertTrue(ModuleGyroscope.calibrate(c,gyro),"Calibration failed");
  gyro.edit("gyroCollision",0,"");
  gyro.edit("gyroSpeed",40,"");
  gyro.edit("gyroTilt",5,"");
  var denied=direction(c,"turnRight",false);
  var yaw=direction(c,"turnLeft",true);
  var pitch=direction(c,"turnUp",true);
  c.tryActivate(TestActors.creative(h.getLevel()));
  orient(c,new Quaterniond().rotateZ(Math.toRadians(40)));
  c.wireless().programOutputs("axes",Map.of(0,15));
  h.runAfterDelay(6,()->{
   var r=pose(c,gyro);
   h.assertTrue(state(c,gyro).getString("GyroState").equals("recovering")
       && state(c,denied).getString("TurnState").equals("busy")
       && state(c,yaw).getString("TurnState").equals("turning")
       && state(c,pitch).getString("TurnState").equals("turning")
       && r.x>.01 && r.y>.01 && r.z<.33,"Recovery did not combine independent axes "+r);
   h.succeed();
  });
 }

 @GameTest(template="combat",batch="axis_follow_split",timeoutTicks=40)
 public static void followYawSharesAutoPitch(GameTestHelper h) {splitTracking(h,false,false);}
 @GameTest(template="combat",batch="axis_follow_gyro",timeoutTicks=40)
 public static void rollRecoverySharesFollowAndAuto(GameTestHelper h) {splitTracking(h,true,false);}
 @GameTest(template="combat",batch="axis_manual_auto",timeoutTicks=40)
 public static void manualYawSharesAutoPitch(GameTestHelper h) {splitTracking(h,false,true);}

 private static void splitTracking(GameTestHelper h,boolean recover,boolean manual) {
  var c=fixture(h,false);
  var gyro=gyro(c);
  h.assertTrue(ModuleGyroscope.calibrate(c,gyro),"Calibration failed");
  gyro.edit("gyroPitch",0,"");
  gyro.edit("gyroSpeed",30,"");
  gyro.edit("gyroTilt",5,"");
  gyro.edit("gyroCollision",0,"");
  gyro.edit("enabled",recover?1:0,"");
  var yaw=manual ? direction(c,"turnRight",false) : c.modules().add("relative_follow");
  if (!manual) {
   yaw.anchors(gyro.anchors());
   yaw.edit("followMode",1,"");
   yaw.edit("target",1,"");
   yaw.edit("facingVertical",0,"");
   yaw.edit("facingSpeed",90,"");
  }
  var auto=c.modules().add("auto_facing");
  auto.anchors(gyro.anchors());
  auto.edit("target",1,"");
  auto.edit("facingVertical",1,"");
  auto.edit("lineOfSight",0,"");
  auto.edit("facingSpeed",90,"");
  var target=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());
  target.setNoAi(true);target.setNoGravity(true);
  target.setPos(gyro.anchors().getFirst().world(c,false).add(-5,4,-3));
  target.setYRot(-90);
  h.getLevel().addFreshEntity(target);
  c.tryActivate(TestActors.creative(h.getLevel()));
  if(recover)orient(c,new Quaterniond().rotateZ(Math.toRadians(30)));
  if(manual)c.wireless().programOutputs("axes",Map.of(0,15));
  h.runAfterDelay(7,()->{
   var front=ContactBox.rotate(pose(c,gyro),new Vec3(0,0,-1));
   target.discard();
   h.assertTrue(front.x>.07 && front.y>.07 && state(c,auto).getString("FacingState").equals("tracking")
        && (!recover || state(c,gyro).getString("GyroState").equals("recovering")),"Unexpected shared facing "+front+" "+state(c,auto).getString("FacingState"));
   h.succeed();
  });
 }

 private static HeartBlockEntity fixture(GameTestHelper h,boolean control){var l=h.getLevel();var p=h.absolutePos(new BlockPos(3,40,3));l.setBlockAndUpdate(p,(control?SableLife.REDSTONE_CORE.get():SableLife.HEART.get()).defaultBlockState());l.setBlockAndUpdate(p.north(),Blocks.IRON_BLOCK.defaultBlockState());var b=SubLevelAssemblyHelper.assembleBlocks(l,p,List.of(p,p.north()),new BoundingBox3i(p.getX(),p.getY(),p.getZ()-1,p.getX(),p.getY(),p.getZ()));return (HeartBlockEntity)l.getBlockEntity(b.getPlot().getCenterBlock());}
 private static VirtualModule gyro(HeartBlockEntity c){var m=c.modules().add("gyroscope");m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.NORTH)));return m;}
 private static CompoundTag state(HeartBlockEntity c,VirtualModule m){return c.modules().snapshot(c,true).getList("Modules",10).getCompound(c.modules().all().indexOf(m));}
 private static void orient(HeartBlockEntity c,Quaterniond rotation){var body=(dev.ryanhcode.sable.sublevel.ServerSubLevel)c.modules().all().getFirst().anchors().getFirst().body(c);var system=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(c.getLevel());system.getPipeline().resetVelocity(body);system.getPipeline().teleport(body,new Vector3d(body.logicalPose().position()),rotation);}
 @GameTest(template="combat",batch="gyro_roll_only",timeoutTicks=30)
 public static void BankCorrectionKeepsTheClimbAndHeading(GameTestHelper h) { singleAxis(h, true); }
 @GameTest(template="combat",batch="gyro_pitch_only",timeoutTicks=30)
 public static void PitchCorrectionKeepsTheBankAndHeading(GameTestHelper h) { singleAxis(h, false); }
 private static void singleAxis(GameTestHelper h, boolean roll) {
  var core = fixture(h,true);
  var m = gyro(core);
  var player = TestActors.creative(h.getLevel());
  player.setPos(SableBodyProbe.toWorld(h.getLevel(), core.getBlockPos().getCenter()));
  var menu = new HeartDashboardMenu(2, player.getInventory(), core);
  String disabled = roll ? "gyroPitch" : "gyroRoll";
  h.assertTrue(m.value(disabled)==1 && m.value("gyroRoll")==1, "Gyro defaults");
  h.assertTrue(!menu.action(player,core.modules().revision(),m.id(),"edit",disabled,.5,"")
          && menu.action(player,core.modules().revision(),m.id(),"edit",disabled,0,""), "Axis validation");
  h.assertTrue(ModulePreset.create(m.save()).value(disabled)==0 && VirtualModule.load(m.save()).value(disabled)==0, "Lost axis choice");
  m.gyroDown(ModuleGyroscope.DOWN);
  m.edit("gyroCollision",0,"");m.edit("gyroSpeed",360,"");m.edit("enabled",0,"");
  var expected=new Quaterniond().rotateY(.53);
  if (roll) expected.rotateX(.66); else expected.rotateZ(.66);
  var start=new Quaterniond(expected);
  if (roll) start.rotateZ(-.8); else start.rotateX(.8);
  orient(core,start);
  h.runAfterDelay(3,()->{
   double angle=state(core,m).getDouble("GyroTilt");
   h.assertTrue(Math.abs(angle-Math.toDegrees(.8))<.1,"Measured total tilt instead of active axis: "+angle);
   m.edit("enabled",1,"");
  });
  h.runAfterDelay(14,()->{
   var pose=new Quaterniond(m.anchors().getFirst().body(core).logicalPose().orientation());
   h.assertTrue(Math.abs(pose.dot(expected))>.99999 && state(core,m).getString("GyroState").equals("stable"),
           "Single-axis correction changed free angle or heading: "+pose+" expected "+expected);
   h.succeed();
  });
 }
 @GameTest(template="combat",batch="gyro_disabled_axes")
 public static void DisabledAxesAndInvalidNoseLeaveOtherControllersFree(GameTestHelper h) {
  var c=fixture(h,true);var m=gyro(c);var runtime=new ModuleGyroscope();
  m.gyroDown(new Vec3(0,0,-1));
  m.edit("gyroPitch",0,"");
  h.assertTrue(!runtime.tick(c,false)&&runtime.state(m.id()).equals("front_invalid"),"Parallel reference took control");
  runtime.clear();m.gyroDown(new Vec3(.6,-.8,0));m.edit("gyroRoll",0,"");
  h.assertTrue(!runtime.tick(c,false)&&runtime.state(m.id()).equals("axes_off"),"Disabled axes took control");
  h.succeed();
 }
 @GameTest(template="combat",batch="gyro_solid_preview")
 public static void SolidPreviewKeepsWorldAndCalibratedAxesWithoutParticles(GameTestHelper h)throws Exception{
  var c=fixture(h,false);var m=gyro(c);m.gyroDown(new Vec3(.5,-Math.sqrt(.75),0));
  var player=TestActors.creative(h.getLevel());var outlines=new EnumMap<MarkOutline.Kind,MarkOutline>(MarkOutline.Kind.class);int[] particles={0};
  player.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(h.getLevel().getServer(),new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),player,net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(),false)){
   @Override public void send(net.minecraft.network.protocol.Packet<?> packet){
    if(packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket p&&p.payload() instanceof MarkOutline outline)outlines.put(outline.kind(),outline);
    if(packet instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket)particles[0]++;
   }
  };
  var draw=MarkingSessions.class.getDeclaredMethod("previewModule",net.minecraft.server.level.ServerPlayer.class,HeartBlockEntity.class,VirtualModule.class);draw.setAccessible(true);draw.invoke(null,player,c,m);
  var center=m.anchors().getFirst().world(c,false);var world=outlines.get(MarkOutline.Kind.ALIGN_DOWN);var body=outlines.get(MarkOutline.Kind.DETAIL);var cone=outlines.get(MarkOutline.Kind.VOLUME);
  h.assertTrue(particles[0]==0&&outlines.size()==4,"Gyroscope preview still emitted particles or missed its marked block");
  h.assertTrue(world.color()==0x33CCFF&&body.color()==0xFF9933&&cone.color()==0x33FF66,"Preview colors changed");
  h.assertTrue(world.endpoints().size()==10&&world.endpoints().get(1).distanceTo(center.add(0,-2.6,0))<1E-7,"World-down arrow did not stay vertical");
  h.assertTrue(body.endpoints().size()==10&&body.endpoints().get(1).distanceTo(center.add(ModuleGyroscope.down(c,m).scale(2.2)))<1E-7,"Calibrated arrow lost direction");
  h.assertTrue(cone.endpoints().size()==104,"Tilt boundary is not a connected ring with guides");
  for(int i=0;i<96;i++){
   var offset=cone.endpoints().get(i).subtract(center);
   h.assertTrue(Math.abs(offset.length()-2)<1E-6&&Math.abs(ModuleGyroscope.tilt(offset)-m.value("gyroTilt"))<1E-6,"Tilt boundary changed meaning");
  }
  m.edit("enabled",0,"");outlines.clear();draw.invoke(null,player,c,m);h.assertTrue(outlines.size()==4,"Disabled module lost its preview");
  for(double angle:new double[]{0,90,180}){
   m.edit("gyroTilt",angle,"");outlines.clear();draw.invoke(null,player,c,m);
   h.assertTrue(!outlines.get(MarkOutline.Kind.VOLUME).endpoints().isEmpty()&&outlines.values().stream().flatMap(p->p.endpoints().stream()).allMatch(p->Double.isFinite(p.lengthSqr())),"Extreme tilt produced invalid or invisible geometry");
  }
  m.edit("gyroTilt",30,"");m.edit("gyroPitch",0,"");outlines.clear();draw.invoke(null,player,c,m);
  var arc=outlines.get(MarkOutline.Kind.VOLUME).endpoints();
  h.assertTrue(!arc.isEmpty() && arc.stream().allMatch(v->Math.abs(v.z-center.z)<1e-6), "Roll preview left correction plane");
  m.edit("gyroRoll",0,"");outlines.clear();draw.invoke(null,player,c,m);
  h.assertTrue(outlines.get(MarkOutline.Kind.VOLUME).endpoints().isEmpty(),"Disabled gyro retained cone");
  m.gyroDown(null);outlines.clear();draw.invoke(null,player,c,m);
  h.assertTrue(outlines.get(MarkOutline.Kind.DETAIL).endpoints().isEmpty(),"Uncalibrated preview retained an old axis");
  m.clearMarks();outlines.clear();draw.invoke(null,player,c,m);h.assertTrue(outlines.isEmpty()&&particles[0]==0,"Missing mark still drew a preview");h.succeed();
 }
 @GameTest(template="combat",batch="gyro_calibration",timeoutTicks=35)
 public static void SlopedPostureCalibrationPersistsThroughReleaseReloadAndNeedsNoDownFacingMark(GameTestHelper h){var c=fixture(h,false);var m=gyro(c);orient(c,new Quaterniond().rotateZ(Math.toRadians(30)));
  h.runAfterDelay(3,()->{var author=TestActors.creative(h.getLevel());author.setPos(SableBodyProbe.toWorld(h.getLevel(),c.getBlockPos().getCenter()));var menu=new HeartDashboardMenu(2,author.getInventory(),c);author.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);h.assertTrue(!menu.action(author,c.modules().revision(),m.id(),"gyro_calibrate","",0,""),"Survival calibrated life core");author.setGameMode(net.minecraft.world.level.GameType.CREATIVE);h.assertTrue(!menu.action(author,c.modules().revision()-1,m.id(),"gyro_calibrate","",0,""),"Stale calibration edit accepted");h.assertTrue(menu.action(author,c.modules().revision(),m.id(),"gyro_calibrate","",0,""),"Server calibration rejected reference part");var down=m.gyroDown();h.assertTrue(Math.abs(down.x)>.1&&ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))<.01,"Sloped posture was forced to its marked face");c.tryActivate(author);h.assertTrue(c.health().state()==HeartState.ALIVE&&c.resetForCreative(author)&&m.gyroDown().distanceTo(down)<1e-8,"Release erased calibration");var saved=c.modules().save();c.modules().load(saved);var loaded=c.modules().find(m.id());h.assertTrue(loaded.gyroDown().distanceTo(down)<1e-8&&ModuleGyroscope.tilt(ModuleGyroscope.down(c,loaded))<.01,"Reload erased local gravity direction");h.assertTrue(ModulePreset.create(loaded.save()).gyroDown()==null&&!c.copyConfiguration().getList("Modules",10).getCompound(0).contains("GyroDown"),"Portable configuration retained another structure calibration");var old=loaded.save();old.getCompound("GyroDown").putDouble("X",Double.NaN);h.assertTrue(VirtualModule.load(old).gyroDown()==null,"Nonfinite calibration loaded");c.tryActivate(author);h.assertTrue(c.health().state()==HeartState.ALIVE,"Reactivation failed");c.resetForCreative(author);author.closeContainer();h.succeed();});
 }
 @GameTest(template="combat",batch="gyro_native_recovery",timeoutTicks=45)
 public static void ActualRecoveryClaimsRotationAndStopsOnMasterAndDeath(GameTestHelper h){var c=fixture(h,false);var m=gyro(c);h.assertTrue(ModuleGyroscope.calibrate(c,m),"Upright calibration failed");m.edit("gyroCollision",0,"");m.edit("enabled",0,"");c.tryActivate(TestActors.creative(h.getLevel()));orient(c,new Quaterniond().rotateZ(Math.toRadians(40)));
  h.runAfterDelay(3,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))>25,"Native tilt fixture did not tip");int ch=c.wireless().add();c.wireless().channel(ch).set(0,1);c.wireless().channel(ch).set(6,3);c.wireless().programOutputs("gyro_test",Map.of(ch,15));var turn=c.modules().add("signal_turn");turn.anchors(m.anchors());turn.edit("turnLeftChannel",ch+1,"");turn.edit("turnCollision",0,"");var auto=c.modules().add("auto_facing");auto.anchors(m.anchors());auto.edit("facingHorizontal",0,"");auto.edit("facingVertical",1,"");m.edit("enabled",1,"");});
  h.runAfterDelay(5,()->{var rows=c.modules().snapshot(c,true).getList("Modules",10);h.assertTrue(rows.getCompound(0).getString("GyroState").equals("recovering")&&rows.getCompound(1).getString("TurnState").equals("busy")&&rows.getCompound(2).getString("FacingState").equals("busy"),"Rotation controllers fought the recovering gyro");});
  h.runAfterDelay(11,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))<20,"Native machine did not right itself");c.wireless().master(false);});
  h.runAfterDelay(13,()->{h.assertTrue(state(c,m).getString("GyroState").equals("idle"),"Master Off kept gyro active");m.edit("gyroTilt",0,"");c.wireless().master(true);});
  h.runAfterDelay(23,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))<1,"Full-level recovery stopped at threshold");c.forceDeath();c.modules().tick(c);h.assertTrue(state(c,m).getString("GyroState").equals("idle"),"Death kept gyro correcting");h.succeed();});
 }
 @GameTest(template="combat", batch="gyro_combined_recovery", timeoutTicks=45)
 public static void DirectionalTurnAndGyroscopeRecoverTogether(GameTestHelper h) {
  checkCombinedRecovery(h, false, false);
 }

 @GameTest(template="combat", batch="gyro_combined_recovery", timeoutTicks=45)
 public static void RandomTurnAndGyroscopeRecoverTogether(GameTestHelper h) {
  checkCombinedRecovery(h, true, false);
 }

 @GameTest(template="combat", batch="gyro_combined_obstruction", timeoutTicks=45)
 public static void BlockedCombinedTurnLeavesGyroscopeRecovery(GameTestHelper h) {
  checkCombinedRecovery(h, false, true);
 }

 private static void checkCombinedRecovery(GameTestHelper h, boolean random, boolean obstructed) {
  var core = fixture(h, false);
  var gyro = gyro(core);
  h.assertTrue(ModuleGyroscope.calibrate(core, gyro), "Calibration failed");
  gyro.edit("gyroSpeed", 40, "");
  if (obstructed) gyro.edit("gyroCollision", 0, "");
  gyro.edit("enabled", 0, "");
  var turn = core.modules().add("signal_turn");
  turn.edit("turnCollision", 1, "");
  turn.anchors(gyro.anchors());
  var player = TestActors.creative(h.getLevel());
  player.setPos(SableBodyProbe.toWorld(h.getLevel(), core.getBlockPos().getCenter()));
  var dashboard = new HeartDashboardMenu(2, player.getInventory(), core);
  var legacy = turn.save();
  legacy.getCompound("Settings").remove("turnWithGyro");
  h.assertTrue(VirtualModule.load(legacy).value("turnWithGyro") == 0, "Old settings did not default to Off");
  var packet = new ModuleNetworking.Action(dashboard.containerId, core.modules().revision(), turn.id(), "edit", "turnWithGyro", 1, "");
  var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
  try {
   ModuleNetworking.Action.CODEC.encode(buffer, packet);
   var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
   h.assertTrue(decoded.equals(packet) && dashboard.action(player, decoded.revision(), decoded.module(), decoded.operation(),
           decoded.key(), decoded.value(), decoded.text()), "Dashboard rejected the new setting");
  } finally {
   buffer.release();
  }
  int channel = random ? -1 : core.wireless().add();
  if (random) {
   turn.edit("turnMode", 1, "");
   turn.edit("turnMinYaw", 24, "");
   turn.edit("turnMaxYaw", 24, "");
  } else {
   core.wireless().channel(channel).set(0, 1);
   core.wireless().channel(channel).set(6, 3);
   turn.edit("turnLeftChannel", channel + 1, "");
  }
  h.assertTrue(VirtualModule.load(turn.save()).value("turnWithGyro") == 1, "Enabled setting was lost on reload");
  turn.edit("enabled", 0, "");
  core.tryActivate(player);
  orient(core, new Quaterniond().rotateZ(Math.toRadians(40)));
  double[] startingTilt = {0};
  h.runAfterDelay(3, () -> {
   startingTilt[0] = ModuleGyroscope.tilt(ModuleGyroscope.down(core, gyro));
   h.assertTrue(startingTilt[0] > 35, "Structure did not start tilted");
   if (obstructed) {
    var center = BlockPos.containing(SableBodyProbe.toWorld(h.getLevel(), core.getBlockPos().getCenter()));
    for (var p : BlockPos.betweenClosed(center.offset(-1, -2, -2), center.offset(-1, 2, 0)))
     h.getLevel().setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
   }
   if (!random) core.wireless().programOutputs("gyro_combined_test", Map.of(channel, 15));
   turn.edit("enabled", 1, "");
   gyro.edit("enabled", 1, "");
  });
  h.runAfterDelay(5, () -> {
   if (obstructed) {
    h.assertTrue(state(core, turn).getString("TurnState").equals("blocked")
            && state(core, gyro).getString("GyroState").equals("recovering"),
            "Gyroscope should apply its own recovery when the combined turn is blocked: " + state(core, turn).getString("TurnState"));
    return;
   }
   var rotation = new Quaterniond(turn.anchors().getFirst().body(core).logicalPose().orientation());
   var heading = ContactBox.rotate(rotation, new Vec3(0, 0, 1));
   h.assertTrue(state(core, gyro).getString("GyroState").equals("recovering")
           && state(core, turn).getString("TurnState").equals(random ? "random_turning" : "turning"),
           "Both controllers should report active motion: " + state(core, turn).getString("TurnState"));
   h.assertTrue(Math.abs(heading.x) > .05 && ModuleGyroscope.tilt(ModuleGyroscope.down(core, gyro)) < startingTilt[0] - 1,
           "The same ticks must both change heading and reduce tilt");
  });
  h.runAfterDelay(10, () -> {
   if (random) h.assertTrue(state(core, turn).getString("TurnState").equals("random_done"),
           "The random turn did not finish during recovery");
   core.resetForCreative(player);
   h.succeed();
  });
 }

 @GameTest(template="combat",batch="gyro_collision_budget")
 public static void CollisionBudgetAndMovementOwnershipPauseWithoutErasingCalibration(GameTestHelper h){var c=fixture(h,false);var m=gyro(c);m.gyroDown(ContactBox.rotate(new Quaterniond().rotateZ(Math.toRadians(40)),ModuleGyroscope.DOWN));m.edit("gyroSpeed",720,"");c.tryActivate(TestActors.creative(h.getLevel()));var pos=BlockPos.containing(SableBodyProbe.toWorld(h.getLevel(),c.getBlockPos().getCenter()));for(var p:BlockPos.betweenClosed(pos.offset(-2,-1,-2),pos.offset(2,-1,2)))h.getLevel().setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());var runtime=new ModuleGyroscope();h.assertTrue(runtime.tick(c,false)&&runtime.state(m.id()).equals("blocked"),"Gyro rotated through floor");runtime.clear();h.assertTrue(!runtime.tick(c,true)&&runtime.state(m.id()).equals("busy")&&m.gyroDown()!=null,"Linear movement did not retain priority/calibration");runtime.clear();var budget=CollisionWorkBudget.begin(h.getLevel());for(int step=1<<30;step>0;step>>=1)while(budget.spend(step)){}h.assertTrue(runtime.tick(c,false)&&runtime.state(m.id()).equals("budget"),"Exhausted sweep forced rotation");budget.refund(dev.sablelife.SableLifeServerConfig.collisionChecksPerTick());c.resetForCreative(TestActors.creative(h.getLevel()));h.succeed();}
 @GameTest(template="combat",batch="gyro_axes")
 public static void WorldDownIgnoresYawAndMinimalCorrectionPreservesRelativePartPoses(GameTestHelper h){var c=fixture(h,true);var m=gyro(c);m.gyroDown(ModuleGyroscope.DOWN);var yaw=new Quaterniond().rotateY(1.1);h.assertTrue(ModuleGyroscope.tilt(ContactBox.rotate(yaw,m.gyroDown()))<1e-6,"Yaw counted as tilt");var tipped=ContactBox.rotate(new Quaterniond().rotateY(1.1).rotateZ(.7),ModuleGyroscope.DOWN);var turn=AutoFacingGeometry.turn(tipped,ModuleGyroscope.DOWN,true,5);h.assertTrue(Math.abs(ModuleGyroscope.tilt(tipped)-ModuleGyroscope.tilt(ContactBox.rotate(turn,tipped))-5)<1e-6,"Correction ignored rate limit");var bodies=LinearMovementGeometry.capture(c);var first=bodies.getFirst();var second=new LinearMovementGeometry.Body(first.body(),new Vector3d(first.position()).add(2,1,0),new Quaterniond(first.rotation()).rotateX(.3),first.box().move(2,1,0));var before=new Quaterniond(first.rotation()).invert().mul(second.rotation());var rotated=AutoFacingGeometry.rotated(List.of(first,second),SableBodyProbe.toWorld(h.getLevel(),c.getBlockPos().getCenter()),turn);var after=new Quaterniond(rotated.getFirst().rotation()).invert().mul(rotated.getLast().rotation());h.assertTrue(Math.abs(before.dot(after))>1-1e-8&&Math.abs(rotated.getFirst().position().distance(rotated.getLast().position())-Math.sqrt(5))<1e-8,"Correction changed relative part pose");h.assertTrue(!m.gyroDown(new Vec3(0,0,0))&&!m.gyroDown(new Vec3(Double.NaN,1,0)),"Invalid local direction accepted");var clone=VirtualModule.load(m.save());clone.replaceStoredAnchor("Anchors",0,new ModuleAnchor(UUID.randomUUID(),BlockPos.ZERO,Direction.DOWN));h.assertTrue(clone.gyroDown()==null,"New reference body retained stale calibration");h.succeed();}
 @GameTest(template="combat",batch="gyro_limit_hold",timeoutTicks=35)
 public static void InternalTriggerAndInsideLimitRecoveryDoNotForceAnAlreadyAcceptablePosture(GameTestHelper h){var c=fixture(h,true);var m=gyro(c);ModuleGyroscope.calibrate(c,m);m.edit("gyroReturn",1,"");m.edit("gyroCollision",0,"");m.edit("enabled",0,"");int channel=c.wireless().add();c.wireless().channel(channel).set(0,1);c.wireless().channel(channel).set(6,3);m.edit("trigger",2,"");m.edit("channel",channel+1,"");orient(c,new Quaterniond().rotateZ(Math.toRadians(40)));
  h.runAfterDelay(3,()->m.edit("enabled",1,""));
  h.runAfterDelay(4,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))>35&&state(c,m).getString("GyroState").equals("idle"),"Unpowered channel still corrected posture");c.wireless().programOutputs("gyro_limit_test",Map.of(channel,15));});
  h.runAfterDelay(12,()->{double tilt=ModuleGyroscope.tilt(ModuleGyroscope.down(c,m));h.assertTrue(tilt>15&&tilt<18&&state(c,m).getString("GyroState").equals("stable"),"Inside-limit mode forced full level or stopped outside hysteresis: "+tilt);m.edit("enabled",0,"");});
  h.runAfterDelay(15,()->m.edit("enabled",1,""));
  h.runAfterDelay(18,()->{h.assertTrue(ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))>15&&state(c,m).getString("GyroState").equals("stable"),"Re-enabling forced an acceptable posture");m.clearMarks();h.assertTrue(m.gyroDown()==null&&!HeartModules.triggered(m,c),"Clear mark retained calibration or triggered rotation");h.succeed();});
 }

 @GameTest(template="combat",batch="gyro_simultaneous_yaw",timeoutTicks=25)
 public static void RecoveryAllowsYawWithoutCompetingPitch(GameTestHelper h) { concurrentFacing(h,false); }

 @GameTest(template="combat",batch="gyro_simultaneous_pitch",timeoutTicks=25)
 public static void RollRecoveryLeavesPitchFree(GameTestHelper h) { concurrentFacing(h,true); }

 private static void concurrentFacing(GameTestHelper h,boolean rollOnly) {
  var c=fixture(h,false);
  var m=gyro(c);
  h.assertTrue(ModuleGyroscope.calibrate(c,m),"Calibration failed");
  m.edit("gyroCollision",0,"");m.edit("gyroTilt",5,"");m.edit("gyroSpeed",30,"");m.edit("enabled",0,"");
  if(rollOnly) m.edit("gyroPitch",0,"");
  var auto=c.modules().add("auto_facing");
  if(rollOnly) auto.edit("facingHorizontal",0,"");
  auto.anchors(m.anchors());auto.edit("target",1,"");auto.edit("facingVertical",1,"");
  auto.edit("facingSpeed",90,"");auto.edit("lineOfSight",0,"");auto.edit("enabled",0,"");
  var target=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());
  target.setNoAi(true);target.setNoGravity(true);
  target.setPos(m.anchors().getFirst().world(c,false).add(rollOnly?0:7,5,rollOnly?-7:0));
  h.getLevel().addFreshEntity(target);
  c.tryActivate(TestActors.creative(h.getLevel()));
  orient(c,rollOnly?new Quaterniond().rotateZ(Math.toRadians(30)):new Quaterniond().rotateX(Math.toRadians(30)));
  h.runAfterDelay(3,()->{m.edit("enabled",1,"");auto.edit("enabled",1,"");});
  h.runAfterDelay(10,()->{
   var pose=new Quaterniond(m.anchors().getFirst().body(c).logicalPose().orientation());
   var front=ContactBox.rotate(pose,new Vec3(0,0,-1));
   var tilt=state(c,m).getDouble("GyroTilt");
   String facing=state(c,auto).getString("FacingState"),gyro=state(c,m).getString("GyroState");
   target.discard();
   h.assertTrue(facing.equals("tracking") && gyro.equals("recovering") && (rollOnly?front.y>.08:front.x>.08) && tilt>13 && tilt<26,
           "Expected yaw and independent recovery: "+front+" tilt="+tilt+" "+facing+" "+gyro);
   c.resetForCreative(TestActors.creative(h.getLevel()));
   h.succeed();
  });
 }

 @GameTest(template="combat",batch="gyro_linear_travel",timeoutTicks=85)
 public static void ForcedTravelKeepsGyroscopeCorrection(GameTestHelper h) {
  var c=fixture(h,false);
  var m=gyro(c);
  h.assertTrue(ModuleGyroscope.calibrate(c,m),"Calibration failed");
  m.edit("gyroCollision",0,"");m.edit("gyroTilt",5,"");m.edit("gyroSpeed",30,"");m.edit("enabled",0,"");
  var drive=c.modules().add("linear_movement");
  drive.anchors(m.anchors());drive.edit("trigger",0,"");drive.edit("linearMode",1,"");drive.edit("moveGravity",0,"");
  drive.edit("chargeTime",0,"");drive.edit("moveDistance",8,"");drive.edit("travelSpeed",3,"");
  drive.edit("interval",1000,"");drive.edit("moveForce",1,"");drive.edit("enabled",0,"");
  var start=m.anchors().getFirst().world(c,false);
  c.tryActivate(TestActors.creative(h.getLevel()));
  orient(c,new Quaterniond().rotateZ(Math.toRadians(35)));
  h.runAfterDelay(3,()->{m.edit("enabled",1,"");drive.edit("enabled",1,"");});
  h.runAfterDelay(14,()->{
   double tilt=ModuleGyroscope.tilt(ModuleGyroscope.down(c,m));
   String phase=state(c,drive).getString("MovementPhase");
   h.assertTrue(phase.equals("travelling") && tilt<26 && tilt>5,"No recovery in flight: "+tilt+" "+phase);
  });
  h.runAfterDelay(65,()->{
   var delta=m.anchors().getFirst().world(c,false).subtract(start);
   h.assertTrue(Math.abs(delta.z+8)<.15 && ModuleGyroscope.tilt(ModuleGyroscope.down(c,m))<1,
           "Travel restored the old roll or lost distance: "+delta);
   c.resetForCreative(TestActors.creative(h.getLevel()));
   h.succeed();
  });
 }

 @GameTest(template="combat",batch="gyro_teleport_exclusive",timeoutTicks=45)
 public static void TeleportKeepsPoseAndReleasesControllersAfterArrival(GameTestHelper h) {
  var c=fixture(h,false);
  var m=gyro(c);
  h.assertTrue(ModuleGyroscope.calibrate(c,m),"Calibration failed");
  m.edit("gyroTilt",5,"");m.edit("gyroCollision",0,"");m.edit("gyroSpeed",30,"");
  var drive=c.modules().add("linear_movement");
  drive.anchors(m.anchors());drive.edit("trigger",0,"");drive.edit("linearMode",0,"");
  drive.edit("chargeTime",12,"");drive.edit("interval",1000,"");drive.edit("moveDistance",3,"");
  var flight=c.modules().add(VirtualModule.ALTITUDE);
  flight.anchors(m.anchors());flight.edit("altMode",2,"");
  c.tryActivate(TestActors.creative(h.getLevel()));
  orient(c,new Quaterniond().rotateZ(Math.toRadians(35)));
  h.runAfterDelay(7,()->{
   h.assertTrue(state(c,drive).getString("MovementPhase").equals("charging")
           && state(c,m).getString("GyroState").equals("busy")
           && state(c,flight).getString("AltitudeState").equals("paused"),"Charge lost exclusive control");
  });
  h.runAfterDelay(21,()->{
   h.assertTrue(state(c,drive).getString("MovementPhase").equals("arrived")
           && state(c,m).getString("GyroState").equals("recovering")
           && !state(c,flight).getString("AltitudeState").equals("paused"),"Teleport retained control after arrival");
   c.resetForCreative(TestActors.creative(h.getLevel()));
   h.succeed();
  });
 }
}
