package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class FollowGameTests {
    private static HeartBlockEntity setup(GameTestHelper h) {
        var p=h.absolutePos(new BlockPos(3,40,3));
        for(var floor:BlockPos.betweenClosed(p.offset(-7,-1,-7),p.offset(7,-1,7)))
            h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        return ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
    }

    private static Pig pig(GameTestHelper h, Vec3 point) {
        var pig=EntityType.PIG.create(h.getLevel());
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(point);
        pig.setYRot(0);
        h.getLevel().addFreshEntity(pig);
        return pig;
    }

    @GameTest(template="combat",batch="state_fast_restart")
    public static void restartClearsObservedLoss(GameTestHelper h) {
        var core=setup(h);
        var target=pig(h,ModuleArena.corePosition(core).add(3,1,0));
        var sensor=core.modules().add("target_state_sensor");
        sensor.edit("target",1,"");
        sensor.edit("watchMode",2,"");
        sensor.edit("watchLoss",3,"");
        sensor.edit("watchWindow",40,"");
        sensor.edit("watchChannel",1,"");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->target.setHealth(6));
        h.runAfterDelay(6,()->{
            h.assertTrue(core.wireless().output(0)==15,"Initial loss missing");
            core.wireless().master(false);
            core.wireless().master(true);
        });
        h.runAfterDelay(8,()->{
            h.assertTrue(core.wireless().output(0)==0,"Loss from before restart counted");
            target.setHealth(2);
        });
        h.runAfterDelay(10,()->{
            h.assertTrue(core.wireless().output(0)==15,"Fresh loss missing");
            target.discard();
            h.succeed();
        });
    }

    private static VirtualModule follow(HeartBlockEntity core) {
        var m=core.modules().add("relative_follow");
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        m.edit("target",1,"");
        m.edit("facingRange",12,"");
        m.edit("trigger",0,"");
        return m;
    }

    @GameTest(template="combat",batch="redstone_follow_state_audio",timeoutTicks=60)
    public static void redstoneFollowsAndReadsStateWithoutHealth(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(3,40,3));
        for (var floor : BlockPos.betweenClosed(p.offset(-7,-1,-7), p.offset(7,-1,7)))
            h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var core = ContactSensorGameTests.core(h, SableLife.REDSTONE_CORE.get(), 3);
        var start = ModuleArena.corePosition(core);
        var target = pig(h, start.add(4,3,2));
        target.setHealth(4);
        follow(core);
        var sensor = core.modules().add("target_state_sensor");
        sensor.edit("target",1,"");
        sensor.edit("facingRange",12,"");
        sensor.edit("watchChannel",1,"");
        var audio = core.modules().add("sound");
        audio.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        audio.edit("ambient",0,"minecraft:entity.ravager.roar");
        audio.edit("ambientMin",20,"");
        audio.edit("ambientMax",20,"");
        var bgm = core.modules().add("bgm");
        h.assertTrue(ModuleEvents.musicReady(core,bgm) && dev.sablelife.heart.RedstoneCorePolicy.disabledField(bgm,"bgmStart")
                && dev.sablelife.heart.RedstoneCorePolicy.disabledField(audio,"hurt"), "Combat-only settings on control core");
        h.runAfterDelay(8, () -> {
            h.assertTrue(core.wireless().output(0)==15, "Redstone sensor missed low health");
            target.setHealth(10);
        });
        h.runAfterDelay(27, () -> {
            h.assertTrue(core.wireless().output(0)==0, "Redstone sensor missed recovery");
            var delta = ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(delta.distanceTo(new Vec3(4,0,0))<.32, "Redstone follow offset " + delta);
            h.assertTrue(core.modules().events().emittedSounds()>0, "Redstone ambient sound missing");
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="follow_horizontal",timeoutTicks=75)
    public static void offsetIgnoresHeightThenTurns(GameTestHelper h) {
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var target=pig(h,start.add(4,3,2));
        var m=follow(core);
        h.assertTrue(m.value("followHeight")==0 && m.value("followForward")==-2,"Default offset");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(22,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.distanceTo(new Vec3(4,0,0))<.32,"Wrong horizontal offset "+d);
            target.setYRot(180);
        });
        h.runAfterDelay(45,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.distanceTo(new Vec3(4,0,4))<.32,"Did not follow yaw "+d);
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="follow_wall",timeoutTicks=100)
    public static void slideAtWallThenResume(GameTestHelper h) {
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var target=pig(h,start.add(3,0,5));
        var m=follow(core);
        var wall=BlockPos.containing(start).east();
        for(var pos:BlockPos.betweenClosed(wall.offset(0,0,-1),wall.offset(0,5,5)))
            h.getLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        h.assertTrue(m.value("followSlide")==0,"Legacy follow must stop");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(8,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.horizontalDistance()<.12,"Default passed wall "+d);
            m.edit("followSlide",1,"");
            m.edit("followHeight",1,"");
            m.edit("followUp",2,"");
            core.modules().changed();
            h.assertTrue(VirtualModule.load(m.save()).value("followSlide")==1,"Wall choice lost");
        });
        h.runAfterDelay(38,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.distanceTo(new Vec3(0,2,3))<.38,"Did not slide and rise "+d);
            target.setPos(start.add(3,0,2+d.z));
        });
        h.runAfterDelay(57,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(Math.abs(d.x)<.12 && d.y>1.6,"Fell or crossed wall "+d);
            for(var pos:BlockPos.betweenClosed(wall.offset(0,0,-1),wall.offset(0,5,5)))
                h.getLevel().setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(77,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.x>2.65 && d.y>1.6,"Did not resume "+d);
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="follow_corner",timeoutTicks=65)
    public static void wallSlideRespectsCornerAndIgnoreY(GameTestHelper h) {
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var target=pig(h,start.add(4,3,6));
        var m=follow(core);
        m.edit("followSlide",1,"");
        var p=BlockPos.containing(start);
        for(int i=0;i<=5;i++) {
            h.getLevel().setBlockAndUpdate(p.offset(1,0,i),Blocks.STONE.defaultBlockState());
            h.getLevel().setBlockAndUpdate(p.offset(i,0,1),Blocks.STONE.defaultBlockState());
        }
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(12,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.length()<.15,"Crossed solid corner or took Y "+d);
            h.getLevel().setBlockAndUpdate(p.south(),Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(39,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.distanceTo(new Vec3(0,0,4))<.32,"Ignore Y slide "+d);
            target.discard();
            h.succeed();
        });
    }

    private static void yieldTo(GameTestHelper h,boolean travel) {
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var target=pig(h,start.add(5,2,2));
        follow(core);
        var route=TravelInterruptGameTests.movement(core,Direction.NORTH,travel);
        route.edit("chargeTime",4,"");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->h.assertTrue(ModuleArena.corePosition(core).distanceTo(start)<.08,"Moved during charge"));
        if(travel) h.runAfterDelay(14,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(Math.abs(d.x)<.1 && d.z<-1.5,"Interfered with Travel "+d);
        });
        h.runAfterDelay(travel?26:11,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(d.x>.4 && d.z<-1,"Follow did not resume "+d);
            target.discard();
            h.succeed();
        });
    }
    @GameTest(template="combat",batch="follow_travel")
    public static void travelThenFollow(GameTestHelper h){yieldTo(h,true);}
    @GameTest(template="combat",batch="follow_teleport")
    public static void teleportThenFollow(GameTestHelper h){yieldTo(h,false);}

    @GameTest(template="combat",batch="follow_dodge")
    public static void dodgeThenFollow(GameTestHelper h){
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var target=pig(h,start.add(0,3,2));
        follow(core);
        var dodge=core.modules().add("ender_dodge");
        dodge.edit("dodgeChance",100,"");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(5,()->{
            h.assertTrue(EnderDodgeGameTests.impact(h,core),"Dodge rejected");
            h.assertTrue(ModuleArena.corePosition(core).distanceTo(start)>3.8,"Dodge lost");
        });
        h.runAfterDelay(26,()->{
            h.assertTrue(ModuleArena.corePosition(core).distanceTo(start)<.35,"Follow did not recover after dodge");
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="watch_hp")
    public static void healthWindowAndRecovery(GameTestHelper h){
        var core=setup(h);
        var target=pig(h,ModuleArena.corePosition(core).add(3,1,0));
        for(int i=1;i<=2;i++){
            var m=core.modules().add("target_health_sensor");
            m.edit("target",1,"");
            m.edit("facingRange",12,"");
            m.edit("watchChannel",i,"");
            m.edit("trigger",0,"");
            h.assertTrue(m.coreModule() && !m.edit("watchChannel",1.5,""),"Invalid sensor settings");
            if(i==2){
                m.edit("watchMode",2,"");
                m.edit("watchWindow",10,"");
                m.edit("watchLoss",6,"");
            }
        }
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->target.setHealth(7));
        h.runAfterDelay(7,()->target.setHealth(4));
        h.runAfterDelay(10,()->{
            h.assertTrue(core.wireless().output(0)==15 && core.wireless().output(1)==15,"Missing HP or damage signal");
            target.setHealth(10);
        });
        h.runAfterDelay(12,()->h.assertTrue(core.wireless().output(0)==0 && core.wireless().output(1)==15,"Heal erased damage"));
        h.runAfterDelay(20,()->{
            h.assertTrue(core.wireless().output(1)==0,"Window did not expire");
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="follow_owner")
    public static void ownerHeightAndPulse(GameTestHelper h) {
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var player=TestActors.creative(h.getLevel());
        player.setNoGravity(true);
        player.setPos(start.add(2,1,2));
        player.setYRot(0);
        h.getLevel().addNewPlayer(player);
        core.relations().ownerName(player.getGameProfile().getName());
        var m=follow(core);
        m.edit("target",4,"");
        m.edit("followHeight",1,"");
        m.edit("followUp",2,"");
        var watch=core.modules().add("target_health_sensor");
        watch.edit("watchChannel",1,"");
        watch.edit("watchOutput",1,"");
        watch.edit("watchPower",1,"");
        watch.edit("trigger",0,"");
        h.assertTrue(watch.value("target")==4 && VirtualModule.load(m.save()).value("followUp")==2
                && VirtualModule.load(watch.save()).value("watchChannel")==1,"Defaults or reload");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(5,()->player.setHealth(10));
        h.runAfterDelay(7,()->h.assertTrue(core.wireless().output(0)==8,"Expected half-health pulse "+core.wireless().output(0)));
        h.runAfterDelay(24,()->{
            var d=ModuleArena.corePosition(core).subtract(start);
            player.discard();
            h.assertTrue(core.wireless().output(0)==0 && d.distanceTo(new Vec3(2,3,0))<.35,"Owner height or pulse duration "+d);
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="follow_defaults")
    public static void newAndLegacyTargetDefaults(GameTestHelper h) {
        for (String type : List.of("sensor","navigation","auto_facing","linear_movement","mob_model","altitude_control",
                "relative_follow","target_state_sensor")) {
            var m = new VirtualModule(type);
            boolean owner = type.equals("relative_follow") || type.equals("target_state_sensor");
            h.assertTrue(m.value("target") == (owner ? 4 : 2), type + " new target");
            h.assertTrue(VirtualModule.load(m.save()).value("target") == m.value("target"), type + " new reload");
            var old = m.save();
            old.getCompound("Settings").remove("target");
            h.assertTrue(VirtualModule.load(old).value("target") == (owner ? 4 : 0), type + " legacy target");
            m.edit("target",1,"");
            h.assertTrue(VirtualModule.load(m.save()).value("target")==1,type+" custom target");
        }
        for (String type : List.of("relative_follow","auto_facing","signal_turn")) {
            String key = type.equals("signal_turn") ? "turnCollision" : "facingCollision";
            var m = new VirtualModule(type);
            h.assertTrue(m.value(key)==0 && VirtualModule.load(m.save()).value(key)==0,type+" new collision");
            var old = m.save();
            old.getCompound("Settings").remove(key);
            var restored = VirtualModule.load(old);
            h.assertTrue(restored.value(key)==1 && VirtualModule.load(restored.save()).value(key)==1,type+" legacy collision");
            restored.edit(key,0,"");
            h.assertTrue(VirtualModule.load(restored.save()).value(key)==0,type+" disabled collision");
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="follow_gaze")
    public static void orientationWithoutTranslation(GameTestHelper h){
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var target=pig(h,start.add(3,1,0));
        target.setYRot(-90);
        var m=follow(core);
        m.edit("followMode",1,"");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(18,()->{
            var a=m.anchors().getFirst();
            var front=a.world(core,true).subtract(a.world(core,false)).normalize();
            target.discard();
            h.assertTrue(front.x>.96 && ModuleArena.corePosition(core).distanceTo(start)<.2,"Wrong facing "+front);
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="watch_swap")
    public static void targetSwitchClearsLoss(GameTestHelper h){
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var a=pig(h,start.add(3,1,0));
        var watch=core.modules().add("target_health_sensor");
        watch.edit("target",1,"");
        watch.edit("watchMode",2,"");
        watch.edit("watchLoss",3,"");
        watch.edit("watchChannel",1,"");
        watch.edit("trigger",0,"");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->a.setHealth(5));
        h.runAfterDelay(7,()->{
            h.assertTrue(core.wireless().output(0)==15,"No signal before switch");
            a.discard();
            var b=pig(h,start.add(2,1,0));
            b.setHealth(1);
            h.runAfterDelay(4,()->{
                b.discard();
                h.assertTrue(core.wireless().output(0)==0,"New target inherited damage");
                h.succeed();
            });
        });
    }

    @GameTest(template="combat",batch="follow_linked")
    public static void bothUseLinkedSensor(GameTestHelper h) {
        var core=setup(h);
        var origin=ModuleArena.corePosition(core);
        var target=pig(h,origin.add(0,0,-5));
        target.setHealth(4);
        var sensor=core.modules().add("sensor");
        sensor.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        sensor.edit("trigger",0,"");
        sensor.edit("target",1,"");
        sensor.edit("shape",1,"");
        sensor.edit("radius",12,"");
        sensor.edit("frontWidth",4,"");
        sensor.edit("lineOfSight",1,"");
        var move=follow(core);
        var watch=core.modules().add("target_health_sensor");
        watch.edit("watchChannel",1,"");
        watch.edit("watchMode",1,"");
        watch.edit("watchHigh",4,"");
        watch.edit("trigger",0,"");
        for (var m:List.of(move,watch)){
            m.edit("facingSource",1,"");
            m.edit("target",4,"");
            m.facingSensor(sensor.id());
            h.assertTrue(sensor.id().equals(VirtualModule.load(m.save()).facingSensorId()),"Lost linked target");
        }
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(10,()->{
            var delta=ModuleArena.corePosition(core).subtract(origin);
            h.assertTrue(delta.z<-.5 && core.wireless().output(0)==15,"Sensor link "+delta+" "+core.wireless().output(0));
            target.discard();
        });
        h.runAfterDelay(16,()->{
            h.assertTrue(core.wireless().output(0)==0,"Stale linked signal");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="state_migrate")
    public static void stateMigrationAndLimits(GameTestHelper h) {
        var core=KillHealCapacityGameTests.fixture(h,4);
        var player=KillHealCapacityGameTests.author(h,core);
        var sensor=core.modules().add("target_state_sensor");
        var menu=new SignalRuleMenu(1,player.getInventory(),core,sensor,null);
        var id=sensor.signalRules().rows().getFirst().id();
        int revision=core.modules().revision();
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            var action=new ModuleNetworking.Action(1,revision,id,"signal_rule_edit","watchMode",5,"");
            ModuleNetworking.Action.CODEC.encode(buf,action);
            var op=ModuleNetworking.Action.CODEC.decode(buf);
            h.assertTrue(action.equals(op)&&menu.action(player,op.revision(),op.module(),op.key(),op.value())
                    && !menu.action(player,revision,id,"delete",0),"Packet or stale revision");
        } finally {buf.release();}
        var origin=player.position();
        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        h.assertTrue(!menu.action(player,core.modules().revision(),id,"delete",0),"Spectator mutation");
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        player.setPos(origin.add(100,0,0));
        h.assertTrue(!menu.action(player,core.modules().revision(),id,"delete",0),"Remote mutation");
        player.setPos(origin);
        var old=new VirtualModule("target_health_sensor").save();
        old.putString("Type","target_health_sensor");
        old.remove("SignalRules");
        var settings=old.getCompound("Settings");
        settings.putDouble("watchMode",2);
        settings.putDouble("watchLoss",3.25);
        settings.putDouble("watchWindow",18);
        settings.putDouble("watchChannel",2);
        settings.putDouble("watchOutput",2);
        var m=VirtualModule.load(old);
        h.assertTrue(m.type().equals("target_state_sensor")&&m.signalRules().rows().size()==1
                &&m.value("watchMode")==2&&m.value("watchLoss")==3.25&&m.value("watchWindow")==18
                &&m.value("watchChannel")==2&&m.value("watchOutput")==2,"Old health sensor changed");
        var rows=m.signalRules();
        for(int i=1;i<32;i++){
            var r=rows.add();
            h.assertTrue(r!=null && r.edit("watchMode",i%StateConditions.MODES.size()) && r.edit("watchInvert",i%2),"Add rule "+i);
        }
        var first=rows.rows().getFirst();
        h.assertTrue(rows.add()==null&&!first.edit("watchMode",StateConditions.MODES.size())&&!first.edit("watchMode",1.5)
                &&!first.edit("watchWindow",0)&&!first.edit("watchRecent",1201)&&!first.edit("watchMin",Double.NaN)
                &&!first.edit("watchInvert",2)&&!first.edit("watchChannel",1),"Malformed rule accepted");
        rows.move(first.id(),1);
        first.edit("enabled",0);
        m.edit("watchMatch",1,"");
        var after=VirtualModule.load(VirtualModule.load(m.save()).save());
        h.assertTrue(after.signalRules().save().equals(rows.save())&&after.value("watchMatch")==1,"Rule reload");
        h.assertTrue(after.signalRules().remove(first.id())&&!after.signalRules().remove(first.id())&&after.signalRules().add()!=null,"Remove and retry");
        var config=com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        config.set("modules.heartCore.target_health_sensor",false);
        config.set("modules.survivalHeartCore.target_health_sensor",false);
        dev.sablelife.SableLifeServerConfig.LOADER_SPEC.correct(config);
        dev.sablelife.SableLifeServerConfig.LOADER_SPEC.correct(config);
        h.assertTrue(Boolean.FALSE.equals(config.getRaw("modules.heartCore.target_state_sensor"))
              &&Boolean.FALSE.equals(config.getRaw("modules.survivalHeartCore.target_state_sensor"))
              &&!config.contains("modules.heartCore.target_health_sensor")&&Boolean.TRUE.equals(config.getRaw("modules.redstoneCore.target_state_sensor"))
              && Boolean.TRUE.equals(config.getRaw("modules.redstoneCore.relative_follow")),"Server switches");
        h.succeed();
    }

    @GameTest(template="combat",batch="state_multi")
    public static void stateCombinationAndCombat(GameTestHelper h){
        var core=setup(h);
        var target=pig(h,ModuleArena.corePosition(core).add(3,1,0));
        var other=pig(h,ModuleArena.corePosition(core).add(6,1,0));
        int third=core.wireless().add();
        core.wireless().channel(third).set(6,3);
        core.wireless().channel(third).set(0,1);
        for(int i=0;i<3;i++){
            var m=core.modules().add("target_state_sensor");
            m.edit("target",1,"");m.edit("facingRange",12,"");
            m.edit("watchChannel",i+1,"");m.edit("trigger",0,"");
            m.edit("watchMode",new int[]{0,3,4}[i],"");
            if(i==0){
                var r=m.signalRules().add();r.edit("watchMode",7);r.edit("watchInvert",1);
                m.signalRules().add().edit("enabled",0);
            }
            if(i==1){
                m.edit("watchMatch",1,"");
                m.signalRules().add().edit("watchMode",5);
            }
        }
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->{target.setHealth(5);target.setShiftKeyDown(true);target.swing(net.minecraft.world.InteractionHand.MAIN_HAND);});
        h.runAfterDelay(6,()->{
            h.assertTrue(core.wireless().output(0)==0&&core.wireless().output(1)==15&&core.wireless().output(2)==0,"Swing was not isolated");
            target.setShiftKeyDown(false);
            other.hurt(target.damageSources().mobAttack(target),1);
        });
        h.runAfterDelay(8,()->h.assertTrue(core.wireless().output(0)==15&&core.wireless().output(2)==15,"AND or successful hit"));
        h.runAfterDelay(13,()->{
            h.assertTrue(core.wireless().output(1)==0&&core.wireless().output(2)==0,"Expired event "+core.wireless().output(1)+"/"+core.wireless().output(2));
            target.hurt(other.damageSources().mobAttack(other),1);
        });
        h.runAfterDelay(15,()->{
            h.assertTrue(core.wireless().output(1)==15&&core.wireless().output(2)==0,"Taking damage OR swing");
            target.discard();other.discard();h.succeed();
        });
    }

    @GameTest(template="combat",batch="held_missing")
    public static void heldMissingItemsNeverTriggerInvertedRule(GameTestHelper h){
        var core=setup(h);
        var target=pig(h,ModuleArena.corePosition(core).add(3,1,0));
        target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.item.Items.DIRT.getDefaultInstance());
        for(int i=0;i<2;i++){
            var m=core.modules().add(StateConditions.TYPE);
            m.edit("target",1,"");m.edit("facingRange",12,"");m.edit("watchChannel",i+1,"");m.edit("trigger",0,"");
            var row=m.signalRules().rows().getFirst();
            row.edit("watchMode",StateConditions.HELD);row.edit("watchInvert",1);
            if(i==1){
                var saved=m.signalRules().save();
                saved.getCompound(0).putString("HeldItems","missingmod:blade");
                m.signalRules().load(saved);
                var check=VirtualModule.load(m.save()).signalRules().save();
                h.assertTrue(check.equals(saved),"Lost missing item on reload");
            }
        }
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(6,()->{
            h.assertTrue(core.wireless().output(0)==0&&core.wireless().output(1)==0,"Invalid inverted filter triggered");
            target.discard();h.succeed();
        });
    }

    @GameTest(template="combat",batch="held_edit")
    public static void heldItemsAuthoring(GameTestHelper h) {
        var core=KillHealCapacityGameTests.fixture(h,4);
        var player=KillHealCapacityGameTests.author(h,core);
        var sensor=core.modules().add(StateConditions.TYPE);
        var menu=new SignalRuleMenu(1,player.getInventory(),core,sensor,null);
        var row=sensor.signalRules().rows().getFirst();
        var id=row.id();
        h.assertTrue(!menu.action(player,core.modules().revision(),id,"watchItems",0,"minecraft:stick"),"Wrong condition");
        h.assertTrue(menu.action(player,core.modules().revision(),id,"watchMode",15),"Held mode");
        int rev=core.modules().revision();
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
        String ids=net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().stream()
                .filter(k->!k.toString().equals("minecraft:air")).limit(32).map(Object::toString).collect(java.util.stream.Collectors.joining(","));
        try {
            var send=new ModuleNetworking.Action(1,rev,id,"signal_rule_edit","watchItems",0,ids);
            ModuleNetworking.Action.CODEC.encode(buf,send);
            var a=ModuleNetworking.Action.CODEC.decode(buf);
            h.assertTrue(a.equals(send)&&menu.action(player,a.revision(),id,a.key(),0,a.text()),"Item packet");
            h.assertTrue(row.items().size()==32 && !menu.action(player,rev,id,"watchItems",0,""),"Stale request");
            String max="x".repeat(HeldItemFilter.TEXT_LIMIT);
            var packet=new ModuleNetworking.Action(1,rev,id,"signal_rule_edit","watchItems",0,max);
            ModuleNetworking.Action.CODEC.encode(buf,packet);
            h.assertTrue(packet.equals(ModuleNetworking.Action.CODEC.decode(buf)),"Packet limit");
            boolean rejected=false;
            try {ModuleNetworking.Action.CODEC.encode(buf,new ModuleNetworking.Action(1,rev,id,"signal_rule_edit","watchItems",0,max+"x"));}
            catch(io.netty.handler.codec.EncoderException ex){rejected=true;}
            h.assertTrue(rejected,"Oversized packet");
        } finally {buf.release();}
        for(var bad:List.of(ids+",minecraft:nether_star","missing:test","minecraft:air","minecraft:stick,minecraft:stick","minecraft:stick,", "x".repeat(129)))
            h.assertTrue(!menu.action(player,core.modules().revision(),id,"watchItems",0,bad),"Accepted invalid item list");
        h.assertTrue(!row.edit("watchHand",4)&&!row.edit("watchHand",.5)&&row.edit("watchHand",3),"Invalid hand");
        var reload=VirtualModule.load(VirtualModule.load(sensor.save()).save()).signalRules().find(id);
        h.assertTrue(reload.items().equals(row.items())&&reload.value("watchHand")==3,"List changed on reload");
        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        h.assertTrue(!menu.action(player,core.modules().revision(),id,"watchItems",0,""),"Spectator edited items");
        h.succeed();
    }

    private static void hands(GameTestHelper h,boolean owner,int hand,boolean invert){
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        var player=TestActors.creative(h.getLevel());
        player.setPos(start.add(2,1,2));player.setNoGravity(true);
        if(owner){h.getLevel().addNewPlayer(player);core.relations().ownerName(player.getGameProfile().getName());}
        net.minecraft.world.entity.LivingEntity target=owner?player:pig(h,start.add(3,1,0));
        for(int i=0;i<2;i++){
            var m=core.modules().add(StateConditions.TYPE);
            m.edit("target",owner?4:1,"");m.edit("facingRange",12,"");
            m.edit("watchChannel",i+1,"");m.edit("trigger",0,"");
            var row=m.signalRules().rows().getFirst();
            row.edit("watchMode",i==0?15:16);row.edit("watchHand",hand);row.edit("watchInvert",invert?1:0);
            if(i==0){
                var menu=new SignalRuleMenu(1,player.getInventory(),core,m,null);
                h.assertTrue(menu.action(player,core.modules().revision(),row.id(),"watchItems",0,"minecraft:stick,minecraft:shield"),"Item edit");
                var extra=m.signalRules().add();extra.edit("watchMode",7);
                if(owner)m.edit("watchMatch",1,"");else extra.edit("watchInvert",1);
            }
        }
        ContactSensorGameTests.activate(h,core);
        var main=net.minecraft.world.InteractionHand.MAIN_HAND;
        var off=net.minecraft.world.InteractionHand.OFF_HAND;
        for(int i=0;i<5;i++){
            int mask=i%4,t=i*5+3;
            h.runAfterDelay(t,()->{
                target.setItemInHand(main,(mask&1)==0?net.minecraft.world.item.ItemStack.EMPTY:net.minecraft.world.item.Items.STICK.getDefaultInstance());
                target.setItemInHand(off,(mask&2)==0?net.minecraft.world.item.ItemStack.EMPTY:net.minecraft.world.item.Items.SHIELD.getDefaultInstance());
            });
            h.runAfterDelay(t+3,()->{
                int held=testHands(mask,hand)^invert?15:0;
                int empty=testHands(3-mask,hand)^invert?15:0;
                h.assertTrue(core.wireless().output(0)==held && core.wireless().output(1)==empty,
                        "Mask "+mask+" expected "+held+"/"+empty+" got "+core.wireless().output(0)+"/"+core.wireless().output(1));
            });
        }
        h.runAfterDelay(27,()->{
            target.setItemInHand(main,net.minecraft.world.item.Items.DIRT.getDefaultInstance());
            target.setItemInHand(off,net.minecraft.world.item.Items.DIRT.getDefaultInstance());
        });
        h.runAfterDelay(30,()->{
            int expected=invert?15:0;
            h.assertTrue(core.wireless().output(0)==expected&&core.wireless().output(1)==expected,"Non-listed item treated as listed or empty");
            target.discard();h.succeed();
        });
    }
    private static boolean testHands(int mask,int hand){
        return switch(hand){case 0->(mask&1)!=0;case 1->(mask&2)!=0;case 2->mask!=0;default->mask==3;};
    }
    @GameTest(template="combat",batch="hands_main") public static void handsMain(GameTestHelper h){hands(h,false,0,false);}
    @GameTest(template="combat",batch="hands_off") public static void handsOff(GameTestHelper h){hands(h,true,1,false);}
    @GameTest(template="combat",batch="hands_either") public static void handsEither(GameTestHelper h){hands(h,false,2,true);}
    @GameTest(template="combat",batch="hands_both") public static void handsBoth(GameTestHelper h){hands(h,true,3,false);}
}
