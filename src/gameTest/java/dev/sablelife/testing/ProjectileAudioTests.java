package dev.sablelife.testing;

import dev.sablelife.module.*;
import dev.sablelife.sound.*;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.*;
import java.nio.file.Path;

@GameTestHolder("sablelife_flight_audio_tests")
@PrefixGameTestTemplate(false)
public final class ProjectileAudioTests {
    private static int roundTrip(GameTestHelper h, FlightPacket p) {
        var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            FlightPacket.CODEC.encode(b,p);
            int size=b.readableBytes();
            var copy=FlightPacket.CODEC.decode(b);
            h.assertTrue(!b.isReadable() && copy.source()==p.source() && copy.slot()==p.slot()
                    && copy.point().equals(p.point()) && copy.step().equals(p.step()),"flight header");
            if(p.definition()!=null) {
                var mix=copy.definition();
                h.assertTrue(mix.distance()==p.definition().distance() && mix.minimumSpeed()==p.definition().minimumSpeed(),"limits");
                for(var pair:List.of(List.of(mix.flight(),p.definition().flight()),List.of(mix.flyby(),p.definition().flyby()))) {
                    h.assertTrue(pair.getFirst().size()==pair.getLast().size(),"row count");
                    for(int i=0;i<pair.getFirst().size();i++) {
                        var a=pair.getFirst().get(i);var r=pair.getLast().get(i);
                        h.assertTrue(a.sound().equals(r.sound()) && a.start()==r.start() && a.volume()==r.volume()
                                && a.pitch()==r.pitch() && a.fade()==r.fade() && a.radius()==r.radius() && a.duration()==r.duration(),"sound row");
                    }
                }
            }
            return size;
        } finally { b.release(); }
    }
    @GameTest(template="combat")
    public static void flightAndPass(GameTestHelper h) throws Exception {
        var modules=new HeartModules();
        var voice=SoundTimeline.legacy("flightSound","minecraft:entity.arrow.shoot",.2,1,32);
        for(String type:List.of("arrow","gun","mortar","homing","slash")) {
            var m=modules.add(type);
            String flight=type.equals("slash")?"slashFlightSound":"flightSound";
            h.assertTrue(m.projectileAudio().silent(),type+" should be silent");
            m.soundTimeline(flight,voice);
            h.assertTrue(!m.projectileAudio().flight().isEmpty()&&m.projectileAudio().flyby().isEmpty(),"flight only");
            m.soundTimeline("flybySound",voice);
            if (type.equals("slash")) {
                for (String key : List.of("flybySound","flybyDistance","flybySpeed"))
                    h.assertTrue(ModuleFields.find(type,key)==null,"Unexpected Slash field "+key);
                var legacy=m.save();
                legacy.getCompound("SoundTimelines").put("flybySound",voice.save());
                legacy.getCompound("SoundTimelines").put("flightSound",voice.save());
                var slash=VirtualModule.load(legacy);
                h.assertTrue(slash.hasSound("flightSound") && slash.hasSound("slashFlightSound"),"Lost Slash sounds");
                h.assertTrue(!slash.projectileAudio().flight().isEmpty() && slash.projectileAudio().flyby().isEmpty(),"Slash flight only");
                slash.soundTimeline(flight,new SoundTimeline());
                h.assertTrue(slash.projectileAudio().silent(),"Slash played legacy flyby sound");
                continue;
            }
            h.assertTrue(m.edit("flybyDistance",6,"")&&m.edit("flybySpeed",20,""),"edit");
            var mix=VirtualModule.load(m.save()).projectileAudio();
            h.assertTrue(mix.equals(m.projectileAudio())&&mix.distance()==6&&mix.minimumSpeed()==20,"module reload");
            var endPoint = new Vec3(30,0,0);
            h.assertTrue(mix.pass(Vec3.ZERO,endPoint,new Vec3(3.99,1,0))==null
                    && mix.pass(Vec3.ZERO,endPoint,new Vec3(4,1,0))!=null
                    && mix.pass(Vec3.ZERO,endPoint,new Vec3(8,1,0))!=null,type+" high-speed muzzle boundary");
            var turn = new Vec3(0,0,2);
            h.assertTrue(mix.pass(Vec3.ZERO,turn,new Vec3(0,1,.9),3)==null
                    && mix.pass(Vec3.ZERO,turn,new Vec3(0,1,1),3)!=null
                    && mix.pass(Vec3.ZERO,turn,new Vec3(0,1,.1),5)!=null,type+" accumulated flight distance");
            var nbt=new CompoundTag(); mix.save(nbt);
            h.assertTrue(ProjectileAudio.load(nbt).equals(mix),"projectile reload");
            m.soundTimeline(flight,new SoundTimeline());
            h.assertTrue(m.projectileAudio().flight().isEmpty()&&!m.projectileAudio().flyby().isEmpty(),"flyby only");
        }
        var path=Path.of("../audio-legacy-582.nbt");
        if(java.nio.file.Files.exists(path)) {
            var saved=NbtIo.readCompressed(path,NbtAccounter.create(2097152));
            int count=0;
            for(var tag:saved.getList("Modules",10)){
                var m=VirtualModule.load((CompoundTag)tag);
                var before=m.projectileAudio();
                h.assertTrue(before.distance()==4 && before.minimumSpeed()==10 && before.flyby().isEmpty(),"legacy flyby");
                if(m.type().equals("slash")) h.assertTrue(before.flight().getFirst().sound().equals("minecraft:entity.blaze.ambient")
                        && m.text("flightSound").equals("minecraft:entity.player.attack.sweep"),"slash release and loop");
                else h.assertTrue(before.silent(),"old shot");
                h.assertTrue(VirtualModule.load(m.save()).projectileAudio().equals(before),"second load");
                count++;
            }
            h.assertTrue(count==5,"old data");
            System.out.println("LEGACY_FLIGHT_OK "+count);
        }
        var mix=new ProjectileAudio(voice.rows(),voice.rows(),4,10);
        Vec3 ear=Vec3.ZERO, a=new Vec3(-50,3,0), b=new Vec3(50,3,0);
        h.assertTrue(mix.pass(a,b,ear).distanceTo(ear)==3,"fast pass");
        h.assertTrue(mix.pass(a,new Vec3(-1,3,0),ear)==null && mix.pass(a,b,new Vec3(0,8,0))==null
                && mix.pass(ear,b,ear)==null && mix.pass(ear,ear,ear)==null
                && mix.pass(new Vec3(-.1,2,0),new Vec3(.1,2,0),ear)==null,"near miss/slow/stationary");
        var dict=new FlightPacket.Dictionary();
        int first=roundTrip(h,dict.start(1,a,ear,0,mix)), repeated=0;
        for(int i=2;i<=1001;i++)repeated+=roundTrip(h,dict.start(i,a,ear,0,mix));
        int end=roundTrip(h,FlightPacket.end(1,b));
        int slash=roundTrip(h,dict.start(-1,a,new Vec3(1,0,0),0,mix));
        var max=new SoundTimeline.Row(UUID.randomUUID(),"x:"+"a".repeat(254),12000,4,2,256,12000,12000,true);
        var full=Collections.nCopies(32,max);
        int peak=roundTrip(h,dict.start(-2,a,ear,12000,new ProjectileAudio(full,full,64,1024)));
        h.assertTrue(peak<20000 && repeated==31000 && end==29,"packet budget");
        for(var invalid:List.of(Collections.nCopies(33,max),List.of(new SoundTimeline.Row(max.id(),max.sound()+"x",0,1,1,1,0,true)))) {
            boolean rejected=false;
            try { roundTrip(h,dict.start(1,a,ear,0,new ProjectileAudio(invalid,full,64,1024))); }
            catch(IllegalArgumentException|io.netty.handler.codec.EncoderException expected){rejected=true;}
            h.assertTrue(rejected,"oversize input");
        }
        for(int i=0;i<129;i++)dict.start(i,a,ear,0,new ProjectileAudio(full,full,1,i));
        h.assertTrue(dict.start(1,a,ear,0,mix).definition()!=null,"eviction");
        System.out.println("FLIGHT_CODEC first="+first+" repeated="+repeated/1000+" end="+end+" slash="+slash+" max="+peak);
        h.succeed();
    }
}
