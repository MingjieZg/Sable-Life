package dev.sablelife.testing;

import dev.sablelife.module.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("sablelife_particle_tests")
@PrefixGameTestTemplate(false)
public final class SurfaceSpreadGameTests {
    @GameTest(template="combat")
    public static void spreadSettings(GameTestHelper h) {
        for (String type : new String[]{"particles","flame"}) {
            var m = new VirtualModule(type);
            h.assertTrue(SurfaceSpread.of(m).distance() == (type.equals("flame") ? 4 : 0), "New spread default " + type);
            var legacy = m.save();
            legacy.getCompound("Settings").remove("surfaceSpread");
            h.assertTrue(SurfaceSpread.of(VirtualModule.load(legacy)).distance() == 0, "Legacy spread default " + type);
            m.edit("surfaceSpread",0,"");
            h.assertTrue(SurfaceSpread.of(VirtualModule.load(m.save())).distance() == 0, "Disabled spread must persist");
            for (var field : ModuleFields.forType(type)) {
                if (field.key().equals("surfaceSpread") || field.key().equals("spreadFade"))
                    h.assertTrue(field.nextChoice(0,-1)==1 && field.nextChoice(1,1)==0,"Toggle wrap");
            }
            m.edit("surfaceSpread",1,"");
            m.edit("spreadDistance",200,"");
            m.edit("spreadSlowdown",70.25,"");
            var config = SurfaceSpread.of(VirtualModule.load(m.save()));
            h.assertTrue(config.distance()==128 && config.speed()==60 && config.amount()==100
                    && config.slowdown()==70.25 && config.fade(), "Saved settings "+config);
            for (var settings : new SurfaceSpread[]{SurfaceSpread.OFF,config}) {
                var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
                try {
                    var from = Vec3.ZERO;
                    var to = new Vec3(0,-1,0);
                    var packet = new ParticleTravelPacket("minecraft:smoke",from,to,5,6,1,-1,settings);
                    ParticleTravelPacket.CODEC.encode(buf,packet);
                    h.assertTrue(buf.readableBytes()==(settings.distance()==0?74:84),"Travel bytes "+buf.readableBytes());
                    var decoded = ParticleTravelPacket.CODEC.decode(buf).spreadSettings();
                    h.assertTrue(decoded.equals(settings) && !buf.isReadable(),"Travel codec");
                    buf.clear();
                    var jet = new ModuleNetworking.FlameJet(from,to,1,4,1,0,1,0,m.particleEntries(),0,settings);
                    ModuleNetworking.FlameJet.CODEC.encode(buf,jet);
                    var copy = ModuleNetworking.FlameJet.CODEC.decode(buf).spreadSettings();
                    h.assertTrue(copy.equals(decoded) && !buf.isReadable(),"Jet codec");
                } finally { buf.release(); }
            }
        }
        h.succeed();
    }

    @GameTest(template="combat")
    public static void spreadGeometry(GameTestHelper h) {
        var up = new Vec3(0,1,0);
        for (Vec3 normal : new Vec3[]{up,up.reverse(),new Vec3(1,0,0),new Vec3(1,1,0).normalize()}) {
            var side = ParticlePattern.side(normal);
            for (double angle : new double[]{0,45,85}) {
                double a = Math.toRadians(angle);
                var velocity = side.scale(Math.sin(a)).subtract(normal.scale(Math.cos(a)));
                var sum = Vec3.ZERO;
                for (int i=0;i<360;i++) {
                    var d = SurfaceFlight.direction(velocity,normal,1,i/360.0);
                    h.assertTrue(Math.abs(d.dot(normal))<1e-6 && Math.abs(d.length()-1)<1e-6,"Off plane");
                    sum = sum.add(d);
                }
                double bias = sum.dot(side)/360;
                h.assertTrue(angle==0 ? sum.length()<.001 : bias>(angle==45?.6:.99),"Direction bias "+bias);
            }
        }
        var level = h.getLevel();
        var block = h.absolutePos(new BlockPos(4,42,4));
        level.setBlockAndUpdate(block.above().east(),Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState());
        for (var normal : new Vec3[]{up,up.reverse(),new Vec3(1,0,0)}) {
            var forward = ParticlePattern.side(normal);
            for (double angle : new double[]{0,45,85}) {
                double radians = Math.toRadians(angle);
                var incoming = forward.scale(Math.sin(radians)).subtract(normal.scale(Math.cos(radians)));
                var face = block.getCenter().add(normal.scale(.5));
                var plume = new SurfaceFlight(new SurfaceSpread(4,100,0,.05,0,false),incoming,4);
                h.assertTrue(plume.advance(level,face.subtract(incoming.scale(.5)),1)
                        && plume.spreading(), "No impact at "+normal+" angle "+angle);
                var impact = plume.position();
                h.assertTrue(impact.distanceTo(face.add(normal.scale(.05)))<1e-5,"Wrong impact");
                h.assertTrue(plume.advance(level,impact,1) && plume.opacity()==1
                        && plume.position().distanceTo(impact.add(forward))<1e-5,"Unexpected deflection "+normal+" angle="+angle+" impact="+impact+" pos="+plume.position()+" expected="+impact.add(forward)+" alpha="+plume.opacity());
            }
        }
        var origin = block.getCenter().add(-.25,1,0);
        var velocity = new Vec3(.5,-1,0);
        var settings = new SurfaceSpread(128,150,0,.05,70,true);
        var flush = new SurfaceFlight(settings,up.reverse(),1);
        h.assertTrue(flush.advance(level,block.getCenter().add(0,1.5,0),1) && flush.spreading(),
                "Exact end-of-tick impact missed");
        var flight = new SurfaceFlight(settings,velocity,8);
        h.assertTrue(flight.advance(level,origin,1) && flight.spreading(),"Missed floor");
        var start = flight.position();
        h.assertTrue(Math.abs(start.y-block.getY()-1.05)<1e-5,"Wrong lift");
        double speed = 10;
        float alpha = 1;
        for (int i=0;i<150;i++) {
            var before = flight.position();
            boolean alive = flight.advance(level,before,1);
            double delta = before.distanceTo(flight.position());
            h.assertTrue(delta<speed && flight.opacity()<alpha,"Braking or fading");
            speed=delta;
            alpha=flight.opacity();
            if (!alive) break;
        }
        h.assertTrue(Math.abs(start.distanceTo(flight.position())-128)<1e-5 && alpha<.001,"128 block endpoint");
        level.setBlockAndUpdate(block.above().east(),Blocks.STONE.defaultBlockState());
        var blocked = new SurfaceFlight(settings,velocity,8);
        h.assertTrue(blocked.advance(level,origin,1) && !blocked.advance(level,blocked.position(),1),"Second wall");
        level.setBlockAndUpdate(block.above().east(),Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(block,Blocks.AIR.defaultBlockState());
        h.succeed();
    }
}
