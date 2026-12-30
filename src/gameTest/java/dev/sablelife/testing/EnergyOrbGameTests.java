package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.module.OrbParticleBurst;
import dev.sablelife.SableLife;
import dev.sablelife.attack.ModuleShot;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleCombat;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("sablelife_orb_tests")
@PrefixGameTestTemplate(false)
public final class EnergyOrbGameTests {
    private static Pig pig(GameTestHelper h, Vec3 center) {
        var pig = EntityType.PIG.create(h.getLevel());
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(center.subtract(0, pig.getBbHeight() / 2, 0));
        h.getLevel().addFreshEntity(pig);
        return pig;
    }

    private static VirtualModule module(HeartBlockEntity core, String type) {
        var module = core.modules().add(type);
        module.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
        module.edit("trigger", 0, "");
        module.edit("target", 1, "");
        return module;
    }

    private static HeartBlockEntity core(GameTestHelper h) {
        return coreAt(h, 9, 40);
    }

    private static HeartBlockEntity coreAt(GameTestHelper h,int x,int y) {
        return coreAt(h,x,y,false);
    }

    private static HeartBlockEntity coreAt(GameTestHelper h,int x,int y,boolean survival) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(x, y, 9));
        level.setBlockAndUpdate(pos, (survival ? SableLife.SURVIVAL_LIFE_CORE.get() : SableLife.HEART.get()).defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var hover = module(core, "hover_anchor");
        hover.edit("hoverRotation", 1, "");
        return core;
    }


    private static net.minecraft.world.entity.player.Player player(GameTestHelper h,String name) {
        return net.neoforged.neoforge.common.util.FakePlayerFactory.get(h.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),name));
    }

    private static ModuleShot neutralTestShot(GameTestHelper h, HeartBlockEntity source, int response, boolean blast) {
        var m=module(source,"energy_orb");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("orbResponse",response,"");
        m.edit("orbSize",1,"");
        m.edit("speed",1,"");
        m.edit("damage",4,"");
        m.edit("explode",blast?1:0,"");
        m.edit("blastRadius",4,"");
        m.edit("blastDamage",3,"");
        m.edit("blastBlocks",0,"");
        source.tryActivate(TestActors.creative(h.getLevel()));
        dev.sablelife.ownership.LoadedCoreIndex.observe(source);
        var start=ModuleCombat.origin(source,m,true);
        pig(h,start.add(0,12,0));
        source.modules().tick(source);
        var shot=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(start,start).inflate(3)).getFirst();
        for(int i=0;i<5;i++) shot.tick();
        h.assertTrue(!shot.isRemoved() && shot.orbPhase().equals("flying"),"Orb did not launch");
        return shot;
    }

    private static HeartBlockEntity alliedCore(GameTestHelper h,HeartBlockEntity source) {
        var ally=coreAt(h,11,40);
        var admin=TestActors.creative(h.getLevel());
        var faction=dev.sablelife.heart.FactionRegistry.get(h.getLevel().getServer()).create(admin,
                "Orb"+java.util.UUID.randomUUID().toString().substring(0,8));
        h.assertTrue(faction!=null,"Faction setup");
        source.relations().faction(faction);
        ally.relations().faction(faction);
        ally.tryActivate(admin);
        dev.sablelife.ownership.LoadedCoreIndex.observe(ally);
        return ally;
    }

    @GameTest(template="combat",batch="orb_unreflected")
    public static void unreflectedProtection(GameTestHelper h) {
        var source=core(h);
        var ally=alliedCore(h,source);
        var shot=neutralTestShot(h,source,0,true);
        var pos=ModuleCombat.origin(source,source.modules().all().getLast(),true).add(0,.5,0);
        var witness=pig(h,pos.add(0,0,1.5));
        float a=source.health().current(), b=ally.health().current();
        var config=dev.sablelife.attack.ModuleBlast.settings(source.modules().all().getLast());
        dev.sablelife.attack.ModuleBlast.explode(h.getLevel(),shot,pos,config);
        h.assertTrue(witness.getHealth()==7 && source.health().current()==a && ally.health().current()==b,
                "Ordinary blast must still protect launcher and ally");
        shot.discard();
        h.succeed();
    }

    private static void factionImpact(GameTestHelper h, boolean aimAtAlly) {
        var source=core(h);
        var ally=alliedCore(h,source);
        h.runAfterDelay(4,()->checkFactionImpact(h,source,ally,aimAtAlly));
    }

    private static void checkFactionImpact(GameTestHelper h,HeartBlockEntity source,HeartBlockEntity ally,boolean aimAtAlly) {
        var shot=neutralTestShot(h,source,aimAtAlly?1:0,true);
        h.assertTrue(!ally.acceptsLifeAttack(source.creatureId()),"Friendly fire must start disabled");
        float a=source.health().current(), b=ally.health().current();
        var defender=player(h,"Parry");
        if(aimAtAlly) shot.setPos(shot.position().add(2,0,0));
        defender.setPos(shot.position());
        defender.setXRot(90);
        defender.attack(shot);
        for(int i=0;i<15&&!shot.isRemoved();i++)shot.tick();
        float lossA=a-source.health().current(), lossB=b-ally.health().current();
        h.assertTrue(shot.isRemoved() && lossA==(aimAtAlly?3:7) && lossB==(aimAtAlly?7:3),
                "Expected one direct and two blast hits. Source "+lossA+" ally "+lossB+" at "+shot.position());
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_neutral_source")
    public static void neutralReturn(GameTestHelper h) { factionImpact(h,false); }

    @GameTest(template="combat",batch="orb_neutral_ally")
    public static void neutralAim(GameTestHelper h) { factionImpact(h,true); }

    private static void playerImpact(GameTestHelper h, boolean blast, boolean immediate) throws Exception {
        var source=core(h);
        var defender=new net.neoforged.neoforge.common.util.FakePlayer(h.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"OrbDefender")) {
            @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return false; }
        };
        var grace=net.minecraft.server.level.ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
        grace.setAccessible(true);
        grace.setInt(defender,0);
        defender.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        source.relations().ownerName("OrbDefender");
        var shot=neutralTestShot(h,source,0,blast);
        defender.setPos(shot.position().subtract(0,1,0));
        h.getLevel().addNewPlayer(defender);
        try {
            h.assertTrue(dev.sablelife.combat.OwnerPlayers.protectedFromProjectile(defender,shot),"Missing launch protection");
            float hp=defender.getHealth();
            defender.attack(shot);
            h.assertTrue(shot.orbProgress()==100,"Player failed to reflect");
            if(immediate) pig(h,shot.position().subtract(0,1.2,0));
            shot.tick();
            h.assertTrue(defender.getHealth()==hp && shot.isRemoved()==immediate,"Unsafe initial overlap "+shot.isRemoved()+" hp "+defender.getHealth());
            if(!immediate) {
                shot.tick();
                h.assertTrue(!shot.isRemoved(),"Orb collided before clearing player");
                defender.setPos(shot.position().add(blast?2:0,-2.7,0));
                for(int i=0;i<12&&!shot.isRemoved();i++)shot.tick();
                h.assertTrue(shot.isRemoved() && hp-defender.getHealth()==(blast?3:4),
                        "Defender damage "+(hp-defender.getHealth())+" at "+shot.position());
            }
        } finally {
            h.getLevel().removePlayerImmediately(defender,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_neutral_player")
    public static void defenderReentry(GameTestHelper h) throws Exception { playerImpact(h,false,false); }

    @GameTest(template="combat",batch="orb_neutral_splash")
    public static void defenderSplash(GameTestHelper h) throws Exception { playerImpact(h,true,false); }

    @GameTest(template="combat",batch="orb_neutral_overlap")
    public static void defenderOverlap(GameTestHelper h) throws Exception { playerImpact(h,true,true); }

    @GameTest(template="combat",batch="orb_sleep")
    public static void ignoreDormantCore(GameTestHelper h) {
        var level=h.getLevel();
        var owner=core(h);
        var sleeping=coreAt(h,14,44);
        var live=coreAt(h,9,52);
        var m=module(owner,"energy_orb");
        h.assertTrue(sleeping.health().state()==dev.sablelife.heart.HeartState.DORMANT,"Expected dormant core");
        m.edit("target",2,"");
        m.edit("orbTracking",1,"");
        m.edit("targetRange",16,"");
        owner.tryActivate(TestActors.creative(level));
        for(var c:List.of(owner,sleeping,live)) dev.sablelife.ownership.LoadedCoreIndex.observe(c);
        var origin=ModuleCombat.origin(owner,m,true);
        var box=new net.minecraft.world.phys.AABB(origin,origin).inflate(3);
        owner.modules().tick(owner);
        h.assertTrue(level.getEntitiesOfClass(ModuleShot.class,box).isEmpty(),"Fired at a dormant core");
        m.edit("target",3,"");
        live.modules().all().getFirst().edit("enabled",0,"");
        live.tryActivate(TestActors.creative(level));
        h.runAfterDelay(6,()->{
            var shots=level.getEntitiesOfClass(ModuleShot.class,box);
            h.assertTrue(shots.size()==1,"Expected one shot at active core, got "+shots.size());
            var shot=shots.getFirst();
            shot.tick();
            h.assertTrue(shot.getDeltaMovement().normalize().y>.98,"Aimed at closer dormant core");
            var body=(dev.ryanhcode.sable.sublevel.ServerSubLevel)live.modules().all().getFirst().anchors().getFirst().body(live);
            var physics=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(level).getPipeline();
            physics.teleport(body,new org.joml.Vector3d(body.logicalPose().position()).add(-5,0,0),
                    new org.joml.Quaterniond(body.logicalPose().orientation()));
            h.runAfterDelay(2,()->{
                var center=dev.sablelife.ownership.LoadedCoreIndex.bounds(live).getCenter();
                h.assertTrue(!shot.isRemoved() && shot.getDeltaMovement().normalize().x<-.2,
                        "Tracking stale core position, live="+center+" start="+origin+" shot="+shot.position()
                        +" velocity="+shot.getDeltaMovement()+" removed="+shot.isRemoved()+" tracking="+m.value("orbTracking")
                        +" state="+live.health().state());
                shot.discard();
                h.succeed();
            });
        });
    }

    private record Weapon(HeartBlockEntity core, VirtualModule summon, ModuleShot shot) {}

    private static Weapon summon(GameTestHelper h, boolean charge, int duration) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("enabled",0,"");
        m.anchors(List.of());
        m.edit("orbCharge",charge?1:0,"");
        m.edit("chargeTime",20,"");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("speed",1,"");
        m.edit("explode",0,"");
        var w=module(core,"summoned_weapon");
        w.projectileItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CROSSBOW),h.getLevel().registryAccess());
        w.summonAttack(m.id());
        w.edit("summonDuration",duration,"");
        w.edit("startDistance",4,"");
        w.edit("summonMuzzleX",2,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        core.modules().tick(core);
        var frame=core.modules().summonedWeapons.frame(w.id());
        h.assertTrue(frame!=null,"Missing weapon: "+HeartModules.status(w,core));
        var muzzle=frame.muzzle();
        var shots=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(muzzle,muzzle).inflate(8))
                .stream().filter(e->core.creatureId().equals(e.getPersistentData().getUUID("SableLifeAttackOwner"))).toList();
        h.assertTrue(shots.size()==1 && shots.getFirst().position().distanceToSqr(muzzle)<1e-6,"Expected one orb at muzzle: "+shots.size());
        var shot=shots.getFirst();
        shot.tick();
        h.assertTrue(!shot.isRemoved() && (shot.getDeltaMovement().lengthSqr()<1e-6)==charge,"Incorrect launch state");
        return new Weapon(core,w,shot);
    }

    private static void reflect(GameTestHelper h,ModuleShot shot) {
        var defender=player(h,"Reflect");
        defender.setPos(shot.position());
        defender.attack(shot);
        h.assertTrue(shot.orbProgress()==100,"Reflection failed");
    }

    @GameTest(template="combat",batch="orb_formation")
    public static void formationChargesAndLaunchesIndependently(GameTestHelper h) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("enabled",0,"");
        m.edit("orbCharge",1,"");
        m.edit("chargeTime",3,"");
        var w=module(core,"summoned_weapon");
        w.summonAttack(m.id());
        w.edit("summonCount",3,"");
        w.edit("summonAim",1,"");
        w.edit("summonTurnSpeed",180,"");
        w.edit("summonMuzzleZ",1,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var origin=ModuleCombat.baseOrigin(core,w);
        var target=pig(h,origin.add(2,12,0));
        core.modules().tick(core);
        var frames=core.modules().summonedWeapons.frames(w.id());
        var shots=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(origin,origin).inflate(10))
                .stream().filter(e->core.creatureId().equals(e.getPersistentData().getUUID("SableLifeAttackOwner"))).toList();
        h.assertTrue(frames.size()==3 && shots.size()==3,"Expected three independent charges, got "+shots.size());
        for(var f:frames) {
            var matches=shots.stream().filter(s->s.position().distanceToSqr(f.muzzle())<1e-6).toList();
            h.assertTrue(matches.size()==1,"Missing or duplicate muzzle");
            var shot=matches.getFirst();
            for(int i=0;i<3;i++) shot.tick();
            h.assertTrue(!shot.isRemoved() && shot.position().distanceToSqr(f.muzzle())<1e-6,"Charge left muzzle");
            shot.tick();
            h.assertTrue(!shot.isRemoved() && shot.getDeltaMovement().normalize().dot(f.direction())>.999,"Wrong launch direction");
            shot.discard();
        }
        target.discard();
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_expired")
    public static void expiredWeaponStillReturnsToMark(GameTestHelper h) {
        var w=summon(h,false,2);
        h.runAfterDelay(5,()->{
            h.assertTrue(w.core.modules().summonedWeapons.frame(w.summon.id())==null && !w.shot.isRemoved(),"Expiry removed flying orb or kept weapon");
            reflect(h,w.shot);
            var mark=ModuleCombat.baseOrigin(w.core,w.summon);
            h.assertTrue(w.shot.getDeltaMovement().normalize().dot(mark.subtract(w.shot.position()).normalize())>.999,"Wrong return point");
            float hp=w.core.health().current();
            for(int i=0;i<25 && !w.shot.isRemoved();i++) w.shot.tick();
            h.assertTrue(w.shot.isRemoved() && w.core.health().current()<hp,"Missed owner after expiry");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="orb_expired_charge")
    public static void expiredWeaponStopsCharge(GameTestHelper h) {
        var w=summon(h,true,2);
        h.assertTrue(w.shot.orbPhase().equals("charging"),"Charge status");
        h.runAfterDelay(5,()->{
            h.assertTrue(w.core.modules().summonedWeapons.frame(w.summon.id())==null && w.shot.isRemoved(),"Orphaned charge");
            h.succeed();
        });
    }

    private static void death(GameTestHelper h,boolean charge,boolean returning) {
        var w=summon(h,charge,100);
        if(returning) reflect(h,w.shot);
        var v=w.shot.getDeltaMovement();
        var start=w.shot.position();
        h.assertTrue(w.core.forceDeath(),"Core did not die");
        if(charge) h.assertTrue(w.shot.isRemoved(),"Charge survived death");
        else {
            w.shot.tick();
            h.assertTrue(!w.shot.isRemoved() && start.add(v).distanceToSqr(w.shot.position())<1e-6,"Lost flight after death");
            w.shot.discard();
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_dead_tracking")
    public static void deadOwnerStopsHomingButKeepsImpact(GameTestHelper h) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbTracking",1,"");
        m.edit("speed",1,"");
        m.edit("explode",0,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var origin=ModuleCombat.origin(core,m,true);
        var target=pig(h,origin.add(0,12,0));
        core.modules().tick(core);
        var shot=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(origin,origin).inflate(2)).getFirst();
        shot.tick();
        var v=shot.getDeltaMovement();
        h.assertTrue(core.forceDeath(),"Core did not die");
        target.setPos(origin.add(12,0,0));
        var victim=pig(h,shot.position().add(v.scale(6)));
        var hp=victim.getHealth();
        for(int i=0;i<10 && !shot.isRemoved();i++) shot.tick();
        h.assertTrue(shot.isRemoved() && victim.getHealth()<hp,"Expected straight flight and impact after death");
        target.discard();
        victim.discard();
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_death_charge")
    public static void deathDuringCharge(GameTestHelper h) { death(h,true,false); }
    @GameTest(template="combat",batch="orb_death_launch")
    public static void deathDuringFlight(GameTestHelper h) { death(h,false,false); }
    @GameTest(template="combat",batch="orb_death_return")
    public static void deathDuringReturn(GameTestHelper h) { death(h,false,true); }

    private static void checkMuzzle(GameTestHelper h,boolean hitbox) {
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(9,40,9));
        level.setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());
        var blocks=hitbox ? List.of(pos) : List.of(pos,pos.east(),pos.east().above());
        for(var block:blocks) if(!block.equals(pos)) level.setBlockAndUpdate(block,Blocks.IRON_BLOCK.defaultBlockState());
        var body=SubLevelAssemblyHelper.assembleBlocks(level,pos,blocks,
                new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY()+1,pos.getZ()));
        var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        module(core,"hover_anchor").edit("hoverRotation",1,"");
        var m=module(core,"energy_orb");
        m.edit("orbSize",8,"");
        m.edit("startDistance",0,"");
        m.edit("speed",.5,"");
        m.edit("orbCharge",1,"");
        m.edit("chargeTime",3,"");
        m.edit("blastBlocks",0,"");
        if (hitbox) {
            var box=module(core,"entity_hitbox");
            box.edit("hitboxDamageMode",0,"");
            box.edit("hitboxHeight",6,"");
            box.edit("hitboxWidth",6,"");
            box.edit("hitboxDepth",6,"");
            box.edit("hitboxOffsetX",8,"");
        }
        core.tryActivate(TestActors.creative(level));
        if (hitbox) {
            core.modules().damageBoxes.tick(core);
            h.assertTrue(!core.modules().damageBoxes.entities().isEmpty(),"Missing emitter hitbox");
        }
        h.runAfterDelay(5,()->checkLaunch(h,core,m));
    }

    private static void checkOtherLaunchers(GameTestHelper h, HeartBlockEntity core, Vec3 start) {
        var level = h.getLevel();
        var wall = BlockPos.containing(start.add(4,0,0));
        for (int y=-2;y<=1;y++) level.setBlockAndUpdate(wall.above(y),Blocks.STONE.defaultBlockState());
        for (String type : List.of("gun","mortar","arrow")) {
            var settings = new VirtualModule(type);
            settings.edit("explode",0,"");
            settings.edit("blastBlocks",0,"");
            net.minecraft.world.entity.Entity shot;
            if (type.equals("arrow")) {
                var arrow = new dev.sablelife.attack.ModuleArrow(level,start.x,start.y,start.z,
                        net.minecraft.world.item.Items.ARROW.getDefaultInstance(),net.minecraft.world.item.Items.BOW.getDefaultInstance());
                arrow.configure(settings);
                arrow.launcher(core);
                arrow.setDeltaMovement(1,0,0);
                shot = arrow;
            } else shot = new ModuleShot(level,start,new Vec3(1,0,0),settings,core);
            level.addFreshEntity(shot);
            for(int i=0;i<3 && !shot.isRemoved();i++) shot.tick();
            h.assertTrue(!shot.isRemoved() && shot.getX()-start.x>2.5,type+" hit launcher "+shot.position());
            for(int i=0;i<4 && !shot.isRemoved();i++) shot.tick();
            h.assertTrue(shot.getX()-start.x<5 && (shot.isRemoved() || shot instanceof dev.sablelife.mixin.ArrowGroundAccess grounded && grounded.sablelife$isInGround()),type+" missed wall "+shot.position()+" / "+start);
            shot.discard();
        }
        for (int y=-2;y<=1;y++) level.removeBlock(wall.above(y),false);
    }

    private static void checkLaunch(GameTestHelper h,HeartBlockEntity core,VirtualModule m) {
        var level=h.getLevel();
        var start=ModuleCombat.origin(core,m,true);
        checkOtherLaunchers(h,core,start);
        var victim=pig(h,start.add(12,2,0));
        var shot=new ModuleShot(level,start,Vec3.ZERO,m,core);
        shot.prepareOrb(core,m,victim,null,i->{});
        level.addFreshEntity(shot);
        for(int i=0;i<3;i++)shot.tick();
        h.assertTrue(!shot.isRemoved() && shot.position().distanceTo(start)<.01,"Lost charge");
        for(int i=0;i<5 && !shot.isRemoved();i++) shot.tick();
        h.assertTrue(!shot.isRemoved() && shot.position().distanceTo(start)>2,"Hit emitter on launch "+shot.position());
        var wall=BlockPos.containing(start.add(4,0,0));
        level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        for(int i=0;i<6 && !shot.isRemoved();i++) shot.tick();
        h.assertTrue(shot.isRemoved() && shot.position().distanceTo(start)<5,"Missed wall");
        level.removeBlock(wall,false);
        victim.discard();
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_body_launch")
    public static void fireAcrossOwnBody(GameTestHelper h) { checkMuzzle(h,false); }
    @GameTest(template="combat",batch="orb_box_launch")
    public static void fireAcrossOwnBox(GameTestHelper h) { checkMuzzle(h,true); }

    @GameTest(template="combat",batch="orb_position")
    public static void chargePositionSurvivesMovingMarker(GameTestHelper h) {
        var world= h.getLevel();
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbCharge",1,"");
        m.edit("chargeTime",3,"");
        core.tryActivate(TestActors.creative(world));
        var body=(dev.ryanhcode.sable.sublevel.ServerSubLevel)m.anchors().getFirst().body(core);
        var physics=dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.get(world).getPipeline();
        for(int follow : new int[]{1,0}) {
            h.assertTrue(m.edit("orbFollow",follow,""),"Charge position edit");
            var saved=VirtualModule.load(m.save());
            h.assertTrue(saved.value("orbFollow")==follow,"Charge position reload");
            var origin=ModuleCombat.origin(core,saved,true);
            var target=pig(h,origin.add(0,9,0));
            var shot=new ModuleShot(world,origin,Vec3.ZERO,saved,core);
            shot.prepareOrb(core,saved,target,null,i->{});
            world.addFreshEntity(shot);
            shot.tick();
            physics.teleport(body,new org.joml.Vector3d(body.logicalPose().position()).add(4,0,0),
                    new org.joml.Quaterniond(body.logicalPose().orientation()));
            var moved=ModuleCombat.origin(core,saved,true);
            h.assertTrue(moved.distanceTo(origin)>3.9,"Marker did not move");
            shot.tick();
            shot.tick();
            var expected=follow==1 ? moved : origin;
            h.assertTrue(shot.position().distanceTo(expected)<.001,"Wrong charge position "+follow+" got "+shot.position()+" want "+expected+" original "+origin+" removed "+shot.isRemoved()+" status "+HeartModules.status(m,core)+" ticks "+saved.value("chargeTime")+" active "+core.operational());
            shot.tick();
            h.assertTrue(!shot.isRemoved() && shot.getDeltaMovement().y>0
                    && shot.position().distanceTo(expected)<1,"Wrong launch position "+follow);
            shot.discard();
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="orb")
    public static void sharedDamageAndInterrupt(GameTestHelper h) {
        var world=h.getLevel();
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbCharge",1,"");
        m.edit("orbInterrupt",1,"");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",2,"");
        m.edit("orbBreakChannel",1,"");
        m.edit("orbDeflectChannel",2,"");
        m.edit("chargeTime",4,"");
        core.tryActivate(TestActors.creative(world));
        var origin=ModuleCombat.origin(core,m,true);
        var target=pig(h,origin.add(0,8,0));
        var a=player(h,"OrbA");
        var b=player(h,"OrbB");
        a.setPos(origin);
        b.setPos(origin);
        var first=world.damageSources().playerAttack(a);
        var second=world.damageSources().playerAttack(b);
        var events=new java.util.ArrayList<Integer>();
        var shot=new ModuleShot(world,origin,Vec3.ZERO,m,core);
        shot.prepareOrb(core,m,target,null,events::add);
        world.addFreshEntity(shot);
        shot.tick();
        h.assertTrue(shot.isPickable() && shot.projectileDiameter()<2,"Charging size and hitbox");
        a.attack(shot);
        h.assertTrue(shot.orbProgress()==50,"First melee attack counts once: "+shot.orbProgress());
        h.assertTrue(!shot.hurt(first,100),"Duplicate same tick");
        b.attack(shot);
        h.assertTrue(shot.isRemoved() && events.equals(List.of(1)),"Only interrupt signal "+events);
        m.edit("orbMeasure",1,"");
        m.edit("orbDamage",10,"");
        var saved=VirtualModule.load(m.save());
        h.assertTrue(saved.value("orbDamage")==10 && saved.value("orbMeasure")==1,"Saved threshold");
        var orb=new ModuleShot(world,origin,Vec3.ZERO,saved,core);
        orb.prepareOrb(core,saved,target,null,events::add);
        world.addFreshEntity(orb);
        for(int i=0;i<5;i++) orb.tick();
        h.assertTrue(orb.getDeltaMovement().y>0 && !orb.isRemoved(),"Launch");
        h.assertTrue(orb.hurt(first,4) && orb.orbProgress()==40 && orb.hurt(second,6),"Combined damage");
        h.assertTrue(!orb.isPickable() && orb.getDeltaMovement().y<0 && !orb.hurt(first,5)
                && events.equals(List.of(1,2)),"Single reversal "+events);
        orb.discard();
        target.discard();
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_blast")
    public static void blastBenchmark(GameTestHelper h) {
        var world=h.getLevel();
        var center=Vec3.atCenterOf(h.absolutePos(new BlockPos(9,40,9)));
        var m=new VirtualModule("energy_orb");
        m.edit("blastDamage",0,"");
        var pigs=new java.util.ArrayList<Pig>();
        for(int i=0;i<48;i++) pigs.add(pig(h,center.add(i%8-4,0,i/8-3)));
        var times=new long[24];
        for(int radius:new int[]{4,16}) {
            m.edit("blastRadius",radius,"");
            var tag=dev.sablelife.attack.ModuleBlast.settings(m);
            h.assertTrue(tag.getBoolean("Enabled") && tag.getFloat("Radius")==radius && !tag.getBoolean("Blocks"),"Blast config");
            for(int i=-4;i<times.length;i++) {
                long start=System.nanoTime();
                dev.sablelife.attack.ModuleBlast.explode(world,null,center,tag);
                if(i>=0) times[i]=System.nanoTime()-start;
            }
            java.util.Arrays.sort(times);
            System.out.println("ORB_BENCH radius="+radius+" median_us="+times[12]/1000+" p95_us="+times[22]/1000+" max_us="+times[23]/1000);
        }
        pigs.forEach(Pig::discard);
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_live")
    public static void activationAndReturn(GameTestHelper h) {
        var level=h.getLevel();
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("explode",0,"");
        core.tryActivate(TestActors.creative(level));
        int channel=core.wireless().addInternalSequence();
        m.edit("orbReturnChannel",channel+1,"");
        var origin=ModuleCombat.origin(core,m,true);
        var victim=pig(h,origin.add(0,9,0));
        core.modules().tick(core);
        var shots=level.getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(origin,origin).inflate(4));
        h.assertTrue(shots.size()==1,"Expected one orb, got "+shots.size()+" status "+HeartModules.status(m,core));
        var shot=shots.getFirst();
        for(int i=0;i<5;i++) shot.tick();
        h.assertTrue(!shot.isRemoved() && shot.getY()>origin.y,"Fly toward target");
        h.assertTrue(shot.orbPhase().equals("flying"),"Flight status");
        var defender=player(h,"Return");
        defender.setPos(shot.position());
        float hp=core.health().current();
        defender.attack(shot);
        h.assertTrue(shot.orbProgress()==100,"Reflection by attack");
        h.assertTrue(shot.orbPhase().equals("reflected"),"Deflected status");
        for(int i=0;i<20 && !shot.isRemoved();i++)shot.tick();
        h.assertTrue(shot.isRemoved() && core.health().current()<hp,"Return should damage emitter: "+core.health().current()+" "+shot.position());
        core.modules().tick(core);
        h.assertTrue(core.wireless().output(channel)==15,"Return pulse on internal channel");
        victim.discard();
        h.runAfterDelay(7,()->{
            h.assertTrue(core.wireless().output(channel)==0,"Pulse must expire");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="orb_wall")
    public static void returnBlockedByTerrain(GameTestHelper h) {
        var level=h.getLevel();
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("explode",0,"");
        core.tryActivate(TestActors.creative(level));
        var origin=ModuleCombat.origin(core,m,true);
        var victim=pig(h,origin.add(0,10,0));
        var shot=new ModuleShot(level,origin,Vec3.ZERO,m,core);
        var events=new java.util.ArrayList<Integer>();
        m.edit("orbReturnChannel",1,"");
        shot.prepareOrb(core,m,victim,null,events::add);
        level.addFreshEntity(shot);
        for(int i=0;i<12;i++) shot.tick();
        var wall=BlockPos.containing(origin.add(0,2,0));
        level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        var defender=player(h,"Wall");
        defender.setPos(shot.position());
        defender.attack(shot);
        for(int i=0;i<20 && !shot.isRemoved();i++)shot.tick();
        h.assertTrue(shot.isRemoved() && events.isEmpty() && core.health().current()==100 && shot.getY()>=wall.getY(),"Blocked return");
        level.removeBlock(wall,false);
        victim.discard();
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_tick",timeoutTicks=450)
    public static void repeatedExplosions(GameTestHelper h) {
        var level=h.getLevel();
        var center=Vec3.atCenterOf(h.absolutePos(new BlockPos(9,40,9)));
        var m=new VirtualModule("energy_orb");
        m.edit("blastRadius",16,"");
        m.edit("blastDamage",1,"");
        m.edit("orbKnockback",0,"");
        var tag=dev.sablelife.attack.ModuleBlast.settings(m);
        var pigs=new java.util.ArrayList<Pig>();
        for(int i=0;i<48;i++) pigs.add(pig(h,center.add(i%8-4,0,i/8-3)));
        var server=level.getServer();
        var samples=new java.util.ArrayList<Long>();
        for(int i=1;i<=360;i++) {
            int tick=i;
            h.runAfterDelay(i,()->{
                int phase=(tick-1)/120;
                int local=(tick-1)%120;
                if(local>=20) samples.add(server.getTickTimesNanos()[Math.floorMod(server.getTickCount()-1,100)]);
                if(local%10==0) {
                    pigs.forEach(p->p.setHealth(p.getMaxHealth()));
                    for(int j=0;j<(phase==2?4:phase);j++)
                        dev.sablelife.attack.ModuleBlast.explode(level,null,center,tag);
                }
                if(local==119) {
                    samples.sort(Long::compare);
                    System.out.println("ORB_BENCH phase="+phase+" mean_ms="+samples.stream().mapToLong(Long::longValue).average().orElseThrow()/1e6+
                            " p95_ms="+samples.get(94)/1e6+" max_ms="+samples.getLast()/1e6);
                    samples.clear();
                }
                if(tick==360) {
                    h.assertTrue(pigs.stream().allMatch(p->p.getHealth()<p.getMaxHealth()),"Area damage");
                    pigs.forEach(Pig::discard);
                    h.succeed();
                }
            });
        }
    }

    @GameTest(template="combat",batch="orb_alternatives")
    public static void aimAndDisperse(GameTestHelper h) {
        var level=h.getLevel();
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("orbDeflectChannel",5,"");
        core.tryActivate(TestActors.creative(level));
        var origin=ModuleCombat.origin(core,m,true);
        var target=pig(h,origin.add(0,10,0));
        var player=player(h,"Aim");
        player.setPos(origin);
        for(int mode=1;mode<=2;mode++) {
            m.edit("orbResponse",mode,"");
            var shot=new ModuleShot(level,origin,Vec3.ZERO,m,core);
            var pulses=new java.util.ArrayList<Integer>();
            shot.prepareOrb(core,m,target,null,pulses::add);
            level.addFreshEntity(shot);
            shot.tick();
            shot.hurt(level.damageSources().playerAttack(player),4);
            h.assertTrue(pulses.equals(List.of(5)),"Single deflection event");
            if(mode==1)h.assertTrue(!shot.isRemoved() && shot.getDeltaMovement().normalize().dot(player.getLookAngle())>.999,"Player aim");
            else h.assertTrue(shot.isRemoved() && target.getHealth()==target.getMaxHealth(),"Disperse without explosion");
            shot.discard();
        }
        target.discard();
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_shell")
    public static void shellSettings(GameTestHelper h) {
        var m=new VirtualModule("energy_orb");
        for(int layer:new int[]{0,3,4,5}) {
            String key=layer==0?"orbRing":layer==3?"orbArc":layer==4?"orbVortex":"orbBurst";
            int max=layer==0?6:layer==3?8:layer==4?12:48;
            m.edit("orbShell",layer,"");
            var old=m.save();
            var settings=old.getCompound("Settings");
            for(String suffix:java.util.List.of("Count","Width","Radius")) settings.remove(key+suffix);
            m=VirtualModule.load(old);
            h.assertTrue(m.value(key+"Count")== (layer==0?2:layer==5?22:3) && m.value(key+"Width")==1,"Legacy dimensions");
            h.assertTrue(!m.edit(key+"Count",1.5,"") && !m.edit(key+"Count",max+1,"")
                    && !m.edit(key+"Width",0,"") && !m.edit(key+"Width",4.1,""),"Bounds");
            for(int mode:new int[]{0,1}) {
                int count=mode==0?max:1;
                float width=mode==0?4:.1f;
                m.edit("orbRender",mode,"");
                m.edit(key+"Count",count,"");
                m.edit(key+"Width",mode==0?4:.1,"");
                m.edit("orbRingRadius",1.5,"");
                m.edit("orbBurstLength",4,"");
                m=VirtualModule.load(m.save());
                var tag=dev.sablelife.attack.OrbFlight.style(m);
                h.assertTrue(tag.getInt("shellCount")==count && tag.getFloat("shellWidth")==width
                        && (layer==5?tag.getFloat("burstLength")==4:!tag.contains("burstLength"))
                        && (layer==0?tag.getFloat("ringRadius")==1.5f:!tag.contains("ringRadius")),"Active shell only");
            }
        }
        m.edit("orbShell",1,"");
        h.assertTrue(!dev.sablelife.attack.OrbFlight.style(m).contains("shellCount"),"No shell");
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_render")
    public static void radiantModes(GameTestHelper h) {
        var m=new VirtualModule("energy_orb");
        h.assertTrue(m.value("orbRender")==0,"3D default");
        var old=m.save();
        old.getCompound("Settings").remove("orbRender");
        m=VirtualModule.load(old);
        h.assertTrue(m.value("orbRender")==0,"Legacy 3D default");
        for(int mode:new int[]{1,0}) {
            m.edit("orbRender",mode,"");
            for(int layer=0;layer<=5;layer++) {
                m.edit("orbShell",layer,"");
                m=VirtualModule.load(m.save());
                var style=dev.sablelife.attack.OrbFlight.style(m);
                h.assertTrue(style.getBoolean("orb2D")==(mode==1) && style.getFloat("orbShell")==layer,"Style round trip");
            }
        }
        m.edit("orbRender",1,"");
        for(int core=1;core<=3;core++) {
            m.edit("orbCore",core,"");
            h.assertTrue(!dev.sablelife.attack.OrbFlight.style(m).contains("orb2D"),"Other cores ignore mode");
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_impact")
    public static void directImpactParticles(GameTestHelper h) {
        var m=new VirtualModule("energy_orb");
        var impact=m.movementParticles("Impact");
        h.assertTrue(dev.sablelife.module.ModuleFields.find(m.type(),"impactVisual")==null
                && impact.particles().equals(List.of("minecraft:explosion")),"Expected direct explosion selector");
        var visual=dev.sablelife.module.ImpactVisual.of(m,4);
        h.assertTrue(visual.custom() && visual.count()==1 && visual.particles().size()==1,"Default impact");
        m.edit("impactCount",7,"");
        impact.editParticle("add","minecraft:flame");
        var old=m.save();
        old.getCompound("Settings").putDouble("impactVisual",1);
        var restored=VirtualModule.load(old);
        var selected=dev.sablelife.module.ImpactVisual.of(VirtualModule.load(restored.save()),4);
        h.assertTrue(selected.custom() && selected.count()==7 && selected.particles().size()==2,"Lost selected particles");
        h.assertTrue(!dev.sablelife.module.ImpactVisual.of(new VirtualModule("mortar"),4).custom(),"Mortar default changed");
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_styles")
    public static void orbAppearance(GameTestHelper h) {
        var m=new VirtualModule("energy_orb");
        for(int mode:new int[]{0,1}) {
            m.edit("orbRender",mode,"");
            m=VirtualModule.load(m.save());
            var style=dev.sablelife.attack.OrbFlight.style(m);
            h.assertTrue(style.getBoolean("orbRays") && style.getFloat("orbGlow")==.4F
                    && style.getFloat("orbShell")==1,"New radiant orbs start with glow and rays, no shell");
        }
        m.edit("orbGlow",.7,"");
        var old=m.save();
        old.getCompound("Settings").remove("orbRays");
        old.getCompound("Settings").putDouble("orbShell",0);
        var restored=VirtualModule.load(old);
        h.assertTrue(restored.value("orbShell")==0 && restored.value("orbRays")==0,"Legacy ring style");
        old.getCompound("Settings").remove("orbGlow");
        old.getCompound("Settings").remove("orbShell");
        var legacy=VirtualModule.load(old);
        h.assertTrue(legacy.value("orbShell")==0 && legacy.value("orbGlow")==.7,"Legacy defaults");
        for(int enabled:new int[]{0,1}) {
            m.edit("orbRays",enabled,"");
            m=VirtualModule.load(m.save());
            h.assertTrue(dev.sablelife.attack.OrbFlight.style(m).getBoolean("orbRays")==(enabled==1),"Saved rays flag");
        }
        m.edit("orbCore",3,"");
        h.assertTrue(!dev.sablelife.attack.OrbFlight.style(m).getBoolean("orbRays"),"No rays on crystals");
        m.edit("orbCore",0,"");
        h.assertTrue(!m.editParticle("add","minecraft:flame"),"Orb must reject flight particles");
        h.assertTrue(m.particles().isEmpty(),"Unexpected flight particles");
        h.succeed();
    }

    @GameTest(template="combat",batch="piercing")
    public static void penetratingShot(GameTestHelper h) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("explode",0,"");
        m.edit("orbSize",.5,"");
        m.edit("speed",4,"");
        m.edit("pierceEnabled",1,"");
        m.edit("pierceCount",2,"");
        m.edit("pierceRetention",50,"");
        m.edit("orbTracking",1,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var start=ModuleCombat.origin(core,m,true);
        var a=pig(h,start.add(0,3,0));
        var b=pig(h,start.add(0,4,0));
        var c=pig(h,start.add(0,5,0));
        core.modules().tick(core);
        var shot=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(start,start).inflate(4)).getFirst();
        for(int i=0;i<4&&!shot.isRemoved();i++)shot.tick();
        h.assertTrue(shot.isRemoved() && a.getHealth()==2 && b.getHealth()==6 && c.getHealth()==8,
                "Expected 8/4/2 damage, health "+a.getHealth()+"/"+b.getHealth()+"/"+c.getHealth());
        h.assertTrue(dev.sablelife.heart.SurvivalTokens.castCost(m,1,1)==70,"Piercing price");
        h.succeed();
    }

    @GameTest(template="combat",batch="homing_probe")
    public static void homingFlightMatrix(GameTestHelper h) {
        var level=h.getLevel();
        var core=core(h);
        var m=module(core,"homing");
        m.edit("explode",0,"");
        m.edit("chargeTime",0,"");
        m.edit("homingDeploy",0,"");
        core.tryActivate(TestActors.creative(level));
        var center=ModuleCombat.origin(core,m,true).add(0,4,0);
        int hits=0, trials=0;
        for(double strength:new double[]{.5,.01,1}) for(double speed:new double[]{.3,2})
        for(boolean above:new boolean[]{false,true}) for(int distance:new int[]{3,10})
        for(boolean moving:new boolean[]{false,true}) {
            m.edit("speed",speed,"");
            m.edit("homingTracking",strength,"");
            var target=pig(h,center.add(0,0,distance));
            var shot=ModuleShot.homing(level,center.add(0,above?1:0,above?0:1),center,m,core,0);
            level.addFreshEntity(shot);
            int ticks=0;
            while(!shot.isRemoved() && ticks++<210) {
                if(moving) {
                    double dx=.1*(ticks%60<30?1:-1);
                    target.setDeltaMovement(dx,0,0);
                    target.setPos(target.position().add(dx,0,0));
                }
                shot.tick();
            }
            trials++;
            if(target.getHealth()<10)hits++;
            else System.out.println("MISS homing "+strength+" "+speed+" above="+above+" d="+distance+" moving="+moving+" ticks="+ticks+" locked="+target.getUUID().equals(shot.homingTarget()));
            shot.discard();
            target.discard();
        }
        System.out.println("Homing hits "+hits+"/"+trials);
        h.assertTrue(hits==trials,"No hits in matrix");
        h.succeed();
    }

    @GameTest(template="combat",batch="piercing_return")
    public static void reflectedPass(GameTestHelper h) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("explode",0,"");
        m.edit("orbSize",.5,"");
        m.edit("speed",1,"");
        m.edit("pierceEnabled",1,"");
        m.edit("pierceCount",1,"");
        m.edit("pierceRetention",50,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var start=ModuleCombat.origin(core,m,true);
        var a=pig(h,start.add(0,4,0));
        core.modules().tick(core);
        var shot=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(start,start).inflate(4)).getFirst();
        for(int i=0;i<6;i++)shot.tick();
        h.assertTrue(!shot.isRemoved() && a.getHealth()==2,"Outbound pass");
        a.invulnerableTime=0;
        var b=pig(h,start.add(0,2,0));
        reflect(h,shot);
        for(int i=0;i<14&&!shot.isRemoved();i++)shot.tick();
        h.assertTrue(shot.isRemoved() && a.getHealth()==2 && b.getHealth()==6,"Return damage "+a.getHealth()+" "+b.getHealth());
        h.succeed();
    }

    @GameTest(template="combat",batch="piercing_blast")
    public static void finalBlastOnly(GameTestHelper h) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("explode",1,"");
        m.edit("blastRadius",2,"");
        m.edit("blastDamage",6,"");
        m.edit("orbSize",.5,"");
        m.edit("speed",1,"");
        m.edit("pierceEnabled",1,"");
        m.edit("pierceCount",1,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var start=ModuleCombat.origin(core,m,true);
        pig(h,start.add(0,4,0));
        var early=pig(h,start.add(1,4,0));
        pig(h,start.add(0,9,0));
        var late=pig(h,start.add(1,9,0));
        core.modules().tick(core);
        var shot=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(start,start).inflate(4)).getFirst();
        for(int i=0;i<14&&!shot.isRemoved();i++)shot.tick();
        h.assertTrue(shot.isRemoved() && early.getHealth()==10 && late.getHealth()<10,"Splash "+early.getHealth()+" "+late.getHealth());
        h.succeed();
    }

    @GameTest(template="combat",batch="homing_wall")
    public static void homingWall(GameTestHelper h) {
        var core=core(h);
        var m=module(core,"homing");
        m.edit("explode",0,"");
        m.edit("homingDeploy",0,"");
        m.edit("chargeTime",0,"");
        m.edit("speed",2,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var center=ModuleCombat.origin(core,m,true).add(0,4,0);
        var pig=pig(h,center.add(0,0,10));
        var shot=ModuleShot.homing(h.getLevel(),center.add(0,0,1),center,m,core,0);
        h.getLevel().addFreshEntity(shot);
        shot.tick();
        h.assertTrue(pig.getUUID().equals(shot.homingTarget()),"Missing lock");
        var wall=BlockPos.containing(center.add(0,0,5));
        h.getLevel().setBlockAndUpdate(wall,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        for(int i=0;i<10&&!shot.isRemoved();i++)shot.tick();
        h.assertTrue(shot.isRemoved() && pig.getHealth()==10 && shot.getZ()<=wall.getZ()+1,"Wall failed");
        h.succeed();
    }

    @GameTest(template="combat",batch="piercing_price")
    public static void survivalPiercePrice(GameTestHelper h) {
        var level=h.getLevel();
        var core=coreAt(h,9,40,true);
        var m=module(core,"energy_orb");
        var author=TestActors.creative(level);
        h.assertTrue(core.depositSurvivalTokens(author,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND,2)),"Deposit");
        m.edit("orbSize",4,"");
        m.edit("pierceEnabled",1,"");
        m.edit("pierceRetention",80,"");
        // 8 * (1 + .8 + .64 + .512) * 2 * 1.35 + 80 = 143.7632
        var snapshot=VirtualModule.load(m.save());
        h.assertTrue(dev.sablelife.heart.SurvivalTokens.castCost(snapshot,1,1)==144,"Potential price");
        core.tryActivate(author);
        var start=ModuleCombat.origin(core,m,true);
        pig(h,start.add(0,9,0));
        long before=core.survivalTokenBalance();
        core.modules().tick(core);
        core.modules().tick(core);
        h.assertTrue(before-core.survivalTokenBalance()==144,"Expected single debit: "+before+" -> "+core.survivalTokenBalance());
        h.succeed();
    }

    private static net.minecraft.world.entity.Entity fire(GameTestHelper h,HeartBlockEntity core,VirtualModule m,Vec3 start) {
        var level=h.getLevel();
        net.minecraft.world.entity.Entity shot;
        if(m.type().equals("arrow")) {
            var arrow=new dev.sablelife.attack.ModuleArrow(SableLife.MODULE_ARROW.get(),level);
            arrow.configure(m);
            arrow.launcher(core);
            arrow.setPos(start);
            arrow.setBaseDamage(m.value("damage"));
            arrow.setDeltaMovement(0,0,m.value("speed"));
            arrow.setNoGravity(true);
            dev.sablelife.attack.ModuleBlast.configure(arrow,m);
            shot=arrow;
        } else shot=new ModuleShot(level,start,new Vec3(0,0,m.value("speed")),m,core);
        level.addFreshEntity(shot);
        return shot;
    }

    @GameTest(template="combat",batch="weapon_pass")
    public static void arrowAndGunPiercing(GameTestHelper h) {
        var core=core(h);
        for(String type:List.of("arrow","gun")) {
            var m=module(core,type);
            m.edit("speed",4,"");
            m.edit("damage",2,"");
            m.edit("pierceCount",2,"");
            m.edit("pierceRetention",50,"");
            var origin=ModuleCombat.origin(core,m,true).add(0,type.equals("arrow")?6:30,0);
            for(int mode=0;mode<=3;mode++) {
                var point=origin.add(0,mode*5,0);
                m.edit("pierceEnabled",mode==0?0:1,"");
                m.edit("explode",mode==3?1:0,"");
                m.edit("blastRadius",1,"");
                m.edit("blastDamage",3,"");
                var a=pig(h,point.add(0,0,1));
                var b=pig(h,point.add(0,0,2.1));
                var c=pig(h,point.add(0,0,3.3));
                var side=pig(h,point.add(1.1,0,3.3));
                var wall=BlockPos.containing(point.add(0,0,2.6));
                if(mode==2) h.getLevel().setBlockAndUpdate(wall,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                var shot=fire(h,core,m,point);
                shot.tick();
                float first=type.equals("arrow")?8:2;
                String state=type+" "+mode+" hp "+a.getHealth()+" "+b.getHealth()+" "+c.getHealth()+" "+side.getHealth();
                h.assertTrue(a.getHealth()==10-first,state);
                if(mode==0)h.assertTrue(b.getHealth()==10 && c.getHealth()==10,state);
                if(mode==1)h.assertTrue(b.getHealth()==10-first/2 && c.getHealth()==10-first/4 && shot.isRemoved(),state);
                if(mode==2)h.assertTrue(c.getHealth()==10 && (shot.isRemoved()||shot.getZ()<=wall.getZ()+.1),state);
                if(mode==3)h.assertTrue(side.getHealth()<10 && shot.isRemoved(),state);
                shot.discard();
            }
            m.edit("explode",0,"");
            var price=type.equals("arrow")?dev.sablelife.heart.SurvivalTokens.arrowCost(m,1,1):dev.sablelife.heart.SurvivalTokens.gunVolleyCost(m,1);
            h.assertTrue(price==14,type+" price "+price);
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="weapon_reload")
    public static void weaponPiercingReload(GameTestHelper h) {
        var core=core(h);
        for(String type:List.of("arrow","gun")) {
            var m=module(core,type);
            m.edit("speed",2,"");
            m.edit("damage",4,"");
            m.edit("pierceEnabled",1,"");
            m.edit("pierceCount",1,"");
            m.edit("pierceRetention",50,"");
            var point=ModuleCombat.origin(core,m,true).add(0,type.equals("arrow")?5:16,0);
            var first=pig(h,point.add(0,0,1.8));
            var second=pig(h,point.add(0,0,3.3));
            var original=fire(h,core,m,point);
            original.tick();
            float hp=first.getHealth();
            h.assertTrue(hp<10 && !original.isRemoved(),type+" first pass");
            var tag=original.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            original.discard();
            first.invulnerableTime=0;
            var restored=original.getType().create(h.getLevel());
            restored.load(tag);
            restored.tick();
            h.assertTrue(first.getHealth()==hp && restored.isRemoved() && second.getHealth()==(type.equals("arrow")?6:8),
                    type+" reload "+first.getHealth()+" "+second.getHealth());
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_interval")
    public static void overlappingOrbs(GameTestHelper h) { interval(h,true); }

    @GameTest(template="combat",batch="orb_interval_legacy")
    public static void singleOrbByDefault(GameTestHelper h) { interval(h,false); }

    private static void interval(GameTestHelper h, boolean repeat) {
        var core=core(h);
        var m=module(core,"energy_orb");
        m.edit("orbCharge",1,"");
        m.edit("chargeTime",10,"");
        m.edit("speed",.1,"");
        m.edit("interval",5,"");
        if (repeat) m.edit("orbRepeat",1,"");
        h.assertTrue(VirtualModule.load(m.save()).value("orbRepeat")== (repeat?1:0),"Repeat setting");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var origin=ModuleCombat.origin(core,m,true);
        pig(h,origin.add(0,12,0));
        core.modules().tick(core);
        h.runAfterDelay(13,()->{
            var shots=h.getLevel().getEntitiesOfClass(ModuleShot.class,new net.minecraft.world.phys.AABB(origin,origin).inflate(6),ModuleShot::energyOrb);
            h.assertTrue(shots.size()==(repeat?3:1),"Unexpected concurrent count "+shots.size());
            h.assertTrue(shots.stream().anyMatch(s->s.orbPhase().equals("flying")),"First orb released");
            if(repeat) h.assertTrue(shots.stream().anyMatch(s->s.orbPhase().equals("charging")),"Independent charge");
            m.edit("enabled",0,"");
            core.modules().tick(core);
            h.assertTrue(shots.stream().allMatch(ModuleShot::isRemoved),"All shots cleared");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="homing_intercept")
    public static void missileInterception(GameTestHelper h) {
        var world=h.getLevel();
        var core=core(h);
        var m=module(core,"homing");
        m.edit("explode",1,"");
        core.tryActivate(TestActors.creative(world));
        var center=ModuleCombat.origin(core,m,true).add(0,4,0);
        var target=pig(h,center.add(0,0,10));
        var defender=player(h,"Intercept");
        var hit=world.damageSources().playerAttack(defender);
        var legacy=ModuleShot.homing(world,center,center,m,core,0);
        h.assertTrue(!legacy.isPickable() && !legacy.hurt(hit,1) && !legacy.isRemoved(),"Default missile");
        m.edit("homingIntercept",1,"");
        for(int phase=0;phase<3;phase++) {
            m.edit("homingDeploy",phase==0?10:0,"");
            m.edit("chargeTime",phase==1?10:0,"");
            var shot=ModuleShot.homing(world,center.add(0,0,1),center,m,core,0,target.getUUID());
            world.addFreshEntity(shot);
            shot.tick();
            h.assertTrue(shot.hovering()==(phase!=2) && shot.isPickable() && shot.canBeHitByProjectile(),"Targetable phase "+phase);
            h.assertTrue(!shot.hurt(world.damageSources().generic(),1),"Environment ignored");
            var nearby=pig(h,shot.position());
            h.assertTrue(shot.hurt(hit,1) && shot.isRemoved() && !shot.hurt(hit,1),"Single hit "+phase);
            h.assertTrue(nearby.getHealth()==nearby.getMaxHealth(),"No explosion");
            nearby.discard();
        }
        var missile=ModuleShot.homing(world,center,center,m,core,0);
        var restored=new ModuleShot(SableLife.MODULE_SHOT.get(),world);
        restored.load(missile.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(restored.isPickable(),"Restored missile remains interceptable");
        world.addFreshEntity(restored);
        var arrow=new net.minecraft.world.entity.projectile.Arrow(EntityType.ARROW,world);
        arrow.setOwner(defender);
        arrow.setPos(restored.getBoundingBox().getCenter().add(-2,0,0));
        arrow.setDeltaMovement(3,0,0);
        world.addFreshEntity(arrow);
        arrow.tick();
        h.assertTrue(restored.isRemoved(),"Player arrow intercepts missile");
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_mark_direction")
    public static void straightWithoutTarget(GameTestHelper h) {
        var level=h.getLevel();
        var core=coreAt(h,9,180);
        var m=module(core,"energy_orb");
        m.edit("targetRange",8,""); m.edit("orbTracking",1,"");
        m.edit("lineOfSight",1,"");
        m.edit("orbRepeat",1,"");
        m.edit("interval",5,"");
        m.edit("orbCharge",1,"");
        m.edit("chargeTime",2,"");
        m.edit("explode",0,"");
        core.tryActivate(TestActors.creative(level));
        var origin=ModuleCombat.origin(core,m,true);
        var bounds=new net.minecraft.world.phys.AABB(origin,origin).inflate(8);
        core.modules().tick(core);
        h.assertTrue(m.value("orbAim")==0,"Default mode"); h.assertTrue(level.getEntitiesOfClass(ModuleShot.class,bounds).isEmpty(),"Default requires a target");
        m.edit("orbAim",1,"");
        core.modules().changed();
        var saved=VirtualModule.load(m.save());
        h.assertTrue(saved.value("orbAim")==1 && saved.value("orbTracking")==1,"Stored mode and hidden tracking");
        for(String field:List.of("target","targetRange","lineOfSight","orbTracking"))
            h.assertTrue(!dev.sablelife.module.SurfaceFieldSettings.visible(saved,field),"Hidden "+field);
        h.runAfterDelay(9,()->{
            var shots=level.getEntitiesOfClass(ModuleShot.class,bounds,ModuleShot::energyOrb);
            h.assertTrue(shots.size()>=1 && shots.getFirst().getDeltaMovement().y>0,"Launch without target");
            pig(h,origin.add(5,0,0));
        });
        h.runAfterDelay(14,()->{
            var shots=level.getEntitiesOfClass(ModuleShot.class,bounds,ModuleShot::energyOrb);
            h.assertTrue(shots.size()>=2,"Repeat straight shots");
            for(var shot:shots) if(shot.orbPhase().equals("flying"))
                h.assertTrue(shot.getDeltaMovement().normalize().dot(ModuleCombat.baseDirection(core,m))>.999,"Ignores off-axis target");
            m.edit("orbAim",0,"");
            h.assertTrue(m.value("orbTracking")==1 && dev.sablelife.module.SurfaceFieldSettings.visible(m,"targetRange"),"Restore targeting");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="orb_flight_limit")
    public static void orbFlightLimits(GameTestHelper h) {
        var core=coreAt(h,9,185);
        var m=module(core,"energy_orb");
        m.edit("orbAim",1,"");
        m.edit("explode",0,"");
        m.edit("orbDeflect",1,"");
        m.edit("orbHits",1,"");
        m.edit("orbResponse",1,"");
        m.edit("orbMultiplier",1,"");
        m.edit("speed",.25,"");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var origin=ModuleCombat.origin(core,m,true);
        var world=h.getLevel();
        java.util.function.Supplier<ModuleShot> spawn=()->{
            var shot=new ModuleShot(world,origin,Vec3.ZERO,m,core);
            shot.prepareOrb(core,m,null,null,channel->{});
            world.addFreshEntity(shot);
            return shot;
        };
        h.assertTrue(m.value("orbLife")==600,"Default 30 seconds");
        m.edit("orbLife",0,"");
        h.assertTrue(m.value("orbLife")==1,"Minimum one tick");
        var brief=spawn.get();
        brief.tick();
        h.assertTrue(!brief.isRemoved() && brief.getY()>origin.y(),"First step");
        brief.tick();
        h.assertTrue(brief.isRemoved(),"Time before range");
        m.edit("orbLife",1201,"");
        h.assertTrue(m.value("orbLife")==1200,"Maximum 60 seconds");
        m.edit("range",1,"");
        var shortRange=spawn.get();
        for(int i=0;i<5;i++) shortRange.tick();
        h.assertTrue(shortRange.isRemoved() && Math.abs(shortRange.position().distanceTo(origin)-1)<.001,"Range before time");
        m.edit("range",64,"");
        m.edit("orbLife",6,"");
        m.edit("orbCharge",1,"");
        m.edit("chargeTime",10,"");
        var charged=spawn.get();
        for(int i=0;i<10;i++) charged.tick();
        h.assertTrue(!charged.isRemoved() && charged.position().distanceTo(origin)<.001,"Charging consumes no flight ticks");
        for(int i=0;i<5;i++) charged.tick();
        h.assertTrue(!charged.isRemoved() && charged.orbPhase().equals("flying"),"Flight starts after charge");
        reflect(h,charged);
        for(int i=0;i<6;i++) charged.tick();
        h.assertTrue(!charged.isRemoved(),"Reflection grants a fresh flight time");
        charged.tick();
        h.assertTrue(charged.isRemoved(),"Reflected flight expires");
        m.edit("orbCharge",0,"");
        m.edit("orbLife",601,"");
        m.edit("speed",.05,"");
        var extended=spawn.get();
        for(int i=0;i<601;i++) extended.tick();
        h.assertTrue(!extended.isRemoved(),"Flight can exceed old cap");
        extended.tick();
        h.assertTrue(extended.isRemoved(),"Custom cap");
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_fx")
    public static void orbBurstSettings(GameTestHelper h) {
        var m=new VirtualModule("energy_orb");
        var point=new net.minecraft.world.phys.Vec3(2,4,6);
        h.assertTrue(m.value("blastStyle")==1,"New orb defaults to Energy Burst");
        var legacy=m.save();
        legacy.getCompound("Settings").remove("blastStyle");
        m=VirtualModule.load(legacy);
        var original=dev.sablelife.module.ImpactVisual.of(m,4);
        h.assertTrue(!dev.sablelife.module.OrbBurst.of(m,point,false).valid(),"Legacy particles only");
        m.edit("blastRadius",16,"");
        for(int i=1;i<=4;i++) {
            m.edit("blastStyle",i,"");
            var copy=VirtualModule.load(m.save());
            var fx=dev.sablelife.module.OrbBurst.of(copy,point,false);
            h.assertTrue(fx.valid() && fx.style()==i && fx.radius()==16 && fx.ticks()==20,"Style "+i);
            h.assertTrue(dev.sablelife.module.ImpactVisual.of(copy,4).particles().equals(original.particles()),"Keep particles");
            h.assertTrue(fx.color()!=dev.sablelife.module.OrbBurst.of(copy,point,true).color(),"Reflection tint");
        }
        m.edit("blastTint",1,"");
        m.edit("blastDuration",100,"");
        m.edit("blastVisualRadius",64,"");
        var fx=dev.sablelife.module.OrbBurst.of(VirtualModule.load(m.save()),point,true);
        h.assertTrue(fx.radius()==64 && fx.ticks()==100 && m.value("blastRadius")==16
                && fx.equals(dev.sablelife.module.OrbBurst.of(m,point,false)),"Independent settings");
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            dev.sablelife.module.OrbBurst.CODEC.encode(buf,fx);
            h.assertTrue(buf.readableBytes()==34 && fx.equals(dev.sablelife.module.OrbBurst.CODEC.decode(buf)),"Payload");
        } finally { buf.release(); }
        h.assertTrue(!new dev.sablelife.module.OrbBurst(point,4,0,65,20).valid(),"Invalid radius");
        h.succeed();
    }

    @GameTest(template="combat",batch="orb_fx")
    public static void orbParticleBurst(GameTestHelper h) {
        var m=new VirtualModule("energy_orb");
        var point=new net.minecraft.world.phys.Vec3(2,4,6);
        m.edit("impactCount",7,"");
        m.edit("blastStyle",5,"");
        m.edit("blastRadius",6,"");
        m.movementParticles("Impact").editParticle("add","minecraft:flame");
        var copy=VirtualModule.load(m.save());
        var tag=dev.sablelife.attack.ModuleBlast.settings(copy);
        var particles=dev.sablelife.module.ImpactVisual.load(tag.getCompound("ImpactVisual")).particles();
        h.assertTrue(tag.getInt("BurstCount")==96 && tag.getFloat("BurstRadius")==6 && particles.size()==2,"Burst snapshot");
        var packet=new OrbParticleBurst(point,6,20,96,particles);
        for(int i=0;i<96;i++) {
            var path=packet.path(i);
            h.assertTrue(path.from().equals(point) && Math.abs(point.distanceTo(path.to())-6)<1e-6
                    && path.id().equals(particles.get(i%2).id()) && path.life()>=21,"Radial path "+i);
        }
        new OrbParticleBurst(point,6,20,96,java.util.List.of()).forEachPath(p->h.fail("Empty burst emitted a particle"));
        copy.edit("blastVisualRadius",64,"");
        copy.edit("blastParticleCount",128,"");
        var large=dev.sablelife.attack.ModuleBlast.settings(copy);
        h.assertTrue(large.getFloat("Radius")==6 && large.getFloat("BurstRadius")==64
                && large.getInt("BurstCount")==128,"Independent radius and count");
        copy.edit("blastStyle",0,"");
        h.assertTrue(!dev.sablelife.attack.ModuleBlast.settings(copy).contains("BurstCount")
                && copy.value("impactCount")==7,"Restore disk");
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            var entry=new dev.sablelife.module.ModuleParticles.Entry("a".repeat(80),1200,4,-1);
            for(var data:java.util.List.of(packet,new OrbParticleBurst(point,64,100,128,java.util.Collections.nCopies(16,entry)))) {
                buf.clear();
                OrbParticleBurst.CODEC.encode(buf,data);
                h.assertTrue(data.equals(OrbParticleBurst.CODEC.decode(buf)) && !buf.isReadable(),"Burst codec");
            }
            buf.clear();
            buf.writeVec3(point);buf.writeFloat(4);buf.writeByte(20);buf.writeByte(96);buf.writeVarInt(17);
            boolean rejected=false;
            try {OrbParticleBurst.CODEC.decode(buf);}catch(io.netty.handler.codec.DecoderException expected){rejected=true;}
            h.assertTrue(rejected,"Oversized palette");
            buf.clear();
            rejected=false;
            try {
                OrbParticleBurst.CODEC.encode(buf,new OrbParticleBurst(point,6,20,96,java.util.List.of(
                        new dev.sablelife.module.ModuleParticles.Entry("a".repeat(81),20,1,-1))));
            } catch(io.netty.handler.codec.EncoderException expected){rejected=true;}
            h.assertTrue(rejected,"Oversized particle id");
        } finally {buf.release();}
        h.succeed();
    }
}
