package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.module.*;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.sound.SoundTimeline;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("sablelife_range_tests")
@PrefixGameTestTemplate(false)
public class RangeDefaultsGameTests {
    @GameTest(template="combat",batch="range_defaults")
    public static void newAndLegacyRange(GameTestHelper h) {
        for (String type : List.of("navigation","homing","energy_orb","quake","freeze","pull","pulse","sphere_blast","sensor_mine")) {
            String key = switch(type) {
                case "navigation" -> "radius";
                case "homing", "energy_orb" -> "targetRange";
                case "quake" -> "quakeDetectRange";
                default -> "castTargetRange";
            };
            var m = new VirtualModule(type);
            h.assertTrue(m.value(key)==64 && VirtualModule.load(m.save()).value(key)==64, type+" default");
            var data=m.save();
            data.getCompound("Settings").remove(key);
            var old=VirtualModule.load(data);
            h.assertTrue(old.value(key)==(type.equals("energy_orb")?48:32),type+" sparse legacy");
            for(var field:ModuleFields.forType(type)) {
                String name=field.key();
                if (!name.equals(key) && !name.endsWith("SoundRadius"))
                    h.assertTrue(m.value(name)==old.value(name),type+" changed "+name);
            }
            m.edit(key,19,"");
            h.assertTrue(ModulePreset.create(m.save()).value(key)==19,type+" preset");
        }
        var sound=new SoundTimeline();
        sound.edit("add",null,0,"minecraft:entity.arrow.shoot");
        var row=sound.rows().getFirst();
        h.assertTrue(row.radius()==64,"audio default");
        sound.edit("radius",row.id(),21,"");
        h.assertTrue(SoundTimeline.load(sound.save()).rows().getFirst().radius()==21,"audio saved");
        var arrow=new VirtualModule("arrow").save();
        h.assertTrue(VirtualModule.load(arrow).soundTimeline("fireSound").rows().getFirst().radius()==64,"arrow audio");
        arrow.remove("WideDefaultAudio");
        h.assertTrue(VirtualModule.load(arrow).soundTimeline("fireSound").rows().getFirst().radius()==32,"legacy audio");
        h.assertTrue(new VirtualModule("ground_strike").value("strikeRange")==24,"strike reach");
        h.succeed();
    }

    @GameTest(template="combat",batch="range_perf",timeoutTicks=700)
    public static void multiTargetRangeCost(GameTestHelper h) {
        var level=h.getLevel();
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(4,36,4));
        level.setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());
        var core=(HeartBlockEntity)level.getBlockEntity(pos);
        var origin=pos.getCenter();
        var mobs=new ArrayList<net.minecraft.world.entity.animal.Cow>();
        for(int i=0;i<64;i++){
            var cow=EntityType.COW.create(level);
            cow.setNoAi(true);cow.setNoGravity(true);
            cow.setPos(origin.add(i<16?8:40,i%8*2,(i/8-4)*2));
            level.getChunkAt(cow.blockPosition());
            level.addFreshEntity(cow);
            mobs.add(cow);
        }
        var mod=new VirtualModule("sphere_blast");
        mod.edit("releasePosition",1,"");mod.edit("targetMultiple",1,"");mod.edit("lineOfSight",0,"");
        var times=new ArrayList<Double>();
        var costs=new ArrayList<Double>();
        h.onEachTick(()->{
            int tick=(int)h.getTick(),phase=tick/140,step=tick%140;
            if(phase>=4){mobs.forEach(c->c.discard());h.succeed();return;}
            int range=phase==0||phase==3?32:64;
            if(step==1){times.clear();costs.clear();mod.edit("castTargetRange",range,"");}
            if(step<2)return;
            long start=System.nanoTime();
            int count=0;
            for(int i=0;i<8;i++)count+=TargetCastOrigin.points(core,mod).size();
            double elapsed=(System.nanoTime()-start)/1e6;
            if(step<40)return;
            h.assertTrue(count==(range==32?16:64)*8,"unexpected targets "+count+" range "+range);
            var server=level.getServer();
            times.add(server.getTickTimesNanos()[Math.floorMod(server.getTickCount()-1,100)]/1e6);
            costs.add(elapsed);
            if(step==139){
                times.sort(Double::compare);
                System.out.println("RANGE_PERF range="+range+" avg="+times.stream().mapToDouble(d->d).average().orElseThrow()
                        +" p95="+times.get(94)+" scan="+costs.stream().mapToDouble(d->d).average().orElseThrow());
            }
        });
    }
}
