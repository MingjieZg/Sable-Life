package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;

@GameTestHolder("sablelife_pattern_visual_tests") @PrefixGameTestTemplate(false)
public final class PatternVisualGameTests {
    private static final String SHIELD_SIGNAL = "deployable_shield_test";

    private static HeartBlockEntity core(GameTestHelper h){
        var level=h.getLevel();var pos=h.absolutePos(new BlockPos(3,5,3));
        level.setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());level.setBlockAndUpdate(pos.east(),Blocks.IRON_BLOCK.defaultBlockState());
        var body=SubLevelAssemblyHelper.assembleBlocks(level,pos,List.of(pos,pos.east()),new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY(),pos.getZ()));
        return (HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
    }
    private static VirtualModule effect(HeartBlockEntity core){
        var module=core.modules().add("visual_shockwave");module.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.UP)));
        module.edit("shockShakeEnabled",0,"");module.edit("shockZoomEnabled",0,"");module.edit("shockDistortion",0,"");module.edit("shockBlur",0,"");
        return module;
    }
    @GameTest(template="combat")
    public static void PatternDefaultsVisibilityAndSaveAreBackwardCompatible(GameTestHelper h){
        var m=new VirtualModule("visual_shockwave");
        for (var fresh : List.of(m,VirtualModule.load(m.save()),ModulePreset.create(m.save())))
            h.assertTrue(ModuleColors.packed(fresh,"visualColor")==0x166CCFF
                    && ModuleColors.packed(fresh,"filterColor")==3,"New pattern or filter color changed");
        var legacy=m.save();
        legacy.getCompound("Settings").remove("visualColorRgb");
        h.assertTrue(ModuleColors.packed(VirtualModule.load(legacy),"visualColor")==2,"Legacy blue changed");
        m.edit("visualColorRgb",1,"12,34,56");
        h.assertTrue(ModuleColors.packed(VirtualModule.load(m.save()),"visualColor")==0x10C2238,"Custom RGB changed");
        h.assertTrue(m.value("shockPattern")==0&&!SurfaceFieldSettings.visible(m,"visualSize"),"Old default became a world pattern");
        for(int pattern=2;pattern<=20;pattern++){
            if(pattern==14)continue;
            if(pattern>=9 && pattern<=11)continue;
            h.assertTrue(m.edit("shockPattern",pattern,""),"New choice rejected: "+pattern);
            h.assertTrue(SurfaceFieldSettings.visible(m,"visualColor")&&SurfaceFieldSettings.visible(m,"visualTime")
                    &&!SurfaceFieldSettings.visible(m,"shockRadius")&&!SurfaceFieldSettings.visible(m,"shockRadialTime"),"Wrong pattern controls visible");
            h.assertTrue(SurfaceFieldSettings.visible(m,"visualSymbol")== (pattern==8),"Symbol selector shown for another pattern");
            m.edit("visualSize",3.5,"");m.edit("visualTime",73,"");m.edit("visualSpeed",2.5,"");m.edit("visualPlacement",1,"");
            m.edit("visualColorRgb",1,"");m.edit("visualColorRed",210,"");
            for(var loaded:List.of(VirtualModule.load(m.save()),ModulePreset.create(m.save())))
                h.assertTrue(loaded.value("shockPattern")== (pattern==16?9:pattern) && loaded.value("visualTime")==73&&loaded.value("visualSize")==3.5
                        &&loaded.value("visualColorRed")==210&&loaded.value("visualPlacement")==1,"Saved pattern settings changed");
        }
        m.edit("shockContact",1,"");h.assertTrue(!SurfaceFieldSettings.visible(m,"visualPlacement")&&!SurfaceFieldSettings.visible(m,"visualStart"),"Contact exposed ignored settings");
        m.edit("shockWaveEnabled",0,"");h.assertTrue(!SurfaceFieldSettings.visible(m,"visualColor")&&!SurfaceFieldSettings.visible(m,"visualSymbol"),"Disabled visuals exposed settings");
        m.edit("shockPattern",21,"");m.edit("visualSymbol",6,"");m.edit("visualTime",1201,"");
        h.assertTrue(m.value("shockPattern")==20&&m.value("visualSymbol")==5&&m.value("visualTime")==1200
                &&!m.edit("visualSize",Double.NaN,""),"Field limits were not enforced");
        h.succeed();
    }
    @GameTest(template="combat")
    public static void EveryPatternHasAValidatedWireRoundTripAndStableContactPlacement(GameTestHelper h){
        var core=core(h);var m=effect(core);
        for(int pattern=2;pattern<=20;pattern++){
            if(pattern==14)continue;
            if(pattern>=9 && pattern<=11)continue;
            m.edit("shockPattern",pattern,"");m.edit("visualSymbol",pattern%6,"");
            var p=PatternVisual.create(core,m,null);
            h.assertTrue(p.valid()&&p.pattern()==pattern-2&&p.follow()&&Math.abs(p.normal().dot(p.up()))<1E-6,"Invalid emission frame");
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
            try{PatternVisual.CODEC.encode(buf,p);h.assertTrue(p.equals(PatternVisual.CODEC.decode(buf))&&buf.readableBytes()==0,"Pattern codec mismatch");}
            finally{buf.release();}
            var contact=new Vec3(8,10,12);var fixed=PatternVisual.create(core,m,contact);
            h.assertTrue(!fixed.follow()&&fixed.point().distanceTo(contact)<.03,"Contact followed a moving part");
            var screen=ModuleShockwave.packet(core,m);
            h.assertTrue(screen.valid()&&screen.pattern()==0&&screen.distortion()==0&&screen.blur()==0,"World pattern became unwanted screen distortion");
        }
        h.succeed();
    }
    @GameTest(template="combat",batch="sphere_preview")
    public static void sphericalShieldPreviewRouting(GameTestHelper h){
        var core=core(h);
        GameTestCoreTicks.whenReady(h,core,()->{
            var m=effect(core);
            m.edit("shockPattern",20,"");
            m.edit("sphereArc",360,"");
            var modern=ShieldObserver.create(h,core,true);
            var older=ShieldObserver.create(h,core,false);
            h.assertTrue(ModuleShockwave.preview(modern.player,core,m) && modern.spheres.size()==1
                    && modern.spheres.getFirst().shape().arc()==360 && modern.domes==0,"Missing or duplicate sphere");
            h.assertTrue(ModuleShockwave.preview(older.player,core,m) && older.spheres.isEmpty()
                    && older.domes==1,"Expected a single legacy dome");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="trail_preview")
    public static void modelTrailPreviewRouting(GameTestHelper h){
        var core=core(h);
        GameTestCoreTicks.whenReady(h,core,()->{
            var m=effect(core);
            m.edit("shockPattern",17,"");
            var modern=ShieldObserver.create(h,core,true);
            var legacy=ShieldObserver.create(h,core,false);
            for(int scope=0;scope<2;scope++){
                m.edit("visualTrailScope",scope,"");
                h.assertTrue(ModuleShockwave.preview(modern.player,core,m)&&modern.trails.size()==scope+1
                        &&modern.trails.getLast().bodies().equals(List.of(m.anchors().getFirst().bodyId())),"Wrong trail payload");
                h.assertTrue(ModuleShockwave.preview(legacy.player,core,m)&&legacy.trails.isEmpty(),"New packet sent to legacy client");
            }
            h.succeed();
        });
    }
    @GameTest(template="combat")
    public static void modelTrailScopeAndNetworkLimits(GameTestHelper h){
        var core=core(h);
        var m=effect(core);
        m.edit("shockPattern",17,"");
        var old=m.save();old.getCompound("Settings").remove("visualTrailScope");
        h.assertTrue(VirtualModule.load(old).value("visualTrailScope")==0,"Default scope changed");
        m.edit("visualTrailScope",1,"");
        h.assertTrue(VirtualModule.load(m.save()).value("visualTrailScope")==1&&SurfaceFieldSettings.visible(m,"visualTrailScope"),"Mark scope lost");
        var fx=PatternVisual.create(core,m,null);
        var ids=new ArrayList<UUID>();
        ids.add(fx.anchor().bodyId());
        while(ids.size()<ModelTrail.LIMIT)ids.add(UUID.randomUUID());
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            for(var selected:List.of(List.of(ids.getFirst()),ids)){
                var p=new ModelTrail(fx,selected);
                ModelTrail.CODEC.encode(buf,p);
                h.assertTrue(ModelTrail.CODEC.decode(buf).equals(p)&&buf.readableBytes()==0,"Trail codec mismatch");
            }
            for(int n:new int[]{0,129,-1}){
                PatternVisual.CODEC.encode(buf,fx);buf.writeVarInt(n);
                try{ModelTrail.CODEC.decode(buf);h.fail("Bad body count accepted");}
                catch(IllegalArgumentException expected){}
            }
        }finally{buf.release();}
        m.edit("shockPattern",16,"");
        h.assertTrue(!SurfaceFieldSettings.visible(m,"visualTrailScope"),"Trail controls leaked");
        h.succeed();
    }
    @GameTest(template="combat")
    public static void rayEndpointsSurviveReload(GameTestHelper h){
        var core=core(h);var m=effect(core);
        var start=m.anchors().getFirst();
        var end=ModuleAnchor.create(core,core.getBlockPos(),Direction.UP);
        m.anchors(List.of(start,end));
        for(int pattern:new int[]{18,19})for(int placement:new int[]{0,1}){
            m.edit("shockPattern",pattern,"");m.edit("visualPlacement",placement,"");
            var restored=VirtualModule.load(m.save());
            h.assertTrue(restored.anchors().equals(m.anchors()),"Lost endpoint");
            var p=PatternVisual.create(core,restored,null);
            var body=start.body(core);
            var a=ModuleHealthBar.localPoint(start,body,0);
            var b=ModuleHealthBar.localPoint(end,body,0);
            var tip=(p.follow()?a:p.point()).add(p.normal().scale(3*p.size()));
            h.assertTrue(p.valid()&&tip.distanceTo(p.follow()?b:body.logicalPose().transformPosition(b))<.0001,"Wrong endpoint");
        }
        h.succeed();
    }
    @GameTest(template="combat",batch="pattern_broadcast")
    public static void WorldOnlyPatternsEmitThroughRealTriggersAndPreview(GameTestHelper h){
        var core=core(h);var m=effect(core);m.edit("shockPattern",8,"");m.edit("visualSymbol",1,"");
        var player=TestActors.creative(h.getLevel());player.setPos(ModuleArena.corePosition(core));
        var sent=new ArrayList<PatternVisual>();
        player.connection=new ServerGamePacketListenerImpl(h.getLevel().getServer(),new Connection(PacketFlow.SERVERBOUND),player,CommonListenerCookie.createInitial(player.getGameProfile(),false)){
            @Override public void send(Packet<?> packet){if(packet instanceof ClientboundCustomPayloadPacket custom&&custom.payload() instanceof PatternVisual visual)sent.add(visual);}
        };
        h.getLevel().players().add(player);
        try{
            h.assertTrue(ModuleShockwave.preview(player,core,m)&&sent.size()==1&&sent.getFirst().symbol()==1,"Pattern preview did not emit");
            core.tryActivate(player);h.assertTrue(core.health().state()==HeartState.ALIVE,"Fixture did not activate");
            core.modules().tick(core);h.assertTrue(sent.size()==2,"World-only trigger emitted no visual");
            core.modules().tick(core);h.assertTrue(sent.size()==2,"Same-tick trigger duplicated the visual");
            m.edit("enabled",0,"");core.modules().tick(core);h.assertTrue(sent.size()==2,"Disabled module emitted");
        }finally{h.getLevel().players().remove(player);}
        h.succeed();
    }
    @GameTest(template="combat")
    public static void GeometryIsFiniteBoundedAnimatedAndExpires(GameTestHelper h){
        for(int pattern=0;pattern<6;pattern++)for(double size:new double[]{.1,2,32})for(double speed:new double[]{.1,1,8}){
            var lines=PatternGeometry.strokes(pattern,35,60,speed,size);
            h.assertTrue(!lines.isEmpty()&&lines.size()<=512,"Empty/unbounded geometry: "+pattern+" "+speed);
            for(var line:lines)h.assertTrue(Double.isFinite(line.a().lengthSqr())&&Double.isFinite(line.b().lengthSqr())
                    &&line.width()>0&&line.alpha()>0&&line.alpha()<=1,"Invalid geometry vertex");
            h.assertTrue(PatternGeometry.strokes(pattern,60,60,speed,size).isEmpty(),"Expired geometry remained");
            if(pattern!=4)h.assertTrue(!lines.equals(PatternGeometry.strokes(pattern,30.23,60,speed,size)),"Animation did not advance: "+pattern);
        }
        h.assertTrue(PatternGeometry.strokes(99,1,60,1,2).isEmpty()&&PatternGeometry.strokes(0,Double.NaN,60,1,2).isEmpty(),"Invalid geometry input accepted");
        h.succeed();
    }
    @GameTest(template="combat")
    public static void EmissionFrameFollowsEveryFaceIncludingPartRoll(GameTestHelper h){
        var c=core(h);var m=effect(c);m.edit("shockPattern",3,"");m.edit("visualStart",3,"");
        var body=m.anchors().getFirst().body(c);
        body.logicalPose().position().add(4,2,3);
        body.logicalPose().orientation().rotateXYZ(.4,.7,1.1);
        for(var face:Direction.values()){
            var a=ModuleAnchor.create(c,c.getBlockPos().east(),face);m.anchors(List.of(a));
            var p=PatternVisual.create(c,m,null);
            var local=ModuleHealthBar.localPoint(a,body,3);
            var n=Vec3.atLowerCornerOf(face.getNormal());
            var r=n.cross(Math.abs(n.y)>.9?new Vec3(0,0,1):new Vec3(0,1,0)).normalize();
            var expected=body.logicalPose().transformPosition(local);
            var up=body.logicalPose().transformPosition(local.add(n.cross(r))).subtract(expected).normalize();
            h.assertTrue(p.valid()&&p.point().distanceTo(expected)<1E-7&&p.up().distanceTo(up)<1E-7,"Rolled face lost emission frame: "+face);
        }
        h.succeed();
    }
    @GameTest(template="combat")
    public static void MalformedVisualPacketsAreRejected(GameTestHelper h){
        var c=core(h);var m=effect(c);m.edit("shockPattern",2,"");var p=PatternVisual.create(c,m,null);
        h.assertTrue(!new PatternVisual(p.dimension(),p.id(),p.anchor(),p.point(),p.normal(),p.normal(),p.startDistance(),p.size(),p.speed(),p.duration(),p.rgb(),p.pattern(),p.symbol(),p.follow(),p.range()).valid(),"Parallel orientation axes accepted");
        h.assertTrue(!new PatternVisual(p.dimension(),p.id(),p.anchor(),p.point(),p.normal(),p.up(),p.startDistance(),Float.NaN,p.speed(),p.duration(),p.rgb(),p.pattern(),p.symbol(),p.follow(),p.range()).valid(),"NaN size accepted");
        h.assertTrue(!new PatternVisual(p.dimension(),p.id(),p.anchor(),p.point(),p.normal(),p.up(),p.startDistance(),p.size(),p.speed(),1201,p.rgb(),p.pattern(),p.symbol(),p.follow(),p.range()).valid(),"Unbounded lifetime accepted");
        h.assertTrue(!new PatternVisual(p.dimension(),p.id(),p.anchor(),p.point(),p.normal(),p.up(),p.startDistance(),p.size(),p.speed(),p.duration(),p.rgb(),8,p.symbol(),p.follow(),p.range()).valid(),"Unknown pattern accepted");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "deployable_shield_data")
    public static void ShieldChoiceAppendsWithoutChangingOldSettings(GameTestHelper h) {
        var choices = ModuleFields.forType("visual_shockwave").stream()
                .filter(field -> field.key().equals("shockPattern")).findFirst().orElseThrow().choices();
        h.assertTrue(choices.equals(List.of("shock_ring", "shock_radial", "visual_gather", "visual_mechanical",
                "visual_shield", "visual_jet", "visual_fissures", "visual_echo", "visual_symbols", "visual_deployable_shield", "visual_sprite", "visual_heat",
                "visual_flare", "visual_vortex", "off", "visual_diamond", "visual_barrier", "visual_afterimage", "visual_arc", "visual_beam", "visual_dome"))
                && ShieldVisualPacket.MODULE_PATTERN == 9 && ShieldVisualPacket.GEOMETRY_PATTERN == 7
                && PatternVisual.PATTERNS == 19, "A legacy saved choice or wire index moved");

        var module = new VirtualModule("visual_shockwave");
        h.assertTrue(!module.edit("shockPattern",14,""),"Retired pattern accepted");
        var retired=module.save();
        retired.getCompound("Settings").putDouble("shockPattern",14);
        h.assertTrue(VirtualModule.load(retired).value("shockWaveEnabled")==0
                && PatternGeometry.strokes(12,10,40,1,1).isEmpty(),"Retired pattern rendered");
        module.edit("shockPattern", 4, "");
        module.edit("shockContact", 1, "");
        module.edit("shockMode", 1, "");
        var migrated = VirtualModule.load(module.save());
        h.assertTrue(migrated.value("shockPattern") == 4 && migrated.value("shockContact") == 1
                && migrated.value("shockMode") == 1, "Legacy Shield Fracture settings changed");

        h.assertTrue(migrated.edit("shockPattern", 9, ""), "Deployable Shield choice was rejected");
        for (var field : List.of("shockContact", "contactDirection", "contactDistance", "contactCooldown", "shockMode", "shockInterval")) {
            h.assertTrue(!SurfaceFieldSettings.visible(migrated, field), "Deployable Shield exposed " + field);
        }
        h.assertTrue(SurfaceFieldSettings.visible(migrated, "visualPlacement") && SurfaceFieldSettings.visible(migrated, "visualStart"),
                "A retained Contact setting hid the shield Placement fields");
        for (var restored : List.of(VirtualModule.load(migrated.save()), ModulePreset.create(migrated.save()))) {
            h.assertTrue(restored.value("shockPattern") == 9
                    && restored.value("shockContact") == 1 && restored.value("shockMode") == 1,
                    "Saving a Deployable Shield lost its mode or legacy hidden settings");
        }
        migrated.edit("shockPattern", 4, "");
        h.assertTrue(SurfaceFieldSettings.visible(migrated, "shockContact"),
                "Switching back to Shield Fracture left its controls hidden");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "deployable_shield_wire")
    public static void ShieldPacketRoundTripsAndRejectsMalformedPayloads(GameTestHelper h) {
        var core = core(h);
        var module = effect(core);
        module.edit("shockPattern", 9, "");
        var saved = module.save();
        var settings = saved.getCompound("Settings");
        for (String key : List.of("shieldLayout","shieldWidth","shieldHeight","shieldCell","shieldExpansion"))
            settings.remove(key);
        settings.putDouble("visualSize",7.5);
        var migrated=VirtualModule.load(VirtualModule.load(saved).save());
        h.assertTrue(ShieldGrid.from(migrated)==null && migrated.value("visualSize")==7.5
                && SurfaceFieldSettings.visible(migrated,"visualSize") && !SurfaceFieldSettings.visible(migrated,"shieldWidth"),"Legacy round layout");
        h.assertTrue(ShieldGrid.from(module).equals(new ShieldGrid(4,4,.5f,ShieldGrid.Expansion.RADIAL))
                && !SurfaceFieldSettings.visible(module,"visualSize") && SurfaceFieldSettings.visible(module,"shieldWidth"),"Grid defaults");
        h.assertTrue(module.edit("shieldWidth",64,"") && module.edit("shieldHeight",1,"")
                && module.edit("shieldCell",.1,"") && module.edit("shieldExpansion",3,"")
                && !module.edit("shieldWidth",65,"") && !module.edit("shieldExpansion",4,"")
                && !module.edit("shieldCell",Double.NaN,""),"Grid limits");
        var dome = VirtualModule.load(module.save());
        dome.edit("shockPattern",20,"");
        h.assertTrue(!dome.legacyDome() && SurfaceFieldSettings.visible(dome,"sphereRadius")
                && !SurfaceFieldSettings.visible(dome,"visualSize"),"Sphere fields");
        h.assertTrue(dome.edit("sphereRadius",32,"") && dome.edit("sphereArc",360,"") && dome.edit("sphereCell",.1,"")
                && !dome.edit("sphereArc",361,"") && !dome.edit("sphereRadius",0,"")
                && !dome.edit("sphereCell",Double.NaN,""),"Sphere bounds");
        dome=VirtualModule.load(dome.save());
        var ball=new SphericalShield.Packet(PatternVisual.create(core,dome,null),SphericalShield.from(dome));
        h.assertTrue(ball.visual().size()==32 && ball.visual().pattern()==18 && ball.shape().arc()==360,"Sphere reload");
        var wire=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            for(var phase:ShieldVisualPacket.Phase.values()){
                var state=new SphericalShield.State(ball,phase);
                SphericalShield.State.CODEC.encode(wire,state);
                h.assertTrue(state.equals(SphericalShield.State.CODEC.decode(wire)) && !wire.isReadable(),"Sphere state wire");
                wire.clear();
            }
            SphericalShield.Packet.CODEC.encode(wire,ball);
            h.assertTrue(ball.equals(SphericalShield.Packet.CODEC.decode(wire)) && !wire.isReadable(),"Sphere codec");
            wire.clear();
            SphericalShield.Packet.CODEC.encode(wire,ball);
            wire.setFloat(wire.writerIndex()-8,Float.NaN);
            boolean malformed=false;
            try { SphericalShield.Packet.CODEC.decode(wire); } catch(IllegalArgumentException ex){ malformed=true; }
            h.assertTrue(malformed,"Invalid sphere angle");
        } finally { wire.release(); }
        settings.putDouble("shockPattern",16);
        settings.remove("shieldGlow");
        var barrier=VirtualModule.load(VirtualModule.load(saved).save());
        h.assertTrue(barrier.value("shockPattern")==9 && barrier.value("shieldLayout")==1
                && barrier.value("visualSize")==7.5 && barrier.value("shieldGlow")==1
                && SurfaceFieldSettings.visible(barrier,"shieldGlow")
                && PatternVisual.create(core,barrier,null).animatedShield(),"Legacy barrier migration");
        for(var shield: List.of(barrier,dome,module)){
            h.assertTrue(SurfaceFieldSettings.visible(shield,"shieldGlow") && shield.edit("shieldGlow",0,""),"Glow toggle");
            var restored=VirtualModule.load(shield.save());
            h.assertTrue(restored.value("shieldGlow")==0 && !PatternVisual.create(core,restored,null).animatedShield(),"Glow off reload");
        }
        settings.putDouble("shockPattern",20);
        for(String key:List.of("sphereRadius","sphereArc","sphereCell"))settings.remove(key);
        var oldDome=VirtualModule.load(VirtualModule.load(saved).save());
        h.assertTrue(!oldDome.legacyDome() && oldDome.value("sphereRadius")==7.5,"Old dome lost");
        h.assertTrue(oldDome.edit("sphereArc",270,"") && !VirtualModule.load(oldDome.save()).legacyDome(),"Dome upgrade");
        var grid=ShieldGrid.from(VirtualModule.load(module.save()));
        h.assertTrue(grid.equals(new ShieldGrid(64,1,.1f,ShieldGrid.Expansion.BOTTOM_UP)),"Grid reload");
        var visual = PatternVisual.create(core, module, null);
        h.assertTrue(visual.pattern() == 7 && visual.valid() && ShieldVisualPacket.LEASE_TICKS == 35, "Wrong new effect index or lease");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            for (var phase : List.of(ShieldVisualPacket.Phase.HOLD, ShieldVisualPacket.Phase.CLOSE,
                    ShieldVisualPacket.Phase.PREVIEW, ShieldVisualPacket.Phase.SYNC)) {
                buffer.clear();
                var packet = new ShieldVisualPacket(visual, phase);
                ShieldVisualPacket.CODEC.encode(buffer, packet);
                var restored = ShieldVisualPacket.CODEC.decode(buffer);
                h.assertTrue(restored.valid() && packet.equals(restored) && !buffer.isReadable(), "Broken shield codec for " + phase);
                buffer.clear();
                var extended = new ShieldGrid.Packet(packet,grid);
                ShieldGrid.Packet.CODEC.encode(buffer,extended);
                h.assertTrue(extended.equals(ShieldGrid.Packet.CODEC.decode(buffer)) && !buffer.isReadable(),"Grid wire");
                buffer.clear();
                ShieldGrid.Packet.CODEC.encode(buffer,extended);
                buffer.setFloat(buffer.writerIndex()-13,Float.NaN);
                boolean invalid=false;
                try { ShieldGrid.Packet.CODEC.decode(buffer); } catch (IllegalArgumentException ex) { invalid=true; }
                h.assertTrue(invalid,"Invalid width accepted");
            }
            var malformed = new PatternVisual(visual.dimension(), visual.id(), visual.anchor(), visual.point(), visual.normal(),
                    visual.normal(), visual.startDistance(), Float.NaN, visual.speed(), 1201, visual.rgb(), 7, visual.symbol(),
                    visual.follow(), visual.range());
            buffer.clear();
            ShieldVisualPacket.CODEC.encode(buffer, new ShieldVisualPacket(malformed, ShieldVisualPacket.Phase.HOLD));
            h.assertTrue(!ShieldVisualPacket.CODEC.decode(buffer).valid(), "Malformed shield passed validation after wire decode");

            module.edit("shockPattern", 4, "");
            var legacy = PatternVisual.create(core, module, null);
            h.assertTrue(legacy.valid() && !new ShieldVisualPacket(legacy, ShieldVisualPacket.Phase.HOLD).valid(),
                    "A legacy pattern was accepted as a held shield");
            buffer.clear();
            PatternVisual.CODEC.encode(buffer, visual);
            buffer.writeVarInt(ShieldVisualPacket.Phase.values().length);
            boolean rejected = false;
            try { ShieldVisualPacket.CODEC.decode(buffer); }
            catch (IndexOutOfBoundsException | io.netty.handler.codec.DecoderException expected) { rejected = true; }
            h.assertTrue(rejected, "Unknown shield phase decoded successfully");
        } finally {
            buffer.release();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "deployable_shield_lifetime", timeoutTicks = 65)
    public static void ShieldUsesItsTriggerAndNegotiatedPersistentVisuals(GameTestHelper h) {
        var core = core(h);
        GameTestCoreTicks.whenReady(h, core, () -> checkShield(h, core,false));
    }

    @GameTest(template="combat", batch="sphere_lifetime", timeoutTicks=65)
    public static void sphereLifetime(GameTestHelper h){
        var core=core(h);
        GameTestCoreTicks.whenReady(h,core,()->checkShield(h,core,true));
    }

    private static void checkShield(GameTestHelper h, HeartBlockEntity core,boolean sphere) {
        var module = effect(core);
        module.edit("shockPattern", 9, "");
        module.edit("visualTime", 2, "");
        module.edit("shockContact", 1, "");
        module.edit("shockMode", 1, "");
        if(sphere){
            module.edit("shockPattern",20,"");
            h.assertTrue(!SphericalShield.held(module),"Contact should stay timed");
            module.edit("shockContact",0,"");
            h.assertTrue(!SphericalShield.held(module),"Repeat should stay timed");
            module.edit("shockMode",0,"");
            h.assertTrue(SphericalShield.held(module),"Sphere should deploy");
        }
        int output = core.wireless().add();
        core.wireless().channel(output).set(0, 1);
        core.wireless().channel(output).set(6, 3);
        module.edit("trigger", 2, "");
        module.edit("channel", output + 1, "");
        var viewer = ShieldObserver.create(h, core, true);
        var late = ShieldObserver.create(h, core, true);
        var legacy = ShieldObserver.create(h, core, false);
        late.player.setPos(ModuleArena.corePosition(core).add(200, 0, 0));
        h.assertTrue(ModuleShockwave.preview(viewer.player, core, module) && viewer.count(ShieldVisualPacket.Phase.PREVIEW) == 1
                && viewer.count(ShieldVisualPacket.Phase.HOLD) == 0, "Editor preview opened a persistent runtime shield");
        ModuleShockwave.preview(legacy.player, core, module);
        core.tryActivate(viewer.player);
        h.assertTrue(core.operational(), "Shield fixture did not activate");
        h.runAfterDelay(4, () -> {
            h.assertTrue(viewer.count(ShieldVisualPacket.Phase.HOLD) == 0, "An unpowered shield opened");
            core.wireless().programOutputs(SHIELD_SIGNAL, Map.of(output, 15));
        });
        h.runAfterDelay(8, () -> {
            h.assertTrue(viewer.count(ShieldVisualPacket.Phase.HOLD) == 1 && late.packets.isEmpty(), "Shield failed to open or ignored range");
            h.assertTrue(ModuleArmor.damage(core, core.getBlockPos(), 20) == 20, "The shield effect changed damage");
        });
        h.runAfterDelay(15, () -> late.player.setPos(ModuleArena.corePosition(core)));
        h.runAfterDelay(25, () -> {
            h.assertTrue(viewer.count(ShieldVisualPacket.Phase.HOLD) >= 2 && late.count(ShieldVisualPacket.Phase.SYNC) == 1,
                    "A short Preview duration expired the held shield or a late player missed Sync");
            var id = viewer.first(ShieldVisualPacket.Phase.HOLD).visual().id();
            h.assertTrue(late.first(ShieldVisualPacket.Phase.SYNC).visual().id().equals(id), "Late Sync changed the effect identity");
            core.wireless().programOutputs(SHIELD_SIGNAL, Map.of());
        });
        h.runAfterDelay(28, () -> {
            h.assertTrue(viewer.count(ShieldVisualPacket.Phase.CLOSE) == 1 && late.count(ShieldVisualPacket.Phase.CLOSE) == 1,
                    "Trigger OFF failed to close the held shield");
            h.assertTrue(viewer.first(ShieldVisualPacket.Phase.CLOSE).visual().id().equals(viewer.first(ShieldVisualPacket.Phase.HOLD).visual().id()),
                    "Closing updated a different shield");
            core.wireless().programOutputs(SHIELD_SIGNAL, Map.of(output, 15));
        });
        h.runAfterDelay(32, () -> {
            var heldIds = viewer.packets.stream().filter(packet -> packet.phase() == ShieldVisualPacket.Phase.HOLD)
                    .map(packet -> packet.visual().id()).distinct().toList();
            h.assertTrue(viewer.packets.getLast().phase() == ShieldVisualPacket.Phase.HOLD && heldIds.size() == 1,
                    "A re-open replaced a live collapse with an unrelated effect");
            h.assertTrue(legacy.packets.isEmpty() && legacy.leaks == 0 && viewer.leaks == 0,
                    "Deployable Shield used an unnegotiated or legacy world payload");
            h.assertTrue(core.resetForCreative(viewer.player), "Could not release the reopened shield");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="attached_sprite_data")
    public static void spriteSettingsAndWire(GameTestHelper h) {
        var m=effect(core(h));
        h.assertTrue(!SurfaceFieldSettings.visible(m,"spriteTexture"),"Legacy pattern exposed sprite controls");
        m.edit("shockPattern",10,"");
        m.edit("spriteTexture",SpriteVisual.CUSTOM,"");
        m.edit("spriteSize",1.75,"");
        var legacy=m.save();
        legacy.getCompound("Settings").remove("spriteHeight");
        var migrated=VirtualModule.load(legacy);
        h.assertTrue(migrated.value("spriteHeight")==1.75 && VirtualModule.load(migrated.save()).value("spriteHeight")==1.75,"Legacy square lost");
        m.edit("spriteHeight",.25,"");
        for (String builtin : SpriteVisual.BUILTINS)
            h.assertTrue(m.edit("spriteId",1,builtin) && SpriteVisual.selectedTexture(m).equals(builtin),"Built-in selection");
        h.assertTrue(!m.edit("spriteId",1,"bad:../id") && m.edit("spriteId",1,"minecraft:heart")
                && m.value("spriteTexture")==SpriteVisual.CUSTOM,"Library selection");
        m.edit("spriteX",-.375,"");
        m.edit("spriteRoll",45,"");
        m.edit("spriteAnimation",1,"");
        m.edit("spritePeriod",4,"");
        String id="demo:eyes/"+"x".repeat(70);
        h.assertTrue(SurfaceFieldSettings.visible(m,"spriteId") && SurfaceFieldSettings.visible(m,"spritePeriod")
                && !SurfaceFieldSettings.visible(m,"shockContact") && !SurfaceFieldSettings.visible(m,"visualPlacement")
                && !SurfaceFieldSettings.visible(m,"visualTime"),"Attached mode fields incorrect");
        h.assertTrue(m.edit("spriteId",0,id),"Maximum ID rejected");
        for (var invalid : List.of(id+"x","file:/abc","x:../foo","https://example.com","a:bad.png","a:x//y","A:name"))
            h.assertTrue(!m.edit("spriteId",0,invalid) && m.text("spriteId").equals(id),"Invalid ID overwrote saved setting");
        for (var copy : List.of(VirtualModule.load(m.save()),ModulePreset.create(m.save()))) {
            h.assertTrue(copy.text("spriteId").equals(id) && copy.value("spriteSize")==1.75 && copy.value("spriteHeight")==.25 && copy.value("spriteX")==-.375 && copy.value("spritePeriod")==4
                    && copy.value("shockPattern")==10,"Sprite lost during save or preset copy");
        }
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            var edit=new ModuleNetworking.Action(1,2,m.id(),"edit","spriteId",0,id);
            ModuleNetworking.Action.CODEC.encode(buf,edit);
            h.assertTrue(edit.equals(ModuleNetworking.Action.CODEC.decode(buf)),"Texture edit wire mismatch");
            for (var phase : SpriteVisual.Phase.values()) {
                var v=SpriteVisual.create(h.getLevel().dimension().location(),m.id(),m,phase);
                var rect=new SpriteVisual.Rectangle(v,.25F);
                SpriteVisual.Rectangle.CODEC.encode(buf,rect);
                h.assertTrue(rect.equals(SpriteVisual.Rectangle.CODEC.decode(buf)) && buf.readableBytes()==0,"Rectangle wire");
                SpriteVisual.CODEC.encode(buf,v);
                h.assertTrue(v.valid() && v.texture().equals(id) && v.period()==4 && v.roll()==45
                        && v.equals(SpriteVisual.CODEC.decode(buf)) && buf.readableBytes()==0,"Invalid sprite payload");
            }
            boolean rejected=false;
            try { ModuleNetworking.Action.CODEC.encode(buf,new ModuleNetworking.Action(1,2,m.id(),"edit","spriteId",0,id+"z")); }
            catch (io.netty.handler.codec.EncoderException expected) { rejected=true; }
            h.assertTrue(rejected,"Oversized sprite ID sent");
            buf.clear();
            String max="0.050000000000000000|"+id;
            var layout=new ModuleNetworking.Action(1,2,m.id(),"edit",SpriteVisual.EDIT,8,max);
            ModuleNetworking.Action.CODEC.encode(buf,layout);
            h.assertTrue(layout.equals(ModuleNetworking.Action.CODEC.decode(buf)) && m.edit(SpriteVisual.EDIT,8,max),"Layout limit");
            for (String bad : List.of("NaN|minecraft:heart","9|minecraft:heart",".4|a:../x","0.05|",max+"x"))
                h.assertTrue(!m.edit(SpriteVisual.EDIT,1,bad) && m.value("spriteSize")==8 && m.value("spriteHeight")==.05
                    && m.text("spriteId").equals(id),"Invalid layout changed dimensions");
            rejected=false;
            try { ModuleNetworking.Action.CODEC.encode(buf,new ModuleNetworking.Action(1,2,m.id(),"edit",SpriteVisual.EDIT,8,max+"x")); }
            catch (io.netty.handler.codec.EncoderException expected) { rejected=true; }
            h.assertTrue(rejected,"Oversized layout sent");
        } finally { buf.release(); }
        m.edit("shockPattern",9,"");
        h.assertTrue(!SurfaceFieldSettings.visible(m,"spriteId") && m.text("spriteId").equals(id),"Switch lost hidden ID");
        h.succeed();
    }

    @GameTest(template="combat",batch="attached_sprite_audience",timeoutTicks=95)
    public static void heldSpriteLifecycle(GameTestHelper h) {
        var core=core(h);
        GameTestCoreTicks.whenReady(h, core, () -> checkSprite(h, core));
    }

    private static void checkSprite(GameTestHelper h, HeartBlockEntity core) {
        var m=effect(core);
        m.edit("shockPattern",10,"");
        m.edit("trigger",0,"");
        m.edit("shockContact",1,"");
        var viewer=ShieldObserver.create(h,core,true);
        var legacy=ShieldObserver.create(h,core,false);
        h.assertTrue(ModuleShockwave.preview(viewer.player,core,m) && viewer.sprites.size()==1
                && viewer.sprites.getFirst().phase()==SpriteVisual.Phase.PREVIEW,"Sprite preview missing");
        core.tryActivate(viewer.player);
        h.runAfterDelay(12,()-> {
            h.assertTrue(viewer.sprites.size()==2 && viewer.sprites.getLast().phase()==SpriteVisual.Phase.HOLD,
                    "Missing or repeated sprite hold "+viewer.sprites);
            viewer.player.setPos(ModuleArena.corePosition(core).add(120,0,0));
        });
        h.runAfterDelay(21,()-> {
            h.assertTrue(viewer.sprites.getLast().phase()==SpriteVisual.Phase.CLOSE,"Range exit retained sprite");
            viewer.player.setPos(ModuleArena.corePosition(core));
        });
        h.runAfterDelay(55,()-> {
            h.assertTrue(viewer.sprites.size()==5 && viewer.sprites.getLast().phase()==SpriteVisual.Phase.HOLD
                    && viewer.sprites.getLast().id().equals(viewer.sprites.get(1).id()),"Sprite lease not refreshed");
            m.edit("enabled",0,"");
        });
        h.runAfterDelay(59,()-> {
            h.assertTrue(viewer.sprites.getLast().phase()==SpriteVisual.Phase.CLOSE && legacy.sprites.isEmpty(),
                    "Disabled sprite did not close or leaked to legacy client");
            h.assertTrue(core.resetForCreative(viewer.player), "Could not release the sprite fixture");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="heat_haze",timeoutTicks=90)
    public static void heatHazeLease(GameTestHelper h) {
        var core=core(h);
        var m=effect(core);
        m.edit("shockPattern",HeatHaze.PATTERN,"");
        m.edit("trigger",0,"");
        m.edit("shockDistortion",.6,"");
        m.edit("visualSize",3,"");
        var old=m.save();
        for(String k:List.of("heatWidth","heatHeight","heatDepth"))old.getCompound("Settings").remove(k);
        var upgraded=VirtualModule.load(VirtualModule.load(old).save());
        h.assertTrue(upgraded.value("heatHeight")==3 && upgraded.value("heatWidth")==2.52
                && upgraded.value("heatDepth")==2.52,"Legacy heat dimensions");
        m.edit("heatWidth",32,"");m.edit("heatHeight",3,"");m.edit("heatDepth",.1,"");
        var restored=VirtualModule.load(m.save());
        h.assertTrue(restored.value("heatWidth")==32 && restored.value("heatHeight")==3 && restored.value("heatDepth")==.1
                && !m.edit("heatWidth",Double.NaN,""),"Independent heat dimensions");
        m.edit("visualSpeed",2,"");
        h.assertTrue(SurfaceFieldSettings.visible(m,"shockDistortion") && !SurfaceFieldSettings.visible(m,"visualSize")
                && SurfaceFieldSettings.visible(m,"heatWidth") && SurfaceFieldSettings.visible(m,"heatHeight") && SurfaceFieldSettings.visible(m,"heatDepth")
                && !SurfaceFieldSettings.visible(m,"spriteTexture") && !SurfaceFieldSettings.visible(m,"shockMode")
                && !SurfaceFieldSettings.visible(m,"visualColor") && VirtualModule.load(m.save()).value("shockPattern")==11,"Heat settings");
        var viewer=ShieldObserver.create(h,core,true);
        var legacy=ShieldObserver.create(h,core,false);
        h.assertTrue(ModuleShockwave.preview(viewer.player,core,m) && viewer.heat.size()==1,"Heat preview missing");
        var packet=viewer.heat.getFirst();
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            HeatHaze.CODEC.encode(buf,packet);
            h.assertTrue(packet.valid() && packet.width()==32 && packet.height()==3 && packet.depth()==.1F && packet.speed()==2 && packet.strength()==.6F
                    && packet.equals(HeatHaze.CODEC.decode(buf)) && buf.readableBytes()==0,"Heat wire");
        } finally { buf.release(); }
        core.tryActivate(viewer.player);
        h.runAfterDelay(35,()->{
            h.assertTrue(viewer.heat.size()==3 && viewer.heat.getLast().phase()==SpriteVisual.Phase.HOLD,"Heat refresh");
            m.edit("shockPattern",10,"");
            core.modules().changed();
        });
        h.runAfterDelay(44,()->{
            h.assertTrue(viewer.heat.getLast().phase()==SpriteVisual.Phase.CLOSE && !viewer.sprites.isEmpty()
                    && legacy.heat.isEmpty(),"Heat switch leaked");
            h.succeed();
        });
    }

    private static final class ShieldObserver implements GameTestListener, AutoCloseable {
        int domes;
        final List<SphericalShield.Packet> spheres=new ArrayList<>();
        final List<ModelTrail> trails=new ArrayList<>();
        final List<HeatHaze> heat=new ArrayList<>();
        final List<SpriteVisual> sprites = new ArrayList<>();
        final List<ShieldVisualPacket> packets = new ArrayList<>();
        final ServerPlayer player;
        final EmbeddedChannel channel;
        int leaks;

        static ShieldObserver create(GameTestHelper test, HeartBlockEntity core, boolean modern) {
            var viewer = new ShieldObserver(test, core, modern);
            test.testInfo.addListener(viewer);
            test.assertTrue(viewer.player.connection.getConnection().isConnected()
                    && NetworkRegistry.hasChannel(viewer.player.connection, ShieldVisualPacket.TYPE.id()) == modern,
                    "The fixture did not negotiate the expected shield capability");
            return viewer;
        }

        private ShieldObserver(GameTestHelper test, HeartBlockEntity core, boolean modern) {
            var level = test.getLevel();
            player = TestActors.creative(level);
            player.setPos(ModuleArena.corePosition(core));
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            var legacy = PatternVisual.TYPE.id();
            var optional = ShieldVisualPacket.TYPE.id();
            var channels = new HashMap<>(Map.of(legacy, new NetworkChannel(legacy, "50")));
            if (modern) channels.put(SphericalShield.State.TYPE.id(),new NetworkChannel(SphericalShield.State.TYPE.id(),"50"));
            if (modern) channels.put(SphericalShield.Packet.TYPE.id(),new NetworkChannel(SphericalShield.Packet.TYPE.id(),"50"));
            if (modern) channels.put(ModelTrail.TYPE.id(),new NetworkChannel(ModelTrail.TYPE.id(),"50"));
            if (modern) channels.put(HeatHaze.TYPE.id(),new NetworkChannel(HeatHaze.TYPE.id(),"50"));
            if (modern) channels.put(SpriteVisual.TYPE.id(),new NetworkChannel(SpriteVisual.TYPE.id(),"50"));
            if (modern && Boolean.getBoolean("sablelife.testGridPeer"))
                channels.put(ShieldGrid.Packet.TYPE.id(),new NetworkChannel(ShieldGrid.Packet.TYPE.id(),"50"));
            if (modern) channels.put(optional, new NetworkChannel(optional, "50"));
            ChannelAttributes.setPayloadSetup(transport, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {
                    if (!(packet instanceof ClientboundCustomPayloadPacket payload)) return;
                    if (payload.payload() instanceof SphericalShield.State state) {
                        spheres.add(state.sphere());
                        packets.add(new ShieldVisualPacket(state.sphere().visual(),state.phase()));
                    }
                    if (payload.payload() instanceof SphericalShield.Packet sphere) spheres.add(sphere);
                    if (payload.payload() instanceof PatternVisual dome && dome.pattern()==18) domes++;
                    if (payload.payload() instanceof ModelTrail trail) trails.add(trail);
                    if (payload.payload() instanceof HeatHaze haze) heat.add(haze);
                    if (payload.payload() instanceof SpriteVisual sprite) sprites.add(sprite);
                    if (payload.payload() instanceof ShieldGrid.Packet grid) packets.add(grid.shield());
                    if (payload.payload() instanceof ShieldVisualPacket shield) packets.add(shield);
                    if (payload.payload() instanceof PatternVisual visual && visual.pattern() == 7) leaks++;
                }
            };
            level.players().add(player);
        }

        long count(ShieldVisualPacket.Phase phase) {
            return packets.stream().filter(packet -> packet.phase() == phase).count();
        }

        ShieldVisualPacket first(ShieldVisualPacket.Phase phase) {
            return packets.stream().filter(packet -> packet.phase() == phase).findFirst().orElseThrow();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testAddedForRerun(GameTestInfo original, GameTestInfo retry, GameTestRunner runner) { close(); }
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void close() {
            player.serverLevel().players().remove(player);
            channel.finishAndReleaseAll();
        }
    }
}
