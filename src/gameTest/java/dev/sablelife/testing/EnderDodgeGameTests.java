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
        m.edit("dodgeParticles",0,"");
        m.edit("dodgeSound",0,"");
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
