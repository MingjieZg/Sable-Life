package dev.sablelife.testing;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.sablelife.client.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import io.netty.channel.embedded.EmbeddedChannel;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Matrix4f;
import java.util.*;
@GameTestHolder("sablelife_control_tests") @PrefixGameTestTemplate(false)
public final class DistortionTrailGameTests {
 private static TrailMotion.Pose pose(double x){return new TrailMotion.Pose(new Vec3(x,0,0),new Quaterniond());}
 private static DistortionTrailPacket packet(UUID id,int life){return new DistortionTrailPacket(ResourceLocation.withDefaultNamespace("overworld"),id,List.of(new DistortionTrailPacket.Sample(new Vec3(0,0,-10),0,0,0,1)),4,1,2,life,.8f,64);}
 @GameTest(template="combat",batch="trail_motion")
 public static void MotionRequiresMovementInterpolatesRotationAndBoundsTeleport(GameTestHelper h){
  var motion=new TrailMotion();var half=new Vec3(.5,.5,3);h.assertTrue(motion.advance(pose(0),half,.5,.1).isEmpty(),"First baseline emitted");h.assertTrue(motion.advance(pose(0),half,.5,.1).isEmpty(),"Static mark emitted");h.assertTrue(motion.advance(pose(.001),half,.5,.1).isEmpty(),"Below threshold emitted");
  var samples=motion.advance(new TrailMotion.Pose(new Vec3(.001,0,0),new Quaterniond().rotateY(Math.PI/2)),half,.5,.1);h.assertTrue(samples.size()==8&&samples.getFirst().rotation().angle()<Math.PI/2,"Pure rotation did not interpolate/bound births");
  h.assertTrue(motion.advance(pose(100),half,0,.1).isEmpty(),"Teleport connected distant poses");motion.clear();motion.advance(pose(0),half,0,.35);int births=0;for(int i=1;i<=20;i++)births+=motion.advance(pose(i*.05),half,.5,.35).size();h.assertTrue(births==40,"Small moving ticks lost ribbon endpoints: "+births);h.succeed();
 }
 @GameTest(template="combat",batch="trail_packet")
 public static void SettingsCodecAndImportPreserveVisualDimensions(GameTestHelper h){
  var m=new VirtualModule("distortion_trail");h.assertTrue(m.known()&&!m.area()&&MoveSet.TARGETS.contains(m.type())&&RedstoneCorePolicy.allowed(m),"New module missing authoring/dispatch/control support");
  h.assertTrue(m.edit("trailLength",12,"")&&m.edit("trailLife",20,"")&&m.edit("trailWidth",65,"")&&m.value("trailWidth")==64&&!m.edit("trailDistortion",Double.NaN,""),"Invalid settings accepted");var loaded=VirtualModule.load(m.save());h.assertTrue(loaded.value("trailLength")==12&&loaded.value("trailLife")==20,"Save lost dimensions/lifetime");
  var p=packet(UUID.randomUUID(),10);var b=new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());try{DistortionTrailPacket.CODEC.encode(b,p);h.assertTrue(DistortionTrailPacket.CODEC.decode(b).equals(p),"Packet changed frozen sample");}finally{b.release();}
  h.assertTrue(p.valid()&&!new DistortionTrailPacket(p.dimension(),p.module(),List.of(new DistortionTrailPacket.Sample(Vec3.ZERO,0,0,0,0)),1,1,1,10,1,64).valid(),"Invalid quaternion accepted");h.succeed();
 }
 @GameTest(template="combat",batch="trail_client_state")
 public static void OldPosesStayFrozenFadeAndExpireUnderLimits(GameTestHelper h){
  var state=new DistortionTrailState();var id=UUID.randomUUID();for(int i=0;i<200;i++)state.accept(packet(id,60),0);h.assertTrue(state.births().size()==128,"Per module cap lost");for(int i=0;i<200;i++)state.accept(packet(UUID.randomUUID(),60),0);h.assertTrue(state.births().size()==256,"Global cap lost");var first=state.births().getFirst();state.tick(20);h.assertTrue(first.sample().center().equals(new Vec3(0,0,-10))&&DistortionTrailState.fade(20,60)<DistortionTrailState.fade(1,60),"Old pose moved or failed to fade");state.tick(60);h.assertTrue(state.births().isEmpty(),"Stopped signal left permanent trail");state.accept(packet(id,10),61);state.clear();h.assertTrue(state.births().isEmpty(),"World clear retained trail");h.succeed();
 }
 @GameTest(template="combat",batch="trail_projection")
 public static void AllDimensionsAndRotationAffectProjectedVolume(GameTestHelper h){
  var p=packet(UUID.randomUUID(),10);var view=new Matrix4f();var projection=new Matrix4f().perspective((float)Math.PI/2,1,.05f,200);var sample=p.samples().getFirst();var a=DistortionTrailMath.project(sample,new Vec3(2,.5,1),Vec3.ZERO,view,projection,1);var q=new Quaterniond().rotateZ(Math.PI/2);var rotated=new DistortionTrailPacket.Sample(sample.center(),(float)q.x,(float)q.y,(float)q.z,(float)q.w);var b=DistortionTrailMath.project(rotated,new Vec3(2,.5,1),Vec3.ZERO,view,projection,1);h.assertTrue(a!=null&&b!=null&&Math.abs(a[2]-b[3])<.02&&Math.abs(a[3]-b[2])<.02,"Oriented width/height not projected");h.assertTrue(DistortionTrailMath.project(new DistortionTrailPacket.Sample(new Vec3(0,0,10),0,0,0,1),new Vec3(1,1,1),Vec3.ZERO,view,projection,1)==null,"Behind camera trail projected");h.succeed();
 }
 @GameTest(template="combat",batch="trail_native",timeoutTicks=45)
 public static void NativePinnedPartRotationEmitsThenDisableStopsWithoutDamage(GameTestHelper h){
  var level=h.getLevel();var pos=h.absolutePos(new BlockPos(3,40,3));level.setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());level.setBlockAndUpdate(pos.north(),Blocks.IRON_BLOCK.defaultBlockState());var body=SubLevelAssemblyHelper.assembleBlocks(level,pos,List.of(pos,pos.north()),new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ()-1,pos.getX(),pos.getY(),pos.getZ()));var c=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());var a=ModuleAnchor.create(c,c.getBlockPos(),Direction.NORTH);var hover=c.modules().add("hover_anchor");hover.anchors(List.of(a));var m=c.modules().add("distortion_trail");m.anchors(List.of(a));m.edit("trailSpacing",.1,"");
  var packets=new ArrayList<DistortionTrailPacket>();var farPackets=new ArrayList<DistortionTrailPacket>();var near=viewer(h,a.world(c,false),m.id(),packets);var far=viewer(h,a.world(c,false).add(500,0,0),m.id(),farPackets);c.tryActivate(near);c.modules().tick(c);h.assertTrue(packets.isEmpty(),"Activation emitted without motion");
  SubLevelPhysicsSystem.get(level).getPipeline().addLinearAndAngularVelocity((ServerSubLevel)body,new Vector3d(),new Vector3d(0,3,0));int[] count={0};
  h.runAfterDelay(8,()->{h.assertTrue(!packets.isEmpty()&&packets.stream().allMatch(DistortionTrailPacket::valid)&&farPackets.isEmpty(),"Native part swing missing or broadcast out of range");m.edit("enabled",0,"");c.modules().tick(c);count[0]=packets.size();});
  h.runAfterDelay(11,()->{h.assertTrue(packets.size()==count[0]&&c.health().current()==100,"Disabled trail emitted or damaged core");m.edit("trigger",5,"");m.edit("enabled",1,"");c.modules().hurtTriggers.hurt(c);c.modules().tick(c);});
  h.runAfterDelay(15,()->h.assertTrue(packets.size()>count[0]&&c.modules().hurtTriggers.powered(m.id()),"Hurt Once expired before motion could emit"));
  h.runAfterDelay(25,()->{h.assertTrue(!c.modules().hurtTriggers.powered(m.id()),"Hurt Once window did not end");level.players().remove(near);level.players().remove(far);c.forceDeath();c.modules().tick(c);h.succeed();});
 }
    @GameTest(template = "combat", batch = "trail_wingtip_settings")
    public static void WingtipSettingsRetainOriginalRefractionConfiguration(GameTestHelper h) {
        var original = new VirtualModule("distortion_trail");
        h.assertTrue(original.value("trailLife") == 10 && original.value(ModuleFields.WINGTIP_TRAIL_LIFE) == 40,
                "Fresh Refraction and Wingtip lifetime defaults differ from their UI settings");
        original.edit("trailLife", 60, "");
        original.edit("trailLength", 12, "");
        original.edit("trailWidth", 6, "");
        original.edit("trailHeight", 4, "");
        original.edit("trailOffset", 2, "");
        original.edit("trailDistortion", .8, "");
        original.edit("trailSpacing", .2, "");
        var archive = original.save();
        var settings = archive.getCompound("Settings");
        settings.remove(ModuleFields.WINGTIP_TRAIL_LIFE);
        var axes = List.of("trailOffsetX", "trailOffsetY", "trailOffsetZ");
        for (var key : axes) settings.remove(key);
        for (var key : List.of("trailStyle", "trailLineWidth", "trailOpacity")) settings.remove(key);
        var loaded = VirtualModule.load(archive);
        h.assertTrue(loaded.value(ModuleFields.WINGTIP_TRAIL_LIFE) == 60
                        && ModulePreset.create(archive).value(ModuleFields.WINGTIP_TRAIL_LIFE) == 60,
                "Old saves and presets did not keep the previously shared lifetime");
        h.assertTrue(!ModuleDistortionTrail.wingtip(loaded)
                        && ModuleDistortionTrail.half(loaded).equals(new Vec3(3, 2, 6))
                        && ModuleDistortionTrail.visible(loaded, "trailDistortion")
                        && ModuleDistortionTrail.visible(loaded, "trailOffset")
                        && !ModuleDistortionTrail.visible(loaded, "trailOpacity")
                        && axes.stream().allMatch(key -> loaded.value(key) == 0 && !ModuleDistortionTrail.visible(loaded, key)),
                "Archived distortion trail no longer defaults to the original refraction volume");

        h.assertTrue(loaded.edit("trailStyle", 1, "")
                        && loaded.edit("trailLineWidth", -1, "") && loaded.value("trailLineWidth") == .01
                        && loaded.edit("trailLineWidth", 2, "") && loaded.value("trailLineWidth") == 1
                        && loaded.edit("trailOpacity", -1, "") && loaded.value("trailOpacity") == 0
                        && loaded.edit("trailOpacity", 2, "") && loaded.value("trailOpacity") == 1
                        && !loaded.edit("trailLineWidth", Double.NaN, "") && !loaded.edit("trailOpacity", Double.POSITIVE_INFINITY, ""),
                "Wingtip width or opacity limits changed");
        for (var key : axes) {
            h.assertTrue(loaded.edit(key, -65, "") && loaded.value(key) == -64
                            && loaded.edit(key, 65, "") && loaded.value(key) == 64
                            && !loaded.edit(key, Double.NaN, "") && !loaded.edit(key, Double.POSITIVE_INFINITY, ""),
                    "Wingtip offset did not enforce its bounds: " + key);
        }
        loaded.edit("trailOffsetX", .25, "");
        loaded.edit("trailOffsetY", -.5, "");
        loaded.edit("trailOffsetZ", .75, "");
        loaded.edit("trailLineWidth", .28, "");
        loaded.edit("trailOpacity", .72, "");
        h.assertTrue(loaded.edit(ModuleFields.WINGTIP_TRAIL_LIFE, 1, "")
                        && loaded.value(ModuleFields.WINGTIP_TRAIL_LIFE) == 1
                        && !loaded.edit(ModuleFields.WINGTIP_TRAIL_LIFE, Double.NaN, "")
                        && loaded.edit(ModuleFields.WINGTIP_TRAIL_LIFE, 161, "")
                        && loaded.value(ModuleFields.WINGTIP_TRAIL_LIFE) == 160,
                "Wingtip lifetime did not enforce 1–160 ticks");
        loaded.edit("trailLife", 18, "");
        var restored = VirtualModule.load(loaded.save());
        h.assertTrue(ModuleDistortionTrail.wingtip(restored) && restored.value("trailLineWidth") == .28
                        && restored.value("trailOpacity") == .72 && restored.value("trailLife") == 18
                        && restored.value(ModuleFields.WINGTIP_TRAIL_LIFE) == 160
                        && ModuleDistortionTrail.visible(restored, ModuleFields.WINGTIP_TRAIL_LIFE)
                        && !ModuleDistortionTrail.visible(restored, "trailLife")
                        && ModuleDistortionTrail.visible(restored, "trailLineWidth")
                        && ModuleDistortionTrail.visible(restored, "trailOpacity")
                        && axes.stream().allMatch(key -> ModuleDistortionTrail.visible(restored, key))
                        && restored.value("trailOffsetX") == .25 && restored.value("trailOffsetY") == -.5
                        && restored.value("trailOffsetZ") == .75
                        && !ModuleDistortionTrail.visible(restored, "trailOffset")
                        && !ModuleDistortionTrail.visible(restored, "trailLength")
                        && !ModuleDistortionTrail.visible(restored, "trailSpacing"),
                "Wingtip fields did not survive save or expose the intended controls");
        restored.edit("trailStyle", 0, "");
        h.assertTrue(ModuleDistortionTrail.half(restored).equals(new Vec3(3, 2, 6))
                        && restored.value("trailDistortion") == .8 && restored.value("trailSpacing") == .2
                        && restored.value("trailOffset") == 2
                        && restored.value("trailLife") == 18
                        && ModuleDistortionTrail.visible(restored, "trailLife")
                        && !ModuleDistortionTrail.visible(restored, ModuleFields.WINGTIP_TRAIL_LIFE)
                        && ModuleDistortionTrail.visible(restored, "trailOffset")
                        && axes.stream().noneMatch(key -> ModuleDistortionTrail.visible(restored, key)),
                "Switching back to Refraction lost the authored geometry");
        restored.edit("trailStyle", 1, "");
        h.assertTrue(restored.value("trailOffsetX") == .25 && restored.value("trailOffsetY") == -.5
                        && restored.value("trailOffsetZ") == .75,
                "Switching styles reset the three Wingtip offsets");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "trail_wingtip_codec")
    public static void WingtipCodecPreservesSegmentsAndRejectsOutOfBoundsSamples(GameTestHelper h) {
        var dimension = h.getLevel().dimension().location();
        var module = UUID.randomUUID();
        var start = new Vec3(29_999_999, 42, -3);
        var end = start.add(0, 0, 64);
        var boundary = new WingtipTrailPacket(dimension, module, start, end, .01f, 160, 1, 256);
        h.assertTrue(roundTrip(h, boundary).equals(boundary) && boundary.valid()
                        && boundary.distanceToSqr(start.add(0, 3, 32)) == 9
                        && boundary.distanceToSqr(end.add(0, 0, 4)) == 16,
                "Boundary packet or point-to-segment distance changed during transport");
        h.assertTrue(new WingtipTrailPacket(dimension, module, start, start.add(0, 0, 1), 1, 1, 0, 1).valid(),
                "Minimum lifetime, opacity, or viewing range was rejected");
        var invalid = List.of(
                new WingtipTrailPacket(dimension, module, start, start, .1f, 20, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, end.add(0, 0, .01), .1f, 20, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, start.add(0, Double.NaN, 1), .1f, 20, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, start.add(2, 0, 1), .1f, 20, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, end, .009f, 20, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, end, 1.01f, 20, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, end, .1f, 0, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, end, .1f, 161, .5f, 64),
                new WingtipTrailPacket(dimension, module, start, end, .1f, 20, Float.NaN, 64),
                new WingtipTrailPacket(dimension, module, start, end, .1f, 20, 1.01f, 64),
                new WingtipTrailPacket(dimension, module, start, end, .1f, 20, .5f, 0),
                new WingtipTrailPacket(dimension, module, start, end, .1f, 20, .5f, 257));
        h.assertTrue(invalid.stream().map(packet -> roundTrip(h, packet)).noneMatch(WingtipTrailPacket::valid),
                "Invalid wingtip segment survived wire validation");
        h.succeed();
    }

    private static WingtipTrailPacket roundTrip(GameTestHelper h, WingtipTrailPacket packet) {
        var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            WingtipTrailPacket.CODEC.encode(buf, packet);
            return WingtipTrailPacket.CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }

    @GameTest(template = "combat", batch = "trail_wingtip_native", timeoutTicks = 50)
    public static void NativeWingtipMarksEmitSeparateSegmentsOnlyToNegotiatedNearbyViewers(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(6, 40, 6));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        var blocks = new ArrayList<BlockPos>();
        for (int dx = -3; dx <= 3; dx++) {
            var part = pos.offset(dx, 0, 0);
            if (dx != 0) level.setBlockAndUpdate(part, Blocks.IRON_BLOCK.defaultBlockState());
            blocks.add(part);
        }
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, blocks,
                new BoundingBox3i(pos.getX() - 3, pos.getY(), pos.getZ(), pos.getX() + 3, pos.getY(), pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var corePos = core.getBlockPos();
        var left = wingtip(core, corePos.west(3), Direction.WEST, -.2);
        var right = wingtip(core, corePos.east(3), Direction.EAST, .2);
        String color = ModuleFields.WINGTIP_TRAIL_COLOR;
        h.assertTrue(left.edit(color, 3, "") && right.edit(color + "Rgb", 1, "18,52,86"),
                "Wingtip did not accept its preset and custom colors");
        var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
        var rotation = new Quaterniond().rotateYXZ(.65, -.4, .25);
        pipeline.teleport(body, new Vector3d(body.logicalPose().position()), rotation);
        var anchor = left.anchors().getFirst();
        var localDelta = rotation.transform(new Vector3d(-.75, .45, .6));
        var expected = anchor.world(core, false).add(localDelta.x, localDelta.y, localDelta.z);
        h.assertTrue(ModuleDistortionTrail.pose(core, left).center().distanceToSqr(expected) < 1e-10,
                "Wingtip preview did not rotate the local XYZ offset with the marked part");
        var ids = Set.of(left.id(), right.id());
        var origin = ModuleArena.corePosition(core);
        var modern = new WingtipObserver(h, origin, true, true, true, ids);
        var olderSync = new WingtipObserver(h, origin, true, true, false, ids);
        var olderWingtip = new WingtipObserver(h, origin, true, false, false, ids);
        var legacy = new WingtipObserver(h, origin, false, false, false, ids);
        var far = new WingtipObserver(h, origin.add(500, 0, 0), true, true, true, ids);
        core.tryActivate(modern.player);
        h.assertTrue(core.operational() && HeartModules.triggered(left, core) && HeartModules.triggered(right, core),
                "The native wingtip fixture could not activate its two marks");
        core.modules().tick(core);
        h.assertTrue(modern.segments.isEmpty(), "Wingtip emitted an initial streak with no previous point");

        pipeline.addLinearAndAngularVelocity(body, new Vector3d(3, 0, 0), new Vector3d(0, 2, 0));
        int[] counts = new int[2];
        var belowThresholdStart = new Vec3[1];
        h.runAfterDelay(8, () -> {
            var leftSegments = modern.forModule(left.id());
            var rightSegments = modern.forModule(right.id());
            h.assertTrue(!leftSegments.isEmpty() && !rightSegments.isEmpty()
                            && modern.segments.stream().map(ObservedSegment::packet).allMatch(packet ->
                                packet.valid() && packet.width() == .2f && packet.life() == 160
                                        && packet.opacity() == .7f && packet.range() == 48),
                    "Native movement did not emit valid configured segments at both tips");
            h.assertTrue(leftSegments.stream().allMatch(segment -> segment.tinted() && segment.packet().rgb() == 0xB333FF)
                            && rightSegments.stream().allMatch(segment -> segment.tinted() && segment.packet().rgb() == 0x123456),
                    "Nearby tint-capable clients did not receive each tip's own preset or custom RGB");
            assertWhiteFallback(h, olderWingtip, ids, 60);
            assertWhiteFallback(h, olderSync, ids, 160);
            assertTipSeparation(h, leftSegments, rightSegments, 7.5 * 7.5);
            counts[0] = leftSegments.size();
            counts[1] = rightSegments.size();
            left.edit("trailOffsetX", 15.8, "");
            right.edit("trailOffsetZ", -15.4, "");
        });
        h.runAfterDelay(14, () -> {
            var leftAfterEdit = assertOffsetRestart(h, modern.forModule(left.id()), counts[0], "X");
            var rightAfterEdit = assertOffsetRestart(h, modern.forModule(right.id()), counts[1], "Z");
            assertTipSeparation(h, leftAfterEdit, rightAfterEdit, 8.5 * 8.5 + 16 * 16);
            counts[0] = modern.forModule(left.id()).size();
            left.edit("trailOffsetY", 16.45, "");
        });
        h.runAfterDelay(20, () -> {
            var leftAfterEdit = assertOffsetRestart(h, modern.forModule(left.id()), counts[0], "Y");
            assertTipSeparation(h, leftAfterEdit, modern.forModule(right.id()), 8.5 * 8.5 + 2 * 16 * 16);
            counts[0] = modern.forModule(left.id()).size();
            counts[1] = modern.forModule(right.id()).size();
            left.edit("enabled", 0, "");
            pipeline.addLinearAndAngularVelocity(body, new Vector3d(2, 0, 0), new Vector3d(0, 1, 0));
        });
        h.runAfterDelay(27, () -> {
            h.assertTrue(modern.forModule(left.id()).size() == counts[0]
                            && modern.forModule(right.id()).size() > counts[1],
                    "Disabling one tip failed to stop its emission while the other tip kept moving");
            counts[1] = modern.forModule(right.id()).size();
            belowThresholdStart[0] = ModuleDistortionTrail.pose(core, right).center();
            right.edit("trailThreshold", 100, "");
        });
        h.runAfterDelay(33, () -> {
            h.assertTrue(ModuleDistortionTrail.pose(core, right).center().distanceToSqr(belowThresholdStart[0]) > .01
                            && modern.forModule(right.id()).size() == counts[1],
                    "Moving below the configured speed still emitted Wingtip segments");
            right.edit(color + "Rgb", 0, "");
            right.edit("trailThreshold", 0, "");
        });
        h.runAfterDelay(39, () -> {
            var resumed = modern.forModule(right.id());
            h.assertTrue(resumed.size() > counts[1], "Wingtip did not resume after reaching the configured speed");
            h.assertTrue(resumed.subList(0, counts[1]).stream()
                            .allMatch(segment -> segment.tinted() && segment.packet().rgb() == 0x123456)
                            && resumed.subList(counts[1], resumed.size()).stream()
                            .allMatch(segment -> !segment.tinted() && segment.packet().rgb() == WingtipTrailPacket.DEFAULT_RGB),
                    "Returning to white did not preserve older tinted segments and reuse the existing channel");
            h.assertTrue(modern.segments.size() == modern.segments.stream()
                            .map(segment -> Map.entry(segment.tick(), segment.packet().module())).distinct().count(),
                    "Modern client received more than one segment for the same tip and tick");
            h.assertTrue(legacy.segments.isEmpty() && far.segments.isEmpty()
                            && modern.refractions == 0 && legacy.refractions == 0 && far.refractions == 0,
                    "Wingtip emission leaked outside viewing range or used the old refraction payload");
            core.resetForCreative(modern.player);
            h.succeed();
        });
    }

    private static void assertWhiteFallback(GameTestHelper h, WingtipObserver viewer, Set<UUID> ids, int lifetime) {
        h.assertTrue(ids.stream().allMatch(id -> !viewer.forModule(id).isEmpty())
                        && viewer.segments.stream().allMatch(segment -> !segment.tinted()
                            && segment.packet().rgb() == WingtipTrailPacket.DEFAULT_RGB && segment.packet().life() == lifetime),
                "A pre-tint Wingtip client did not receive both tips as white at its supported lifetime " + lifetime);
    }

    private static void assertTipSeparation(GameTestHelper h, List<ObservedSegment> left, List<ObservedSegment> right,
            double expectedSquared) {
        var pair = left.stream().filter(l -> right.stream().anyMatch(r -> r.tick() == l.tick()))
                .findFirst().orElse(null);
        h.assertTrue(pair != null, "Both marked tips never emitted in the same tick");
        var other = right.stream().filter(r -> r.tick() == pair.tick()).findFirst().orElseThrow();
        h.assertTrue(Math.abs(pair.packet().start().distanceToSqr(other.packet().start()) - expectedSquared) < .001
                        && Math.abs(pair.packet().end().distanceToSqr(other.packet().end()) - expectedSquared) < .001,
                "The frozen world segments did not follow the two offset tips");
    }

    private static List<ObservedSegment> assertOffsetRestart(GameTestHelper h, List<ObservedSegment> segments,
            int before, String axis) {
        h.assertTrue(segments.size() > before, "Moving Wingtip did not resume after offset " + axis + " changed");
        var updated = segments.subList(before, segments.size());
        h.assertTrue(updated.stream().map(ObservedSegment::packet)
                        .noneMatch(packet -> packet.start().distanceToSqr(packet.end()) > 64),
                "Editing offset " + axis + " joined the old and new Wingtip positions with a streak");
        return updated;
    }

    private static VirtualModule wingtip(HeartBlockEntity core, BlockPos mark, Direction face, double offsetX) {
        var module = core.modules().add("distortion_trail");
        module.anchors(List.of(ModuleAnchor.create(core, mark, face)));
        module.edit("trailStyle", 1, "");
        module.edit("trailOffset", 5, "");
        module.edit("trailOffsetX", offsetX, "");
        module.edit("trailOffsetY", .45, "");
        module.edit("trailOffsetZ", .6, "");
        module.edit("trailLineWidth", .2, "");
        module.edit("trailOpacity", .7, "");
        module.edit(ModuleFields.WINGTIP_TRAIL_LIFE, 160, "");
        module.edit("trailRange", 48, "");
        return module;
    }

    private record ObservedSegment(long tick, WingtipTrailPacket packet, boolean tinted) {}

    private static final class WingtipObserver implements GameTestListener, AutoCloseable {
        final List<ObservedSegment> segments = new ArrayList<>();
        final ServerPlayer player;
        final EmbeddedChannel channel;
        int refractions;
        boolean closed;

        private WingtipObserver(GameTestHelper h, Vec3 at, boolean staticTrail, boolean synced, boolean tinted, Set<UUID> ids) {
            var level = h.getLevel();
            player = TestActors.creative(level);
            player.setPos(at);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            var refraction = DistortionTrailPacket.TYPE.id();
            var wingtip = WingtipTrailPacket.TYPE.id();
            var tintChannel = WingtipTrailTintPacket.TYPE.id();
            var channels = new HashMap<>(Map.of(refraction, new NetworkChannel(refraction, "50")));
            if (staticTrail) channels.put(wingtip, new NetworkChannel(wingtip, "50"));
            if (synced) {
                var sync = WingtipTrailSyncPacket.TYPE.id();
                channels.put(sync, new NetworkChannel(sync, "53"));
            }
            if (tinted) channels.put(tintChannel, new NetworkChannel(tintChannel, "53"));
            ChannelAttributes.setPayloadSetup(transport, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {
                    if (!(packet instanceof ClientboundCustomPayloadPacket custom)) return;
                    if (custom.payload() instanceof WingtipTrailTintPacket tint) {
                        tint.trail().ifLeft(tip -> observe(tip, true)).ifRight(sync -> observe(sync.segment(), true));
                    } else if (custom.payload() instanceof WingtipTrailSyncPacket sync) {
                        observe(sync.segment(), false);
                    } else if (custom.payload() instanceof WingtipTrailPacket tip) {
                        observe(tip, false);
                    } else if (custom.payload() instanceof DistortionTrailPacket volume && ids.contains(volume.module())) {
                        refractions++;
                    }
                }

                private void observe(WingtipTrailPacket tip, boolean tintedPacket) {
                    if (ids.contains(tip.module())) segments.add(new ObservedSegment(level.getGameTime(), tip, tintedPacket));
                }
            };
            level.players().add(player);
            h.testInfo.addListener(this);
            h.assertTrue(NetworkRegistry.hasChannel(player.connection, wingtip) == staticTrail
                            && NetworkRegistry.hasChannel(player.connection, tintChannel) == tinted,
                    "Fixture did not negotiate the intended optional wingtip payload");
        }

        List<ObservedSegment> forModule(UUID id) {
            return segments.stream().filter(entry -> entry.packet().module().equals(id)).toList();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testAddedForRerun(GameTestInfo original, GameTestInfo retry, GameTestRunner runner) { close(); }
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }

        @Override public void close() {
            if (closed) return;
            closed = true;
            player.serverLevel().players().remove(player);
            channel.finishAndReleaseAll();
        }
    }

 private static ServerPlayer viewer(GameTestHelper h,Vec3 pos,UUID module,List<DistortionTrailPacket> packets){var p=TestActors.creative(h.getLevel());p.setPos(pos);p.connection=new ServerGamePacketListenerImpl(h.getLevel().getServer(),new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(p.getGameProfile(),false)){@Override public void send(Packet<?> packet){if(packet instanceof ClientboundCustomPayloadPacket cp&&cp.payload() instanceof DistortionTrailPacket trail&&trail.module().equals(module))packets.add(trail);}};h.getLevel().players().add(p);return p;}
}
