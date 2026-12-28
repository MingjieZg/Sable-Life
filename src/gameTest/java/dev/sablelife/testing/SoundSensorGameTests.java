package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.GameType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("sablelife_contact_tests")
@PrefixGameTestTemplate(false)
public final class SoundSensorGameTests {
    @GameTest(template="combat",batch="sound_reset")
    public static void wirelessRestartDoesNotReplaySound(GameTestHelper h) {
        wirelessRestart(h,false);
    }

    @GameTest(template="combat",batch="sound_reset_menu")
    public static void wirelessMenuDoesNotReplaySound(GameTestHelper h) {
        wirelessRestart(h,true);
    }

    private static void wirelessRestart(GameTestHelper h,boolean viaMenu) {
        var core=ContactSensorGameTests.core(h,viaMenu?SableLife.REDSTONE_CORE.get():SableLife.HEART.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("sensorChannel",1,"");
        sensor.edit("hearCooldown",40,"");
        var reader=link(core,sensor,"navigation");
        var player=TestActors.creative(h.getLevel());
        var at=ModuleArena.corePosition(core);
        player.setPos(at.add(3,0,0));
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->player.gameEvent(GameEvent.STEP));
        h.runAfterDelay(5,()->{
            h.assertTrue(core.wireless().output(0)==15,"No initial signal");
            var menu=viaMenu?new dev.sablelife.heart.HeartWirelessMenu(1,player.getInventory(),core):null;
            if(viaMenu)h.assertTrue(menu.clickMenuButton(player,7<<16),"Master off rejected");
            else core.wireless().master(false);
            player.setPos(at.add(4,0,0));
            player.gameEvent(GameEvent.STEP);
            if(viaMenu)h.assertTrue(menu.clickMenuButton(player,(7<<16)|1),"Master on rejected");
            else core.wireless().master(true);
            h.assertTrue(core.modules().soundPoint(core,reader)==null,"Old sound survived wireless restart");
        });
        h.runAfterDelay(7,()->{
            h.assertTrue(core.wireless().output(0)==0,"Old channel reasserted");
            player.setPos(at.add(5,0,0));
            player.gameEvent(GameEvent.STEP);
            h.assertTrue(player.position().equals(core.modules().soundPoint(core,reader)),"Stale cooldown or lost listener");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_creative")
    public static void creativeSources(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.REDSTONE_CORE.get(),3);
        var sensor=core.modules().add("sound_sensor");
        var enabled=core.modules().add("sound_sensor");
        enabled.edit("hearCreative",1,"");
        var raw=core.modules().add("sound_sensor");
        raw.edit("hearCategories",SoundCategories.ALLOW,"minecraft:block.stone.step");
        var byId=link(core,raw,"navigation");
        var off=link(core,sensor,"navigation");
        var on=link(core,enabled,"navigation");
        for(var s:List.of(sensor,enabled))
            s.edit("hearCategories",SoundCategories.STEPS|SoundCategories.IMPACT|SoundCategories.SHOT,"");
        var player=TestActors.creative(level);
        var author=TestActors.creative(level);
        author.setPos(ModuleArena.corePosition(core));
        var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            var at=ModuleArena.corePosition(core);
            var arrow=new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW,level);
            arrow.setOwner(player);
            boolean guns=net.neoforged.fml.ModList.get().isLoaded("tacz");
            for(boolean creative:List.of(true,false)){
                player.setGameMode(creative?net.minecraft.world.level.GameType.CREATIVE:net.minecraft.world.level.GameType.SURVIVAL);
                h.assertTrue(player.isCreative()==creative,"Wrong game mode");
                player.setPos(at.add(2,0,1));
                level.playSound(null,player,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
                var attached=core.modules().soundPoint(core,byId);
                h.assertTrue(creative?attached==null:player.position().equals(attached),"ID filter ignored game mode");
                for(int i=0;i<(guns?3:2);i++){
                    var point=at.add(1+i+(creative?0:3),0,0);
                    player.setPos(point);
                    if(i==0)player.gameEvent(GameEvent.STEP);
                    else if(i==1)level.gameEvent(arrow,GameEvent.PROJECTILE_LAND,point);
                    else fireEvent(player);
                    h.assertTrue(point.equals(core.modules().soundPoint(core,on)),"Opt-in missed "+i+" creative="+creative);
                    var heard=core.modules().soundPoint(core,off);
                    h.assertTrue(creative?heard==null:point.equals(heard),"Default filter failed "+i+" creative="+creative);
                }
            }
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),"edit","hearCreative",1,""),"Enable rejected");
        });
        h.runAfterDelay(6,()->{
            player.setPos(ModuleArena.corePosition(core).add(2,0,0));
            player.gameEvent(GameEvent.STEP);
            h.assertTrue(player.position().equals(core.modules().soundPoint(core,off)),"Enable failed");
            h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),"edit","hearCreative",0,""),"Disable rejected");
            h.assertTrue(core.modules().soundPoint(core,off)==null,"Stale creative point");
        });
        h.runAfterDelay(9,()->{
            player.gameEvent(GameEvent.STEP);
            h.assertTrue(core.modules().soundPoint(core,off)==null,"Disable failed");
            h.succeed();
        });
    }

    private static void fireEvent(net.minecraft.world.entity.LivingEntity player) {
        try {
            var type=Class.forName("com.tacz.guns.api.event.common.GunFireEvent").asSubclass(net.neoforged.bus.api.Event.class);
            var event=type.getConstructor(net.minecraft.world.entity.LivingEntity.class,ItemStack.class,net.neoforged.fml.LogicalSide.class)
                    .newInstance(player,ItemStack.EMPTY,net.neoforged.fml.LogicalSide.SERVER);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
        } catch(ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    @GameTest(template="combat",batch="sound_actor")
    public static void projectileOwnerAndSpectator(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var owner=TestActors.creative(level);
        core.relations().ownerName(owner.getGameProfile().getName());
        var guest=net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SoundGuest"));
        var readers=new ArrayList<VirtualModule>();
        for(int i=0;i<3;i++){
            var sensor=core.modules().add("sound_sensor");
            sensor.edit("hearCreative",1,"");
            sensor.edit("hearWho",i,"");
            sensor.edit("hearCategories",SoundCategories.IMPACT|SoundCategories.STEPS,"");
            readers.add(link(core,sensor,"navigation"));
        }
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            var at=ModuleArena.corePosition(core);
            guest.setPos(at.add(2,0,0));
            guest.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            guest.gameEvent(GameEvent.STEP);
            h.assertTrue(core.modules().soundPoint(core,readers.getFirst())==null,"Spectator heard");
            guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            var arrow=new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW,level);
            for(int i=0;i<3;i++){
                arrow.setOwner(i==0?null:i==1?owner:guest);
                var hit=at.add(3+i,0,0);
                level.gameEvent(arrow,GameEvent.PROJECTILE_LAND,hit);
                for(int j=0;j<3;j++)
                    h.assertTrue(hit.equals(core.modules().soundPoint(core,readers.get(j)))==(j==0||j==i),
                            "Projectile shooter "+i+" listener "+j);
            }
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_ids")
    public static void multipleIdsAndCooldown(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var readers=new ArrayList<VirtualModule>();
        for(int mode:List.of(SoundCategories.ALLOW,SoundCategories.DENY)){
            var sensor=core.modules().add("sound_sensor");
            sensor.edit("hearCreative",1,"");
            h.assertTrue(sensor.edit("hearCategories",mode,"minecraft:block.anvil.land,minecraft:block.anvil.use"),"Two IDs rejected");
            sensor.edit("hearCooldown",4,"");
            readers.add(link(core,sensor,"navigation"));
        }
        var at=ModuleArena.corePosition(core);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            level.playSound(null,at.x,at.y,at.z,SoundEvents.ANVIL_USE,SoundSource.BLOCKS,0,1);
            h.assertTrue(core.modules().soundPoint(core,readers.getFirst())==null,"Zero-volume sound heard");
            level.playSound(null,at.x,at.y,at.z,SoundEvents.ANVIL_USE,SoundSource.BLOCKS,1,1);
            level.playSound(null,at.x+1,at.y,at.z,SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,1,1);
            level.playSound(null,at.x+2,at.y,at.z,SoundEvents.STONE_STEP,SoundSource.BLOCKS,1,1);
            h.assertTrue(at.equals(core.modules().soundPoint(core,readers.getFirst())),"Second ID or cooldown failed");
            h.assertTrue(at.add(2,0,0).equals(core.modules().soundPoint(core,readers.getLast())),"Blacklist consumed cooldown");
        });
        h.runAfterDelay(7,()->{
            level.playSound(null,at.x+3,at.y,at.z,SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,1,1);
            h.assertTrue(at.add(3,0,0).equals(core.modules().soundPoint(core,readers.getFirst())),"First ID at cooldown boundary");
            h.assertTrue(at.add(2,0,0).equals(core.modules().soundPoint(core,readers.getLast())),"Blacklist leaked first ID");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_crouch")
    public static void crouchingStepsAreSilent(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearCategories",SoundCategories.STEPS|SoundCategories.MOTION|SoundCategories.PLACE,"");
        sensor.edit("hearCooldown",10,"");
        var reader=link(core,sensor,"navigation");
        var raw=core.modules().add("sound_sensor");
        raw.edit("hearCreative",1,"");
        raw.edit("hearCategories",SoundCategories.SOURCE|SoundCategories.sourceBit(SoundSource.PLAYERS),"");
        var playerSounds=link(core,raw,"navigation");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            var p=TestActors.creative(level);
            var floor=net.minecraft.core.BlockPos.containing(ModuleArena.corePosition(core)).east(4).below();
            for(int i=0;i<7;i++)level.setBlockAndUpdate(floor.east(i),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            p.setPos(floor.above().getBottomCenter());
            p.setShiftKeyDown(true);
            for(int i=0;i<16;i++){
                p.setOnGround(true);
                p.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(.25,-.08,0));
            }
            h.assertTrue(core.modules().soundPoint(core,reader)==null,"Sneaking walk triggered sensor");
            p.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            p.setPos(floor.above().getBottomCenter());
            for(int i=0;i<35;i++){
                p.setOnGround(true);
                p.move(net.minecraft.world.entity.MoverType.PLAYER,new net.minecraft.world.phys.Vec3(.1,0,0));
            }
            p.playSound(SoundEvents.STONE_STEP,0.15F,1);
            h.assertTrue(core.modules().soundPoint(core,playerSounds)==null,"Positional sneaking step leaked");
            p.gameEvent(GameEvent.STEP);
            h.assertTrue(core.modules().soundPoint(core,reader)==null,"Sneaking STEP triggered sensor");
            level.playSound(null,p,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
            h.assertTrue(core.modules().soundPoint(core,playerSounds)==null,"Sneaking step sound leaked");
            p.gameEvent(GameEvent.BLOCK_PLACE);
            h.assertTrue(p.position().equals(core.modules().soundPoint(core,reader)),"Crouching placement muted or cooldown consumed");
            p.setShiftKeyDown(false);
            level.playSound(null,p,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
            h.assertTrue(p.position().equals(core.modules().soundPoint(core,playerSounds)),"Standing step lost");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_hostile")
    public static void hostileOnlyAfterMovement(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.REDSTONE_CORE.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearWho",2,"");
        var reader=link(core,sensor,"navigation");
        var explicit=core.modules().add("sound_sensor");
        explicit.edit("hearCreative",1,"");
        explicit.edit("hearCategories",SoundCategories.ALLOW,"minecraft:block.stone.step");
        var byId=link(core,explicit,"navigation");
        var everyone=core.modules().add("sound_sensor");
        everyone.edit("hearCreative",1,"");
        everyone.edit("hearCategories",SoundCategories.SOURCE|SoundCategories.sourceBit(SoundSource.HOSTILE),"");
        var hostile=link(core,everyone,"navigation");
        var author=TestActors.creative(level);
        var at=ModuleArena.corePosition(core);
        author.setPos(at);
        var guest=TestActors.creative(level);
        guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        guest.setPos(at.add(3,0,0));
        var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            guest.gameEvent(GameEvent.STEP);
            h.assertTrue(guest.position().equals(core.modules().soundPoint(core,reader)),"Missing initial movement");
            int mask=SoundCategories.mask(sensor)|SoundCategories.SOURCE|SoundCategories.sourceBit(SoundSource.HOSTILE);
            h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),"edit","hearCategories",mask,""),"Source edit rejected");
            h.assertTrue(core.modules().soundPoint(core,reader)==null,"Old step retained");
        });
        h.runAfterDelay(6,()->{
            guest.gameEvent(GameEvent.STEP);
            level.playSound(null,guest,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
            h.assertTrue(core.modules().soundPoint(core,reader)==null,"Player matched Hostile");
            guest.setPos(at.add(4,0,0));
            level.playSound(null,guest,SoundEvents.STONE_STEP,SoundSource.HOSTILE,1,1);
            h.assertTrue(core.modules().soundPoint(core,reader)==null,"Player attached to a hostile sound matched Hostile");
            h.assertTrue(core.modules().soundPoint(core,hostile)==null,"Everyone heard player as hostile");
            h.assertTrue(guest.position().equals(core.modules().soundPoint(core,byId)),"Explicit sound ID lost");
            var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            zombie.setPos(at.add(-3,0,0));
            level.playSound(null,zombie,SoundEvents.ZOMBIE_AMBIENT,SoundSource.HOSTILE,1,1);
            h.assertTrue(zombie.position().equals(core.modules().soundPoint(core,reader)),"Missing hostile sound");
            level.playSound(null,at.x,at.y,at.z,SoundEvents.ZOMBIE_AMBIENT,SoundSource.HOSTILE,1,1);
            h.assertTrue(at.equals(core.modules().soundPoint(core,hostile)),"Anonymous hostile sound lost");
            h.assertTrue(zombie.position().equals(core.modules().soundPoint(core,reader)),"Anonymous sound attributed to non-owner");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_categories")
    public static void categoryFilters(GameTestHelper h){
        var level=h.getLevel();
        var c=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var origin=ModuleArena.corePosition(c);
        var player=TestActors.creative(level);
        player.setPos(origin);
        var listeners=new ArrayList<VirtualModule>();
        for(var group:SoundCategories.GROUPS){
            var s=c.modules().add("sound_sensor");
            s.edit("hearCreative",1,"");
            h.assertTrue(s.edit("hearCategories",group.bits(),""),"Group edit "+group);
            listeners.add(link(c,s,"navigation"));
        }
        for(int i=0;i<3;i++){
            var s=c.modules().add("sound_sensor");
            s.edit("hearCreative",1,"");
            h.assertTrue(s.edit("hearCategories",i==1?SoundCategories.DENY:SoundCategories.ALLOW,"minecraft:block.anvil.land"),"Filter edit");
            if(i==2)s.edit("hearWho",2,"");
            listeners.add(link(c,s,"navigation"));
        }
        ContactSensorGameTests.activate(h,c);
        h.runAfterDelay(3,()->{
            var events=List.of(GameEvent.HIT_GROUND,GameEvent.SWIM,GameEvent.ITEM_INTERACT_START,GameEvent.INSTRUMENT_PLAY,
                    GameEvent.BLOCK_PLACE,GameEvent.BLOCK_DESTROY,GameEvent.BLOCK_OPEN,GameEvent.CONTAINER_OPEN,
                    GameEvent.PROJECTILE_SHOOT,GameEvent.EXPLODE,GameEvent.PROJECTILE_LAND,GameEvent.ENTITY_DAMAGE);
            for(int i=0;i<events.size();i++){
                if(i==2)continue; // Real food use is exercised in eatAndHorn.
                var at=origin.add(i+1,0,0);
                level.gameEvent(player,events.get(i),at);
                for(int j=0;j<listeners.size();j++)
                    h.assertTrue(at.equals(c.modules().soundPoint(c,listeners.get(j)))==(i==j),"Event "+i+" listener "+j);
            }
            var at=origin.add(2,1,0);
            level.playSound(null,at.x,at.y,at.z,net.minecraft.sounds.SoundEvents.ANVIL_LAND,net.minecraft.sounds.SoundSource.BLOCKS,1,1);
            h.assertTrue(at.equals(c.modules().soundPoint(c,listeners.get(12))),"Whitelist");
            h.assertTrue(!at.equals(c.modules().soundPoint(c,listeners.get(13))),"Blacklist");
            h.assertTrue(c.modules().soundPoint(c,listeners.get(14))==null,"Anonymous attributed to non-owner");
            level.playSound(null,at.x,at.y,at.z,net.minecraft.sounds.SoundEvents.ANVIL_USE,net.minecraft.sounds.SoundSource.BLOCKS,1,1);
            h.assertTrue(at.equals(c.modules().soundPoint(c,listeners.get(13))),"Blacklist rejected other sound");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_source")
    public static void nativeSources(GameTestHelper h){
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var at=ModuleArena.corePosition(core);
        var readers=new ArrayList<VirtualModule>();
        for(var group:SoundCategories.SOURCES){
            var m=core.modules().add("sound_sensor");
            m.edit("hearCreative",1,"");
            int value=SoundCategories.SOURCE|group.bits()|SoundCategories.PLACE;
            h.assertTrue(m.edit("hearCategories",value,""),"Edit "+group.key());
            h.assertTrue(SoundCategories.mask(VirtualModule.load(m.save()))==value,"Load "+group.key());
            readers.add(link(core,m,"navigation"));
        }
        var inactive=core.modules().add("sound_sensor");
        inactive.edit("hearCreative",1,"");
        inactive.edit("hearCategories",SoundCategories.SOURCE_BITS|SoundCategories.PLACE,"");
        var byEvent=link(core,inactive,"navigation");
        var white=core.modules().add("sound_sensor");
        white.edit("hearCreative",1,"");
        white.edit("hearCategories",SoundCategories.SOURCE_BITS|SoundCategories.ALLOW,"minecraft:block.anvil.land");
        var byId=link(core,white,"navigation");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            var player=TestActors.creative(level);
            player.setPos(at);
            level.gameEvent(player,GameEvent.BLOCK_PLACE,at);
            h.assertTrue(at.equals(core.modules().soundPoint(core,byEvent)),"Inactive source settings hid events");
            for(var reader:readers)h.assertTrue(core.modules().soundPoint(core,reader)==null,"Event leaked");
            int i=0;
            for(var source:net.minecraft.sounds.SoundSource.values()){
                var pos=at.add(++i,0,0);
                level.playSound(null,pos.x,pos.y,pos.z,net.minecraft.sounds.SoundEvents.ANVIL_LAND,source,1,1);
                for(int j=0;j<readers.size();j++){
                    boolean expected=SoundCategories.SOURCES.get(j).key().equalsIgnoreCase(source.name());
                    h.assertTrue(pos.equals(core.modules().soundPoint(core,readers.get(j)))==expected,"Source "+source+" at "+j);
                }
                h.assertTrue(pos.equals(core.modules().soundPoint(core,byId)),"ID mode with remembered sources");
                h.assertTrue(at.equals(core.modules().soundPoint(core,byEvent)),"Raw sound leaked");
            }
            h.succeed();
        });
    }

    @GameTest(template="combat",timeoutTicks=100,batch="sound_switch")
    public static void interactions(GameTestHelper h) {
       System.out.println("Sound interaction test loaded "+VirtualModule.class.getProtectionDomain().getCodeSource().getLocation());
       var l=h.getLevel();
       var c=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
       var readers=new java.util.ArrayList<VirtualModule>();
       // Keep the core above the test arena. Otherwise its landing sound can
       // replace the lever position before the next assertion.
       var support=BlockPos.containing(ModuleArena.corePosition(c)).below();
       l.setBlockAndUpdate(support,Blocks.STONE.defaultBlockState());
       int use=SoundCategories.USE, blocks=SoundCategories.sourceBit(SoundSource.BLOCKS);
       for(int bits:new int[]{use,use|SoundCategories.sourceBit(SoundSource.PLAYERS),use|blocks,blocks, use|blocks}){
           var s=c.modules().add("sound_sensor");
           s.edit("hearRange",16,"");
           s.edit(SoundCategories.EDIT,bits,"|");
           if(readers.size()==4)s.edit("hearCreative",1,"");
           var r=c.modules().add("navigation");
           r.soundLink(s.id());
           readers.add(r);
       }
       ContactSensorGameTests.activate(h,c);
       var p=TestActors.creative(l);
       var a=BlockPos.containing(ModuleArena.corePosition(c)).east(3);
       java.util.function.IntFunction<net.minecraft.world.phys.Vec3> point=i->c.modules().soundPoint(c,readers.get(i));
       h.runAfterDelay(4,()->{
           for(int i=0;i<10;i++)l.setBlockAndUpdate(a.east(i).below(),Blocks.STONE.defaultBlockState());
           p.setPos(a.getBottomCenter());
           l.addNewPlayer(p);
           for(int i=0;i<20;i++){
               p.setOnGround(true);
               p.move(net.minecraft.world.entity.MoverType.PLAYER,new net.minecraft.world.phys.Vec3(.15,-.08,0));
           }
           p.gameEvent(GameEvent.STEP);
           p.playSound(SoundEvents.STONE_STEP,1,1);
       });
       h.runAfterDelay(8,()->{
           l.playSound(null,p.getX(),p.getY(),p.getZ(),SoundEvents.STONE_STEP,SoundSource.BLOCKS,1,1);
           for(int i=0;i<4;i++)h.assertTrue(point.apply(i)==null,"Creative walk "+i);
           var at=a.east(1);
           l.setBlockAndUpdate(at,Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE,net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
           ((LeverBlock)Blocks.LEVER).pull(l.getBlockState(at),l,at,p);
       });
       h.runAfterDelay(12,()->{
           for(int i=0;i<4;i++)h.assertTrue(point.apply(i)==null,"Creative lever "+i+" "+point.apply(i));
           h.assertTrue(a.east(1).getCenter().equals(point.apply(4)),"Opt-in lever lost");
           var at=a.east(5);
           l.setBlockAndUpdate(at,Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
           p.setPos(at.getBottomCenter());
           l.getBlockState(at).entityInside(l,at,p);
       });
       h.runAfterDelay(16,()->{
           for(int i=0;i<4;i++)h.assertTrue(point.apply(i)==null,"Creative pressure "+i+" "+point.apply(i));
           h.assertTrue(a.east(5).getCenter().equals(point.apply(4)),"Opt-in plate lost");
           p.setPos(a.getBottomCenter());
       });
       h.runAfterDelay(38,()->{
           h.assertTrue(!l.getBlockState(a.east(5)).getValue(PressurePlateBlock.POWERED),"Plate still down");
           for(int i=0;i<4;i++)h.assertTrue(point.apply(i)==null,"Creative plate release "+i+" "+point.apply(i));
           p.setGameMode(GameType.SURVIVAL);
           var at=a.east(7);
           l.setBlockAndUpdate(at,Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE,net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
           ((LeverBlock)Blocks.LEVER).pull(l.getBlockState(at),l,at,p);
       });
       h.runAfterDelay(42,()->{
           for(int i=0;i<5;i++)h.assertTrue(a.east(7).getCenter().equals(point.apply(i)),"Survival lever lost "+i);
           var at=a.east(1);
           ((LeverBlock)Blocks.LEVER).pull(l.getBlockState(at),l,at,null);
       });
       h.runAfterDelay(46,()->{
           System.out.println("SWITCH center="+ModuleArena.corePosition(c)+" expected="+a.east(1).getCenter()+" results="+java.util.stream.IntStream.range(0,5).mapToObj(point).toList());
           for(int i=0;i<5;i++)h.assertTrue(a.east(1).getCenter().equals(point.apply(i)),"Unowned lever lost "+i+" got "+point.apply(i));
           l.removePlayerImmediately(p,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
           h.succeed();
       });
    }

    @GameTest(template="combat",batch="sound_anonymous")
    public static void anonymousCreativeFootsteps(GameTestHelper h){
        var level=h.getLevel();
        var c=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var readers=new ArrayList<VirtualModule>();
        for(int i=0;i<3;i++){
            var m=c.modules().add("sound_sensor");
            m.edit("hearCreative",i==1?1:0,"");
            if (i==2) m.edit(SoundCategories.EDIT,0,"minecraft:block.stone.step|");
            else m.edit(SoundCategories.EDIT,SoundCategories.sourceBit(SoundSource.PLAYERS),"|");
            readers.add(link(c,m,"navigation"));
        }
        ContactSensorGameTests.activate(h,c);
        h.runAfterDelay(4,()->{
            var a=ModuleArena.corePosition(c).add(3,0,0);
            var b=a.add(.25,0,0);
            var creative=TestActors.creative(level);
            var survival=TestActors.creative(level);
            survival.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            creative.setPos(a);
            survival.setPos(b);
            level.addNewPlayer(creative);
            level.addNewPlayer(survival);
            try {
                level.playSound(null,a.x,a.y,a.z,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
                for(int i=0;i<3;i++)
                    h.assertTrue((i==1?a.equals(c.modules().soundPoint(c,readers.get(i))):c.modules().soundPoint(c,readers.get(i))==null),"Creative positional filter "+i);
                survival.setShiftKeyDown(true);
                level.playSound(null,b.x,b.y,b.z,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
                h.assertTrue(c.modules().soundPoint(c,readers.getFirst())==null,"Sneaking positional sound");
                survival.setShiftKeyDown(false);
                level.playSound(null,b.x,b.y,b.z,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
                for(var r:readers)h.assertTrue(b.equals(c.modules().soundPoint(c,r)),"Survival near creative silenced");
                var far=a.add(4,0,0);
                level.playSound(null,far.x,far.y,far.z,SoundEvents.STONE_STEP,SoundSource.PLAYERS,1,1);
                for(var r:readers)h.assertTrue(far.equals(c.modules().soundPoint(c,r)),"Unattributed distant sound lost");
            } finally {
                level.removePlayerImmediately(creative,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                level.removePlayerImmediately(survival,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            }
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_mixed")
    public static void mixedSources(GameTestHelper h){
        var level=h.getLevel();
        var c=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var m=c.modules().add("sound_sensor");
        var reader=link(c,m,"navigation");
        int bits=SoundCategories.PLACE|SoundCategories.STEPS|SoundCategories.sourceBit(SoundSource.HOSTILE)
                |SoundCategories.sourceBit(SoundSource.PLAYERS);
        String lists="minecraft:block.anvil.land,minecraft:block.stone.step|minecraft:block.stone.step";
        h.assertTrue(m.edit(SoundCategories.EDIT,bits,lists),"Mix rejected");
        var excluded=c.modules().add("sound_sensor");
        excluded.edit(SoundCategories.EDIT,0,"|minecraft:block.stone.step");
        var blacklistOnly=link(c,excluded,"navigation");
        var clone=VirtualModule.load(VirtualModule.load(m.save()).save());
        h.assertTrue(SoundCategories.mask(clone)==(SoundCategories.MIX|bits)
                && clone.text("hearIds").equals(lists.split("[|]")[0])
                && clone.text(SoundCategories.BLOCKED).equals("minecraft:block.stone.step"),"Mixed reload");
        var p=TestActors.creative(level);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var at=ModuleArena.corePosition(c);
        ContactSensorGameTests.activate(h,c);
        h.runAfterDelay(4,()->{
            p.setPos(at.add(2,0,0));
            p.gameEvent(GameEvent.STEP);
            p.playSound(SoundEvents.STONE_STEP,1,1);
        });
        h.runAfterDelay(7,()->{
            h.assertTrue(c.modules().soundPoint(c,reader)==null,"Blacklist bypassed by earlier event");
            p.playSound(SoundEvents.STONE_STEP,1,1);
            p.gameEvent(GameEvent.STEP);
        });
        h.runAfterDelay(10,()->{
            h.assertTrue(c.modules().soundPoint(c,reader)==null,"Blacklist bypassed by later event");
            h.assertTrue(c.modules().soundPoint(c,blacklistOnly)==null,"Blacklist alone admitted banned ID");
            level.gameEvent(p,GameEvent.BLOCK_PLACE,at);
        });
        h.runAfterDelay(13,()->{
            h.assertTrue(at.equals(c.modules().soundPoint(c,reader)),"Game event lost");
            var a=at.add(3,0,0);
            level.playSound(null,a.x,a.y,a.z,SoundEvents.ZOMBIE_AMBIENT,SoundSource.HOSTILE,1,1);
        });
        h.runAfterDelay(16,()->{
            h.assertTrue(at.add(3,0,0).equals(c.modules().soundPoint(c,reader)),"Hostile sound lost");
            var a=at.add(4,0,0);
            level.playSound(null,a.x,a.y,a.z,SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,1,1);
        });
        h.runAfterDelay(19,()->{
            h.assertTrue(at.add(4,0,0).equals(c.modules().soundPoint(c,reader)),"Whitelist lost");
            h.assertTrue(at.add(4,0,0).equals(c.modules().soundPoint(c,blacklistOnly)),"Blacklist alone muted others");
            var pos=at.add(5,0,0);
            level.playSound(null,pos.x,pos.y,pos.z,SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,1,1);
            level.playSound(null,pos.x,pos.y,pos.z,SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,1,1);
        });
        h.runAfterDelay(22,()->{
            h.assertTrue(at.add(5,0,0).equals(c.modules().soundPoint(c,reader)),"Combined source/ID match lost");
            // One ID-less action plus its audio must not replay on the following tick.
            p.setPos(at.add(6,0,0));
            p.gameEvent(GameEvent.BLOCK_PLACE);
            p.playSound(SoundEvents.STONE_PLACE,1,1);
        });
        h.runAfterDelay(25,()->{
            h.assertTrue(at.add(6,0,0).equals(c.modules().soundPoint(c,reader)),"Placement not heard");
            var next=at.add(7,0,0);
            level.gameEvent(p,GameEvent.BLOCK_PLACE,next);
        });
        h.runAfterDelay(29,()->{
            h.assertTrue(at.add(7,0,0).equals(c.modules().soundPoint(c,reader)),"Old match replayed");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_codec")
    public static void soundFilterUpgrade(GameTestHelper h){
        var old=new VirtualModule("sound_sensor").save();
        var settings=old.getCompound("Settings");
        h.assertTrue(settings.contains("hearCreative") && settings.getDouble("hearCreative")==0,"New sensor must save Off");
        h.assertTrue(VirtualModule.load(old.copy()).value("hearCreative")==0,"Off lost on reload");
        settings.remove("hearCreative");
        h.assertTrue(VirtualModule.load(VirtualModule.load(old.copy()).save()).value("hearCreative")==1,"Legacy sensor lost creative sounds");
        settings.remove("hearCategories");
        settings.putDouble("hearEating",0);
        var s=VirtualModule.load(old);
        h.assertTrue(SoundCategories.mask(VirtualModule.load(s.save()))==13,"Legacy filter widened");
        String text=("a:"+"b".repeat(125)+",").repeat(3)+"a:"+"b".repeat(126);
        h.assertTrue(text.length()==512 && s.edit("hearCategories",SoundCategories.ALLOW+13,text),"Max length");
        var clone=VirtualModule.load(s.save());
        h.assertTrue(clone.text("hearIds").equals(text)&&SoundCategories.mask(clone)==SoundCategories.ALLOW+13,"Reload");
        for(String bad:List.of("",text+"x","minecraft:","Bad:Id","a:b,".repeat(16)+"a:c"))
            h.assertTrue(!s.edit("hearCategories",SoundCategories.DENY,bad),"Bad input "+bad.length());
        for(double bad:new double[]{-1,0.5,98304,SoundCategories.SOURCE|SoundCategories.ALLOW,1<<29,Double.NaN,Double.POSITIVE_INFINITY})
            h.assertTrue(!s.edit("hearCategories",bad,text),"Bad mask");
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
        try{
            for(int value:List.of(0,1)){
                var toggle=new ModuleNetworking.Action(1,1,s.id(),"edit","hearCreative",value,"");
                ModuleNetworking.Action.CODEC.encode(buf,toggle);
                h.assertTrue(toggle.equals(ModuleNetworking.Action.CODEC.decode(buf)),"Creative toggle packet");
            }
            String both=text+"|"+text;
            var max=new ModuleNetworking.Action(1,1,s.id(),"edit",SoundCategories.EDIT,0,both);
            ModuleNetworking.Action.CODEC.encode(buf,max);
            h.assertTrue(max.equals(ModuleNetworking.Action.CODEC.decode(buf)) && s.edit(SoundCategories.EDIT,0,both),"Max mixed lists");
            h.assertTrue(!s.edit(SoundCategories.EDIT,0,both+"a") && !s.edit(SoundCategories.EDIT,0,"a:b||x:y")
                    && !s.edit(SoundCategories.EDIT,SoundCategories.ALLOW,"|"),"Bad mix accepted");
            boolean tooLong=false;
            try{ModuleNetworking.Action.CODEC.encode(buf,new ModuleNetworking.Action(1,1,s.id(),"edit",SoundCategories.EDIT,0,both+"x"));}
            catch(io.netty.handler.codec.EncoderException expected){tooLong=true;}
            h.assertTrue(tooLong,"Oversize combined packet");
            buf.clear(); // Encoding an oversized payload can leave its header in the buffer.
            var packet=new ModuleNetworking.Action(1,1,s.id(),"edit","hearCategories",SoundCategories.ALLOW,text);
            ModuleNetworking.Action.CODEC.encode(buf,packet);
            h.assertTrue(packet.equals(ModuleNetworking.Action.CODEC.decode(buf)),"Packet round trip");
            boolean rejected=false;
            try{ModuleNetworking.Action.CODEC.encode(buf,new ModuleNetworking.Action(1,1,s.id(),"edit","hearCategories",0,text+"x"));}
            catch(io.netty.handler.codec.EncoderException expected){rejected=true;}
            h.assertTrue(rejected,"Oversize packet");
        }finally{buf.release();}
        h.succeed();
    }
    private static VirtualModule link(HeartBlockEntity core, VirtualModule sensor, String type) {
        var m=core.modules().add(type);
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        boolean movement=type.equals("linear_movement");
        if(!m.edit(movement?"moveAim":"facingSource",type.equals("auto_facing")?2:3,"") || !m.usesSound())
            throw new AssertionError("Missing sound option "+type);
        m.soundLink(sensor.id());
        var restored=VirtualModule.load(m.save());
        if(!restored.usesSound() || !sensor.id().equals(restored.soundLinkId())) throw new AssertionError("Lost "+type);
        return m;
    }

    @GameTest(template="combat",batch="sound_permissions")
    public static void validateSoundLinks(GameTestHelper h) {
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        var nav=core.modules().add("navigation");
        nav.edit("facingSource",3,"");
        var author=TestActors.creative(h.getLevel());
        var guest=TestActors.creative(h.getLevel());
        guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        author.setPos(ModuleArena.corePosition(core));
        guest.setPos(author.position());
        var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        int revision=core.modules().revision();
        h.assertTrue(!menu.action(guest,revision,sensor.id(),"edit","hearCategories",1,""),"Guest filter edit");
        h.assertTrue(menu.action(author,revision,sensor.id(),"edit","hearCategories",1,""),"Author filter edit");
        h.assertTrue(!menu.action(author,revision,sensor.id(),"edit","hearCategories",2,""),"Stale filter");
        revision=core.modules().revision();
        h.assertTrue(!menu.action(guest,revision,nav.id(),"edit","soundLink",1,""),"Guest edit");
        for(double bad:new double[]{-1,0.5,2,3,Double.NaN,Double.POSITIVE_INFINITY})
            h.assertTrue(!menu.action(author,revision,nav.id(),"edit","soundLink",bad,""),"Invalid sensor "+bad);
        h.assertTrue(menu.action(author,revision,nav.id(),"edit","soundLink",1,""),"Cannot link");
        h.assertTrue(!menu.action(author,revision,nav.id(),"edit","soundLink",0,"")
                && sensor.id().equals(nav.soundLinkId()),"Stale request");
        h.assertTrue(menu.action(author,core.modules().revision(),nav.id(),"edit","soundLink",0,"")
                && nav.soundLinkId()==null,"Cannot unlink");
        h.succeed();
    }

    @GameTest(template="combat",batch="sound_actions")
    public static void eatAndHorn(GameTestHelper h){
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var eat=core.modules().add("sound_sensor");
        eat.edit("hearCreative",1,"");
        eat.edit("hearHorn",0,"");
        eat.edit("hearSteps",0,"");
        eat.edit("sensorChannel",1,"");
        eat.edit("hearMemory",10,"");
        var horn=core.modules().add("sound_sensor");
        horn.edit("hearCreative",1,"");
        horn.edit("hearEating",0,"");
        horn.edit("hearSteps",0,"");
        horn.edit("sensorChannel",2,"");
        horn.edit("hearOutput",1,"");
        horn.edit("hearPulse",4,"");
        var move=link(core,eat,"linear_movement");
        move.edit("chargeTime",100,"");
        var face=link(core,horn,"auto_facing");
        var nav=link(core,horn,"navigation");
        ContactSensorGameTests.activate(h,core);
        var player=TestActors.creative(level);
        var origin=ModuleArena.corePosition(core);
        var apple=origin.add(6,0,0);
        var instrument=origin.add(-6,0,0);
        h.runAfterDelay(3,()->{
            player.setPos(apple);
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.APPLE));
            player.startUsingItem(InteractionHand.MAIN_HAND);
            h.assertTrue(apple.equals(core.modules().soundPoint(core,move)) && core.modules().soundPoint(core,nav)==null,"Eating start or filter");
            player.stopUsingItem();
            player.setPos(instrument);
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.GOAT_HORN));
            Items.GOAT_HORN.use(level,player,InteractionHand.MAIN_HAND);
            player.setPos(origin.add(0,0,12));
            h.assertTrue(instrument.equals(core.modules().soundPoint(core,face)),"Horn or snapshot");
            var plan=ModuleLinearMovement.plan(core,move);
            h.assertTrue(plan!=null && plan.delta().x>3 && !plan.commanded(),"Investigation route");
            var alignment=new TargetNavigation();
            alignment.tick(level,core,nav,new HashMap<>());
            h.assertTrue(alignment.left(nav.id())+alignment.right(nav.id())>0,"No steering");
            h.assertTrue(ModuleAutoFacing.selectTarget(level,core,face,origin)==null,"Acquired an entity");
        });
        h.runAfterDelay(5,()->h.assertTrue(core.wireless().output(0)==15 && core.wireless().output(1)==15,"Signal start"));
        h.runAfterDelay(9,()->h.assertTrue(core.wireless().output(0)==15 && core.wireless().output(1)==0
                && instrument.equals(core.modules().soundPoint(core,face)),"Pulse must expire before memory"));
        h.runAfterDelay(15,()->{
            h.assertTrue(core.wireless().output(0)==0 && ModuleLinearMovement.plan(core,move)==null,"Expired point");
            core.modules().suspendRuntime();
            h.assertTrue(core.modules().soundPoint(core,face)==null,"Memory after suspend");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_turn")
    public static void ownerSoundTurnsWithoutTracking(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var player=TestActors.creative(level);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearWho",1,"");
        var face=link(core,sensor,"auto_facing");
        face.edit("facingSpeed",720,"");
        core.relations().ownerName(player.getGameProfile().getName());
        core.tryActivate(player);
        var start=ModuleArena.corePosition(core);
        h.runAfterDelay(3,()->{
            var cow=net.minecraft.world.entity.EntityType.COW.create(level);
            cow.setPos(start.add(-6,0,0));
            cow.gameEvent(GameEvent.STEP);
            h.assertTrue(core.modules().soundPoint(core,face)==null,"Owner filter");
            player.setPos(start.add(6,0,0));
            player.gameEvent(GameEvent.STEP);
            player.setPos(start.add(-6,0,0));
        });
        h.runAfterDelay(17,()->{
            var mark=face.anchors().getFirst();
            var front=mark.world(core,true).subtract(mark.world(core,false)).normalize();
            h.assertTrue(front.x>.9,"Did not face the original position "+front);
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_travel")
    public static void walkToSoundAndRespectOrders(GameTestHelper h) {
        var level=h.getLevel();
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearWho",2,"");
        var move=link(core,sensor,"linear_movement");
        sensor.edit("sensorChannel",1,"");
        h.assertTrue(move.edit("channel",1,""),"No channel trigger");
        move.edit("linearMode",1,"");
        move.edit("chargeTime",0,"");
        move.edit("travelSpeed",12,"");
        var start=ModuleArena.corePosition(core);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(3,()->{
            var cow=net.minecraft.world.entity.EntityType.COW.create(level);
            cow.setPos(start.add(6,0,0));
            cow.gameEvent(GameEvent.STEP);
            cow.setPos(start.add(-6,0,0));
            var wand=core.modules().commandTarget();
            wand.destination(net.minecraft.core.BlockPos.containing(start.add(-4,0,0)),level.getGameTime()+20);
            var plan=ModuleLinearMovement.plan(core,move);
            h.assertTrue(plan!=null && plan.commanded() && plan.delta().x<0,"Order lost");
            wand.clear();
            h.assertTrue(ModuleLinearMovement.plan(core,move).delta().x>3,"Memory overwritten by command");
        });
        h.runAfterDelay(18,()->{
            double dx=ModuleArena.corePosition(core).x-start.x;
            h.assertTrue(dx>3 && dx<5,"Unexpected travel "+dx+" "+HeartModules.status(move,core)
                    +" "+core.modules().snapshot(core,true).getList("Modules",10).getCompound(1).getString("MovementPhase")
                    +" memory="+core.modules().soundPoint(core,move)+" charge="+move.value("chargeTime"));
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_route_normal",timeoutTicks=100)
    public static void soundTravelRetainsAndRedirects(GameTestHelper h) { soundRoute(h,false); }

    @GameTest(template="combat",batch="sound_route_forced",timeoutTicks=100)
    public static void forcedSoundTravelRetainsAndRedirects(GameTestHelper h) { soundRoute(h,true); }

    private static void soundRoute(GameTestHelper h, boolean forced) {
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        GameTestCoreTicks.whenReady(h, core, () -> checkSoundRoute(h, core, forced));
    }

    private static void checkSoundRoute(GameTestHelper h, HeartBlockEntity core, boolean forced) {
        var level=h.getLevel();
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearMemory",4,"");
        sensor.edit("sensorChannel",1,"");
        var move=link(core,sensor,"linear_movement");
        move.edit("linearMode",1,"");
        if (forced) move.edit("trigger",0,"");
        move.edit("moveForce",forced?1:0,"");
        move.edit("chargeTime",6,"");
        move.edit("travelSpeed",10,"");
        move.edit("interval",100,"");
        var nav=link(core,sensor,"navigation");
        nav.edit("trigger",2,"");
        nav.edit("channel",1,"");
        var steering=core.modules().events().navigation();
        var start=ModuleArena.corePosition(core);
        var cow=net.minecraft.world.entity.EntityType.COW.create(level);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->{
            cow.setPos(start.add(12,0,0));
            cow.gameEvent(GameEvent.STEP);
        });
        h.runAfterDelay(6,()->h.assertTrue(core.wireless().output(0)==15,"No initial sound output"));
        h.runAfterDelay(16,()->{
            h.assertTrue(core.wireless().output(0)==0 && core.modules().soundPoint(core,move)==null,"Memory extended");
            h.assertTrue(steering.left(nav.id())+steering.right(nav.id())>0,"Alignment stopped on expiry");
            double x=ModuleArena.corePosition(core).x-start.x;
            h.assertTrue(x>1 && x<6,"Travel stopped during charge "+x);
            cow.setPos(start.add(-12,0,0));
            cow.gameEvent(GameEvent.STEP);
        });
        h.runAfterDelay(23,()->{
            double x=ModuleArena.corePosition(core).x-start.x;
            h.assertTrue(x<1,"Did not redirect immediately "+x);
            h.assertTrue(core.wireless().output(0)==0,"Second signal stayed on");
        });
        h.runAfterDelay(55,()->{
            double x=ModuleArena.corePosition(core).x-start.x;
            h.assertTrue(x < -9 && x > -11,"Did not arrive at new stop distance "+x);
            h.assertTrue(steering.name(nav.id()).isEmpty(),"Alignment still tracking after arrival");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_face_expiry")
    public static void soundFacingSurvivesExpiryUntilDisabled(GameTestHelper h) {
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearMemory",3,"");
        var face=link(core,sensor,"auto_facing");
        face.edit("facingSpeed",120,"");
        var start=ModuleArena.corePosition(core);
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->{
            var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());
            cow.setPos(start.add(9,0,0));
            cow.gameEvent(GameEvent.STEP);
        });
        h.runAfterDelay(24,()->{
            var mark=face.anchors().getFirst();
            var front=mark.world(core,true).subtract(mark.world(core,false)).normalize();
            h.assertTrue(front.x>.85 && core.modules().soundPoint(core,face)==null,"Facing after expiry "+front);
            sensor.edit("enabled",0,"");
        });
        h.runAfterDelay(27,()->{
            sensor.edit("enabled",1,"");
            h.assertTrue(core.modules().soundPoint(core,face)==null,"Disabled sensor retained its point");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_route_gate")
    public static void externalGateStopsInvestigation(GameTestHelper h) {
        var core=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var sensor=core.modules().add("sound_sensor");
        sensor.edit("hearCreative",1,"");
        sensor.edit("hearMemory",3,"");
        sensor.edit("sensorChannel",1,"");
        var move=link(core,sensor,"linear_movement");
        move.edit("channel",2,"");
        move.edit("linearMode",1,"");
        move.edit("chargeTime",0,"");
        move.edit("travelSpeed",10,"");
        var start=ModuleArena.corePosition(core);
        double[] stopped={0};
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(4,()->{
            core.wireless().programOutputs("route_gate",Map.of(1,15));
            var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());
            cow.setPos(start.add(15,0,0));
            cow.gameEvent(GameEvent.STEP);
        });
        h.runAfterDelay(12,()->{
            stopped[0]=ModuleArena.corePosition(core).x;
            h.assertTrue(stopped[0]>start.x+2,"External gate did not start Travel");
            core.wireless().programOutputs("route_gate",Map.of());
        });
        h.runAfterDelay(22,()->{
            h.assertTrue(Math.abs(ModuleArena.corePosition(core).x-stopped[0])<.2,"Ignored external stop");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="sound_walk")
    public static void walkingAndRange(GameTestHelper h){
        var level=h.getLevel();
        var c=ContactSensorGameTests.core(h,SableLife.HEART.get(),3);
        var m=c.modules().add("sound_sensor");
        m.edit("hearCreative",1,"");
        m.edit("hearRange",12,"");
        m.edit("hearCooldown",6,"");
        var reader=link(c,m,"navigation");
        ContactSensorGameTests.activate(h,c);
        var p=TestActors.creative(level);
        var origin=ModuleArena.corePosition(c);
        h.runAfterDelay(3,()->{
            p.setPos(origin.add(18,0,0));
            p.gameEvent(GameEvent.STEP);
            h.assertTrue(c.modules().soundPoint(c,reader)==null,"Out of range");
            var floor=net.minecraft.core.BlockPos.containing(origin).east(4).below();
            for(int i=0;i<7;i++)level.setBlockAndUpdate(floor.east(i),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            p.setPos(floor.above().getBottomCenter());
            for(int i=0;i<16;i++){
                p.setOnGround(true);
                p.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(.25,-.08,0));
            }
            var heard=c.modules().soundPoint(c,reader);
            h.assertTrue(heard!=null && heard.x>origin.x+3,"No footstep");
            p.setPos(origin.add(-4,0,0));
            p.gameEvent(GameEvent.STEP);
            h.assertTrue(heard.equals(c.modules().soundPoint(c,reader)),"Cooldown failed");
        });
        h.runAfterDelay(10,()->{
            p.gameEvent(GameEvent.STEP);
            h.assertTrue(p.position().equals(c.modules().soundPoint(c,reader)),"New sound not accepted");
            m.edit("enabled",0,"");
            h.assertTrue(c.modules().soundPoint(c,reader)==null,"Disabled sensor");
            h.succeed();
        });
    }
}
