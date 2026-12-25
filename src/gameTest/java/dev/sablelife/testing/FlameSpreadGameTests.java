package dev.sablelife.testing;

import dev.sablelife.module.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("sablelife_particle_tests")
@PrefixGameTestTemplate(false)
public final class FlameSpreadGameTests {
    private static VirtualModule jet(Vec3 source, int shape, int range) {
        var m = new VirtualModule("flame");
        m.edit("flameShape",shape,"");
        m.edit("flameSpeed",4,"");
        m.edit("damage",8,"");
        m.edit("interval",20,"");
        m.edit("burn",0,"");
        m.edit("surfaceSpread",1,"");
        m.edit("spreadDistance",range,"");
        m.edit("spreadSpeed",100,"");
        m.edit("spreadMultiplier",150,"");
        m.edit("spreadFalloff",50,"");
        m.emitter(new VirtualModule.Emitter(source,new Vec3(0,-1,0),new org.joml.Quaterniond(),UUID.randomUUID()));
        return m;
    }

    private static Pig pig(GameTestHelper h, Vec3 feet) {
        var pig=EntityType.PIG.create(h.getLevel());
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
        pig.setHealth(1000);
        pig.setPos(feet);
        h.getLevel().addFreshEntity(pig);
        return pig;
    }

    @GameTest(template="combat",batch="flame_spread_cone")
    public static void cone(GameTestHelper h) { check(h,0); }

    @GameTest(template="combat",batch="flame_spread_fan")
    public static void fan(GameTestHelper h) { check(h,1); }

    private static void check(GameTestHelper h,int shape) {
        var heart=DispatchRedstoneGameTests.fixture(h,45);
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var floor=h.absolutePos(new BlockPos(4,60,4));
        var wall=floor.above().west(2);
        var ground=floor.getCenter().add(0,.5,0);
        var level=h.getLevel();
        for(var pos:List.of(floor,wall,wall.above()))level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var m=jet(ground.add(0,4,0),shape,8);
        var engine=new ModuleCombat();
        var direct=pig(h,ground);
        var side=pig(h,ground.add(4,0,0));
        var blocked=pig(h,ground.add(-4,0,0));
        var far=pig(h,ground.add(0,0,9));
        var under=pig(h,ground.add(0,-1.95,0));
        var targets=List.of(direct,side,blocked,far,under);
        h.assertTrue(VirtualModule.load(m.save()).value("spreadDamage")==0,"Default spread damage");
        for(int i=1;i<=30;i++) {
            int tick=i;
            h.runAfterDelay(i,()->{
                if (tick==6) {
                    h.assertTrue(side.getHealth()==1000,"Visual spread inflicted damage");
                    m.edit("spreadDamage",1,"");
                    h.assertTrue(VirtualModule.load(m.save()).value("spreadDamage")==1,"Spread toggle not saved");
                }
                engine.tickEmitter(heart,m);
                if (tick==15 || tick==30) {
                    int hits=tick==15?1:2;
                    h.assertTrue(direct.getHealth()==1000-8*hits,"Direct damage stacked or lost "+direct.getHealth());
                    h.assertTrue(side.getHealth()==1000-9*hits,"Wrong spread multiplier, falloff or interval "+side.getHealth());
                    h.assertTrue(blocked.getHealth()==1000 && under.getHealth()==1000,"Wall or floor bypass");
                    h.assertTrue(far.getHealth()==1000,"Range exceeded");
                }
                if (tick==30) {
                    engine.clear();
                    targets.forEach(Pig::discard);
                    for(var pos:List.of(floor,wall,wall.above()))level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
                    h.succeed();
                }
            });
        }
    }

    @GameTest(template="combat",batch="flame_spread_body")
    public static void livingBodyBehindWall(GameTestHelper h) {
        var level=h.getLevel();
        var heart=DispatchRedstoneGameTests.fixture(h,45);
        var victim=DispatchRedstoneGameTests.fixture(h,60);
        heart.tryActivate(TestActors.creative(level));
        victim.tryActivate(TestActors.creative(level));
        h.assertTrue(victim.acceptsLifeAttack(heart.creatureId()),"Attack permissions");
        var floor=h.absolutePos(new BlockPos(4,59,4));
        var wall=floor.above().west(2);
        for(int x=-4;x<=2;x++)level.setBlockAndUpdate(floor.offset(x,0,0),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        var m=jet(floor.west(4).getCenter().add(0,4.5,0),0,8);
        m.edit("spreadDamage",1,"");
        m.edit("spreadMultiplier",100,"");
        m.edit("spreadFalloff",0,"");
        var engine=new ModuleCombat();
        float before=victim.health().current();
        for(int i=1;i<=14;i++) {
            int tick=i;
            h.runAfterDelay(i,()->{
                engine.tickEmitter(heart,m);
                if (tick==6) {
                    h.assertTrue(victim.health().current()==before,"Body hit through wall");
                    level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
                }
                if (tick==14) {
                    h.assertTrue(victim.health().current()==before-8,"Wrong body HP "+victim.health().current()+" from "+before);
                    engine.clear();
                    for(int x=-4;x<=2;x++)level.setBlockAndUpdate(floor.offset(x,0,0),Blocks.AIR.defaultBlockState());
                    h.succeed();
                }
            });
        }
    }

    @GameTest(template="combat",batch="flame_spread_load",timeoutTicks=850)
    public static void load(GameTestHelper h) {
        var level=h.getLevel();
        var heart=DispatchRedstoneGameTests.fixture(h,45);
        heart.tryActivate(TestActors.creative(level));
        var floor=h.absolutePos(new BlockPos(4,60,4));
        level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var ground=floor.getCenter().add(0,.5,0);
        var mobs=new ArrayList<Pig>();
        for(int i=0;i<24;i++) {
            double a=Math.PI*i/12;
            mobs.add(pig(h,ground.add(7*Math.sin(a),0,7*Math.cos(a))));
        }
        var farPos=BlockPos.containing(ground.add(120,0,0));
        var forced=new ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int x=floor.getX()>>4;x<=(farPos.getX()>>4);x++) {
            int z=farPos.getZ()>>4;
            if (level.setChunkForced(x,z,true)) forced.add(new net.minecraft.world.level.ChunkPos(x,z));
            level.getChunk(x,z);
        }
        var far=pig(h,ground.add(120,0,0));
        var engine=new ModuleCombat();
        var jets=new ArrayList<VirtualModule>();
        for(int i=0;i<8;i++){
            var m=jet(ground.add(0,4,0),0,128);
            m.edit("damage",1,"");
            m.edit("spreadMultiplier",100,"");
            jets.add(m);
        }
        var times=new ArrayList<Double>();
        var costs=new ArrayList<Double>();
        float[] health={1000};
        for(int i=0;i<720;i++) {
            int tick=i;
            h.runAfterDelay(i+1,()->{
                int step=tick%120;
                boolean moving=tick>=360 && tick<600;
                int distance=new int[]{0,8,128,0,128,0}[tick/120];
                if(step==0) {
                    engine.clear();
                    health[0]=mobs.getFirst().getHealth();
                    times.clear();
                    costs.clear();
                    for(var m:jets) {
                        m.edit("spreadDamage",distance==0?0:1,"");
                        m.edit("spreadDistance",distance==0?128:distance,"");
                    }
                }
                for(var m:jets) {
                    var e=m.emitter();
                    double x=moving?.35*Math.sin(tick*.12):0;
                    m.emitter(new VirtualModule.Emitter(ground.add(x,4,0),e.direction(),e.rotation(),e.audioOwner()));
                }
                long start=System.nanoTime();
                for(var m:jets)engine.tickEmitter(heart,m);
                if(step>=45) {
                    costs.add((System.nanoTime()-start)/1e6);
                    var server=level.getServer();
                    times.add(server.getTickTimesNanos()[Math.floorMod(server.getTickCount()-1,100)]/1e6);
                }
                if (tick==239 || tick==263) h.assertTrue(far.getHealth()==1000,"Far target damaged early");
                if (tick==359) h.assertTrue(far.getHealth()<1000,"120-block target not hit");
                if(step==119) {
                    System.out.printf(Locale.ROOT,"FLAME_LOAD moving=%s distance=%d mspt=%.3f engine=%.3f p95=%.3f sampleHP=%.2f%n",
                            moving,distance,times.stream().mapToDouble(d->d).average().orElseThrow(),
                            costs.stream().mapToDouble(d->d).average().orElseThrow(),
                            costs.stream().sorted().toList().get(71),mobs.getFirst().getHealth());
                    h.assertTrue((mobs.getFirst().getHealth()<health[0])==(distance>0),"Benchmark damage mismatch");
                }
                if(tick==719) {
                    engine.clear();
                    mobs.forEach(Pig::discard);
                    far.discard();
                    for(var chunk:forced)level.setChunkForced(chunk.x,chunk.z,false);
                    level.setBlockAndUpdate(floor,Blocks.AIR.defaultBlockState());
                    h.succeed();
                }
            });
        }
    }
}
