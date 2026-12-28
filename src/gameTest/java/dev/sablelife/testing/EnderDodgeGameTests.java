package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("sablelife_contact_tests")
@PrefixGameTestTemplate(false)
public final class EnderDodgeGameTests {
    private static HeartBlockEntity setup(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(3,40,3));
        for (var floor : BlockPos.betweenClosed(p.offset(-6,-1,-6), p.offset(6,-1,6)))
            h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var core = ContactSensorGameTests.core(h, SableLife.HEART.get(), 3);
        var m = core.modules().add("ender_dodge");
        h.assertTrue(m.coreModule() && m.value("dodgeChance")==50 && m.value("dodgeCooldown")==60
                && m.value("dodgeLeft")==1 && m.value("dodgeRight")==1 && m.value("dodgeForward")==0
                && m.value("dodgeBack")==0 && m.value("dodgeGround")==1, "Unsafe defaults");
        h.assertTrue(!m.edit("dodgeDistance",17,"") && !m.edit("dodgeChannel",1.5,"")
                && !m.edit("dodgeRight",2,""), "Invalid settings accepted");
        m.edit("dodgeChance",100,"");
        m.edit("dodgeChannel",1,"");
        return core;
    }

    @GameTest(template="combat",batch="dodge_editor")
    public static void directionsRoundTrip(GameTestHelper h) {
        var core=setup(h);
        var m=core.modules().all().getFirst();
        var author=TestActors.creative(h.getLevel());
        author.setPos(ModuleArena.corePosition(core));
        var menu=new HeartDashboardMenu(6,author.getInventory(),core);
        h.assertTrue(DodgeDirections.mask(m)==3,"Legacy defaults");
        for(int bits:new int[]{0,3,16383,16384,-1}){
            var packet=new ModuleNetworking.Action(6,core.modules().revision(),m.id(),"edit","dodgePick",bits,"");
            var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
            try {
                ModuleNetworking.Action.CODEC.encode(buf,packet);
                var d=ModuleNetworking.Action.CODEC.decode(buf);
                boolean ok=menu.action(author,d.revision(),d.module(),d.operation(),d.key(),d.value(),d.text());
                h.assertTrue(ok==(bits>=0 && bits<=16383) && d.equals(packet),"Packet mask "+bits);
            } finally {buf.release();}
        }
        var copy=VirtualModule.load(m.save());
        h.assertTrue(DodgeDirections.mask(copy)==16383 && (DodgeDirections.active(copy)&768)==0,"Ground and mask");
        copy.edit("dodgeGround",0,"");
        h.assertTrue(DodgeDirections.active(copy)==16383 && !copy.edit("dodgePick",1.5,""),"Vertical and invalid mask");
        h.succeed();
    }

    private static void relative(GameTestHelper h,int bit,float yaw,int dx,int dz,boolean blocked,double max,boolean expect, boolean current) {
        var core=setup(h);
        var level=h.getLevel();
        var m=core.modules().all().getFirst();
        m.edit("dodgePick",1<<bit,"");
        m.edit("dodgeMax",max,"");
        m.edit("dodgeOffset",2,"");
        m.edit("dodgeFace",1,"");
        m.edit("dodgeSource",current?1:0,"");
        ContactSensorGameTests.activate(h,core);
        var start=ModuleArena.corePosition(core);
        var target=new net.minecraft.world.entity.monster.Zombie(level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setInvulnerable(true);
        target.setPos(start.add(2,-.5,1));
        target.setYRot(yaw);
        level.addFreshEntity(target);
        if(current)core.modules().commandTarget().entity(target,level.getGameTime()+100);
        var goal=start.add(2+dx,0,1+dz);
        if(blocked)level.setBlockAndUpdate(BlockPos.containing(goal),Blocks.STONE.defaultBlockState());
        h.runAfterDelay(4,()->{
            target.setYRot(yaw);
            var a=arrow(h,start.add(0,0,1));
            if(!current)a.setOwner(target);
            var hit=new BlockHitResult(core.getBlockPos().getCenter(), Direction.SOUTH,core.getBlockPos(),false);
            boolean ok=NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(a,hit)).isCanceled();
            h.assertTrue(ok==expect,"Result "+ok+" target "+target.position()+" goal "+goal+" actual "+ModuleArena.corePosition(core));
        });
        h.runAfterDelay(9,()->{
            var actual=ModuleArena.corePosition(core);
            h.assertTrue(actual.distanceTo(expect?goal:start)<.16,"Wrong landing "+actual+" expected "+goal);
            if(expect){
                var body=LinearMovementGeometry.capture(core).getFirst();
                var front=dev.sablelife.attack.ContactBox.rotate(body.rotation(),new Vec3(0,0,-1));
                h.assertTrue(front.dot(new Vec3(-dx,0,-dz))>1.95,"Face target "+front);
            }
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_point_front")
    public static void targetFront(GameTestHelper h) { relative(h,10,0,0,2,false,16,true,false); }
    @GameTest(template="combat",batch="dodge_point_behind")
    public static void targetBehind(GameTestHelper h) { relative(h,11,0,0,-2,false,16,true,true); }
    @GameTest(template="combat",batch="dodge_point_left")
    public static void targetLeft(GameTestHelper h) { relative(h,12,0,2,0,false,16,true,false); }
    @GameTest(template="combat",batch="dodge_point_right")
    public static void targetRight(GameTestHelper h) { relative(h,13,0,-2,0,false,1,true,false); }
    @GameTest(template="combat",batch="dodge_point_rotated")
    public static void targetRotated(GameTestHelper h) { relative(h,10,90,-2,0,false,16,true,false); }
    @GameTest(template="combat",batch="dodge_point_wall")
    public static void targetWall(GameTestHelper h) { relative(h,10,0,0,2,true,16,false,false); }
    @GameTest(template="combat",batch="dodge_point_limit")
    public static void targetLimit(GameTestHelper h) { relative(h,12,0,2,0,false,4,false,false); }

    @GameTest(template="combat",batch="dodge_point_edge")
    public static void justOutside(GameTestHelper h) { relative(h,13,0,-2,0,false,.99,false,false); }

    @GameTest(template="combat",batch="dodge_diagonal")
    public static void diagonalFallback(GameTestHelper h) {
        var core=setup(h);
        var m=core.modules().all().getFirst();
        m.edit("dodgePick",(1<<4)|(1<<10),"");
        ContactSensorGameTests.activate(h,core);
        var start=ModuleArena.corePosition(core);
        h.runAfterDelay(4,()->h.assertTrue(impact(h,core),"No fallback from missing attacker"));
        h.runAfterDelay(9,()->{
            var delta=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(Math.abs(delta.length()-4)<.1 && delta.x>2.7 && delta.z>2.7,"Wrong diagonal "+delta);
            h.succeed();
        });
    }

    private static Arrow arrow(GameTestHelper h, Vec3 p) {
        var a = new Arrow(h.getLevel(),p.x,p.y,p.z,new ItemStack(Items.ARROW),null);
        a.setNoGravity(true);
        a.setDeltaMovement(0,0,-.8);
        return a;
    }

    static boolean impact(GameTestHelper h, HeartBlockEntity core) {
        var a = arrow(h,ModuleArena.corePosition(core).add(0,0,1));
        var hit = new BlockHitResult(core.getBlockPos().getCenter(), Direction.SOUTH,core.getBlockPos(),false);
        return NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(a,hit)).isCanceled();
    }

    @GameTest(template="combat",batch="dodge_custom")
    public static void customEffects(GameTestHelper h) {
        var core=setup(h);
        var m=core.modules().all().getFirst();
        var old=m.save();
        for (String key:java.util.List.of("dodgeAudio","dodgeSound","dodgeParticles")) old.getCompound("Settings").remove(key);
        var legacy=VirtualModule.load(old);
        h.assertTrue(legacy.particles().equals(java.util.List.of("minecraft:portal")) && legacy.hasSound("dodgeAudio"),"Default effects changed");
        h.assertTrue(m.editParticle("remove","minecraft:portal") && m.hasSound("dodgeAudio"),"Default selections missing");
        var empty=m.soundTimeline("dodgeAudio");
        empty.edit("clear",null,0,"");
        m.soundTimeline("dodgeAudio",empty);
        var cleared=VirtualModule.load(m.save());
        h.assertTrue(cleared.particles().isEmpty() && !cleared.hasSound("dodgeAudio"),"Cleared effects restored");
        h.assertTrue(m.editParticle("add","minecraft:flame") && m.editParticle("add","minecraft:cloud"),"Particle selection");
        var audio=m.soundTimeline("dodgeAudio");
        h.assertTrue(audio.edit("add",null,0,"minecraft:block.bell.use"),"Sound selection");
        m.soundTimeline("dodgeAudio",audio);
        var copy=VirtualModule.load(m.save());
        h.assertTrue(copy.hasSound("dodgeAudio") && copy.particles().equals(m.particles()),"Selections lost");
        var off=m.save();
        off.getCompound("Settings").putDouble("dodgeSound",0);
        off.getCompound("Settings").putDouble("dodgeParticles",0);
        var muted=VirtualModule.load(VirtualModule.load(off).save());
        h.assertTrue(!muted.hasSound("dodgeAudio") && muted.particles().isEmpty()
                && muted.save().getCompound("Settings").contains("InactiveDodgeEffects"),"Inactive effects lost or played");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(5,()->{
            h.assertTrue(impact(h,core),"Dodge with custom effects");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_ground")
    public static void airborneSurvivalAndBackOnly(GameTestHelper h) {
        var core=ContactSensorGameTests.core(h,SableLife.SURVIVAL_LIFE_CORE.get(),3);
        var m=core.modules().add("ender_dodge");
        h.assertTrue(ModuleAvailability.enabled(core,m) && !ModuleAvailability.enabled(true,m.type()),
                "Dodge availability on survival or redstone cores");
        m.edit("dodgeLeft",0,"");
        m.edit("dodgeRight",0,"");
        m.edit("dodgeBack",1,"");
        m.edit("dodgeChance",100,"");
        m.editParticle("remove","minecraft:portal");
        m.edit("dodgeAudio",0,"");
        ContactSensorGameTests.activate(h,core);
        var start=ModuleArena.corePosition(core);
        h.runAfterDelay(3, () -> h.assertTrue(!impact(h,core),"Ground only accepted empty air"));
        h.runAfterDelay(5, () -> {
            m.edit("dodgeGround",0,"");
            h.assertTrue(impact(h,core),"Flying machine could not dodge");
        });
        h.runAfterDelay(9, () -> {
            h.assertTrue(Math.abs(ModuleArena.corePosition(core).z-start.z+4)<.15,"Backward direction incorrect");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_filter")
    public static void filterAndChance(GameTestHelper h) {
        var core=setup(h);
        var m=core.modules().all().getFirst();
        var next=core.modules().add("ender_dodge");
        next.edit("dodgeChance",100,"");
        ContactSensorGameTests.activate(h,core);
        var start=ModuleArena.corePosition(core);
        var hit=new BlockHitResult(core.getBlockPos().getCenter(),Direction.SOUTH,core.getBlockPos(),false);
        var own=arrow(h,start);
        own.getPersistentData().putUUID("SableLifeAttackOwner",core.creatureId());
        h.assertTrue(!NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(own,hit)).isCanceled(),"Dodged own shot");
        var explosive=arrow(h,start);
        var blast=new net.minecraft.nbt.CompoundTag();
        blast.putBoolean("Enabled",true);
        explosive.getPersistentData().put("SableLifeBlast",blast);
        // ModuleBlast consumes the event itself. Require actual detonation and no dodge.
        var event=NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(explosive,hit));
        h.assertTrue(event.isCanceled() && blast.getBoolean("Spent") && explosive.isRemoved()
                && core.wireless().addonInternalStrength(1)==0,"Blast was dodged instead of detonating");
        m.edit("dodgeChance",0,"");
        h.runAfterDelay(3, () -> {
            h.assertTrue(ModuleArena.corePosition(core).distanceTo(start)<.2,"Unexpected dodge displacement");
            h.assertTrue(!impact(h,core),"Stacked a second chance on failed roll");
        });
        h.runAfterDelay(5, () -> {
            m.edit("enabled",0,"");
            h.assertTrue(impact(h,core),"Disabled module blocked next enabled module");
            h.assertTrue(!impact(h,core),"Multiple dodges on the same tick");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_front")
    public static void markedMeleeDodge(GameTestHelper h) {
        var core=setup(h);
        ContactSensorGameTests.activate(h,core);
        var m=core.modules().all().getFirst();
        var a=TestActors.creative(h.getLevel());
        var start=ModuleArena.corePosition(core);
        a.setPos(start.add(0,0,-2));
        var melee=ArmorRules.HitType.MELEE;
        h.assertTrue(core.editCore(a,"immuneMelee",0,""),"Disable timer to isolate dodge");
        h.assertTrue(core.damageAt(core.getBlockPos(),1,a,melee),"Melee should be opt-in");
        m.edit("dodgeMelee",1,"");
        m.edit("dodgeLeft",0,"");
        m.edit("dodgeRight",0,"");
        m.edit("dodgeForward",1,"");
        m.edit("dodgeMarked",1,"");
        h.assertTrue(!m.coreModule() && core.damageAt(core.getBlockPos(),1,a,melee),"Missing front");
        m.anchors(java.util.List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.EAST)));
        float hp=core.health().current();
        h.assertTrue(!core.damageAt(core.getBlockPos(),1,a,melee) && core.health().current()==hp,"Melee got through");
        h.runAfterDelay(2,()->{
            var delta=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(delta.x>1 && Math.abs(delta.z)<.5,"Wrong direction "+delta);
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_real")
    public static void arrowContinuesAndCooldownAllowsDamage(GameTestHelper h) {
        var core = setup(h);
        core.modules().all().getFirst().edit("dodgeRight",0,"");
        ContactSensorGameTests.activate(h,core);
        var start = ModuleArena.corePosition(core);
        var hp = core.health().current();
        var a = arrow(h,start.add(0,0,3));
        h.getLevel().addFreshEntity(a);
        h.runAfterDelay(6, () -> {
            var offset = ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(Math.abs(offset.x-4)<.1 && Math.abs(offset.z)<.1, "Single left: "+offset);
            h.assertTrue(core.health().current()==hp && a.isAlive() && a.getZ()<start.z, "Arrow stopped or damage leaked");
            h.assertTrue(core.wireless().addonInternalStrength(1)==15,"No pulse");
            h.getLevel().addFreshEntity(arrow(h,ModuleArena.corePosition(core).add(0,0,3)));
        });
        h.runAfterDelay(14, () -> {
            h.assertTrue(core.health().current()<hp && core.wireless().addonInternalStrength(1)==0,"Cooldown or pulse expiry failed");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_wireless_restart")
    public static void wirelessRestartStopsDodgePulseButKeepsCooldown(GameTestHelper h) {
        var core = setup(h);
        core.modules().all().getFirst().edit("dodgeGround", 0, "");
        ContactSensorGameTests.activate(h, core);
        h.runAfterDelay(3, () -> {
            h.assertTrue(impact(h, core) && core.wireless().addonInternalStrength(1) == 15,
                    "Initial dodge did not produce a pulse");
            core.wireless().master(false);
            core.wireless().master(true);
            h.assertTrue(core.wireless().addonInternalStrength(1) == 0, "Dodge pulse survived restart");
        });
        h.runAfterDelay(6, () -> {
            h.assertTrue(!impact(h, core), "Wireless restart bypassed dodge cooldown");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_wall")
    public static void blockedChoicesTakeDamage(GameTestHelper h) {
        var core=setup(h);
        var p=BlockPos.containing(ModuleArena.corePosition(core));
        for (var pos : List.of(p.east(4),p.west(4))) h.getLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        ContactSensorGameTests.activate(h,core);
        var hp = core.health().current();
        h.getLevel().addFreshEntity(arrow(h,p.getCenter().add(0,0,3)));
        h.runAfterDelay(9, () -> {
            h.assertTrue(core.health().current()<hp && ModuleArena.corePosition(core).distanceTo(p.getCenter())<.25,"Blocked dodge suppressed damage");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_resume")
    public static void fallbackAndResumeTravel(GameTestHelper h) {
        var core=setup(h);
        var start=ModuleArena.corePosition(core);
        for (int i=0;i<=4;i++) h.getLevel().setBlockAndUpdate(BlockPos.containing(start.add(4,0,-i)),Blocks.STONE.defaultBlockState());
        var travel=core.modules().add("linear_movement");
        travel.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        travel.edit("linearMode",1,"");
        travel.edit("trigger",0,"");
        travel.edit("chargeTime",0,"");
        travel.edit("moveDistance",4,"");
        travel.edit("moveForce",1,"");
        travel.edit("travelSpeed",5,"");
        travel.edit("interval",1000,"");
        ContactSensorGameTests.activate(h,core);
        h.runAfterDelay(6, () -> {
            h.assertTrue(ModuleArena.corePosition(core).z<start.z-.5,"Travel never started: "+ModuleArena.corePosition(core).subtract(start)+" "+core.modules().snapshot(core,true).getList("Modules",10).getCompound(1).getString("MovementPhase"));
            h.assertTrue(impact(h,core),"Open side was not tried");
        });
        h.runAfterDelay(24, () -> {
            var delta=ModuleArena.corePosition(core).subtract(start);
            h.assertTrue(Math.abs(delta.x+4)<.15 && Math.abs(delta.z+4)<.15,"Travel lost or restarted: "+delta);
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="dodge_receiver")
    public static void proxyAndNoSelection(GameTestHelper h) {
        var core=setup(h);
        var m=core.modules().all().getFirst();
        m.edit("dodgeLeft",0,"");
        m.edit("dodgeRight",0,"");
        var box=core.modules().add("entity_hitbox");
        box.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.UP)));
        ContactSensorGameTests.activate(h,core);
        var start=ModuleArena.corePosition(core);
        h.runAfterDelay(4, () -> {
            var receiver=core.modules().damageBoxes.entities().iterator().next();
            var hit=new EntityHitResult(receiver);
            h.assertTrue(!NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(arrow(h,start),hit)).isCanceled(),"Empty direction set moved");
            m.edit("dodgeForward",1,"");
            var restored=VirtualModule.load(m.save());
            h.assertTrue(restored.value("dodgeForward")==1 && restored.value("dodgeLeft")==0,"Direction settings lost");
            h.assertTrue(NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(arrow(h,start),hit)).isCanceled(),"Proxy did not dodge");
        });
        h.runAfterDelay(8, () -> {
            h.assertTrue(Math.abs(ModuleArena.corePosition(core).z-start.z-4)<.15,"Forward direction incorrect");
            h.succeed();
        });
    }
}
