package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.ownership.LoadedCoreIndex;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder("sablelife_defense_tests")
@PrefixGameTestTemplate(false)
public final class HitImmunityGameTests {
    private static HeartBlockEntity core(GameTestHelper h){
        var level=h.getLevel();var p=h.absolutePos(new BlockPos(4,40,4));level.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());level.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());
        var body=SubLevelAssemblyHelper.assembleBlocks(level,p,List.of(p,p.east()),new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY(),p.getZ()));
        var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());core.configure(1000,100);core.tryActivate(TestActors.creative(level));LoadedCoreIndex.observe(core);
        for(int i=0;i<3;i++){var module=core.modules().add("entity_hitbox");module.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.UP)));}
        core.modules().damageBoxes.tick(core);return core;
    }
    private static List<EntityHitbox> boxes(HeartBlockEntity core){return core.modules().damageBoxes.entities();}
    private static void hit(HeartBlockEntity core,DamageSource source,float damage){for(var box:boxes(core))box.hurt(source,damage);core.modules().damageBoxes.flush(core);}
    private static void hp(GameTestHelper h,HeartBlockEntity core,float expected){h.assertTrue(Math.abs(core.health().current()-expected)<.001,"Expected HP "+expected+", got "+core.health().current());}

    @GameTest(template="combat",batch="immune_melee_dodge")
    public static void meleeDodgeAcrossReceivers(GameTestHelper h) {
        var c=core(h);
        var attacker=TestActors.creative(h.getLevel());
        attacker.setPos(dev.sablelife.module.ModuleArena.corePosition(c).add(0,0,-2));
        var dodge=c.modules().add("ender_dodge");
        dodge.edit("dodgeMelee",1,"");
        dodge.edit("dodgeChance",100,"");
        dodge.edit("dodgeGround",0,"");
        h.assertTrue(boxes(c).size()==3,"Missing receivers");
        hit(c,h.getLevel().damageSources().playerAttack(attacker),10);
        hp(h,c,1000);
        h.assertTrue(c.wireless().master(),"Core disabled");
        h.succeed();
    }

    @GameTest(template="combat",batch="immune_default")
    public static void meleeOnlyDefaultAndLegacyTimer(GameTestHelper h) {
        var c=core(h);
        var a=TestActors.creative(h.getLevel());
        var registry=h.getLevel().registryAccess();
        var legacy=c.saveWithoutMetadata(registry);
        legacy.remove("HitImmunitySplit");
        legacy.remove("HitImmunityByType");
        legacy.putInt("HitImmunityTicks",7);
        var copy=new HeartBlockEntity(c.getBlockPos(),c.getBlockState());
        copy.loadWithComponents(legacy,registry);
        var melee=dev.sablelife.combat.ImpactKind.MELEE;
        h.assertTrue(!copy.hitImmunity().separate() && copy.hitImmunity().ticks(melee)==7,"Legacy mode lost");
        h.assertTrue(c.hitImmunity().separate() && c.hitImmunity().ticks(melee)==2,"New melee default");
        var attack=h.getLevel().damageSources().playerAttack(a);
        hit(c,attack,10);
        hit(c,attack,10);
        hit(c,arrowSource(h,a),4);
        hp(h,c,986);
        h.runAfterDelay(1,()->{hit(c,attack,10);hp(h,c,986);});
        h.runAfterDelay(2,()->{
            hit(c,attack,10);
            hp(h,c,976);
            h.assertTrue(c.editCore(a,"immuneMelee",0,""),"Disable melee");
            copy.loadWithComponents(c.saveWithoutMetadata(registry),registry);
            h.assertTrue(copy.hitImmunity().separate() && copy.hitImmunity().ticks(melee)==0,"Explicit zero lost");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="immune_split")
    public static void separateTimersAndShooterVolley(GameTestHelper h) {
        var c=core(h);
        var a=TestActors.creative(h.getLevel());
        var b=TestActors.creative(h.getLevel());
        var melee=dev.sablelife.module.ArmorRules.HitType.MELEE;
        for(var m:c.modules().all())m.edit("hitboxDamageMode",1,"");
        h.assertTrue(c.editCore(a,"immuneSplit",1,"") && c.editCore(a,"immuneMelee",2,""),"Split setup");
        h.assertTrue(!c.editCore(a,"immuneOther",11,""),"Invalid other duration");
        var registry=h.getLevel().registryAccess();
        var copy=new HeartBlockEntity(c.getBlockPos(),c.getBlockState());
        copy.loadWithComponents(c.saveWithoutMetadata(registry),registry);
        h.assertTrue(copy.hitImmunity().separate() && copy.hitImmunity().ticks(dev.sablelife.combat.ImpactKind.MELEE)==40,
                "Separate timer lost on reload");
        hit(c,h.getLevel().damageSources().playerAttack(a),10);
        hp(h,c,990);
        h.runAfterDelay(1,()->{
            h.assertTrue(c.editCore(a,"immuneSplit",1,"") && !c.damageAt(c.getBlockPos(),10,a,melee),"Melee timer lost");
            hit(c,arrowSource(h,a),10);
            hp(h,c,980);
            var dodge=c.modules().add("ender_dodge");
            dodge.edit("dodgeChance",100,"");
            dodge.edit("dodgeGround",0,"");
            for(int i=0;i<9;i++)hit(c,arrowSource(h,a),4);
            hp(h,c,980);
            hit(c,arrowSource(h,b),4);
            hp(h,c,976);
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="immune_volley")
    public static void globalProtectsOneFullTickAfterVolley(GameTestHelper h) {
        var c=core(h);
        h.assertTrue(c.editCore(TestActors.creative(h.getLevel()),"immuneSplit",0,""),"Unified setup");
        var shooter=TestActors.creative(h.getLevel());
        h.assertTrue(c.editCore(shooter,"immuneTime",.05,"") && c.editCore(shooter,"immuneGlobal",1,""),"Global setup");
        var other=TestActors.creative(h.getLevel());
        for (int i=0;i<9;i++) hit(c,arrowSource(h,shooter),4);
        hit(c,arrowSource(h,other),4);
        hp(h,c,960);
        h.runAfterDelay(1,()-> {
            hit(c,arrowSource(h,shooter),4);
            hit(c,arrowSource(h,other),4);
            hp(h,c,960);
        });
        h.runAfterDelay(2,()-> {hit(c,arrowSource(h,other),4);hp(h,c,956);h.succeed();});
    }

    private static DamageSource arrowSource(GameTestHelper h, net.minecraft.server.level.ServerPlayer shooter) {
        var level=h.getLevel();
        var arrow=new Arrow(level,0,0,0,new ItemStack(Items.ARROW),null);
        arrow.setOwner(shooter);
        return level.damageSources().arrow(arrow,shooter);
    }

    @GameTest(template="combat",batch="immune_players")
    public static void playersHaveSeparateWindowsAndExactExpiry(GameTestHelper h) {
        var c=core(h);
        h.assertTrue(c.editCore(TestActors.creative(h.getLevel()),"immuneSplit",0,""),"Unified setup");
        var l=h.getLevel();
        var a=TestActors.creative(l);
        var b=TestActors.creative(l);
        h.assertTrue(!c.hitImmunity().global() && c.hitImmunity().ticks()==0,"Unexpected default");
        h.assertTrue(c.editCore(a,"immuneTime",.15,""),"Could not set duration");
        var first=l.damageSources().playerAttack(a);
        hit(c,first,10);
        hit(c,l.damageSources().playerAttack(b),10);
        hp(h,c,980);
        h.runAfterDelay(1,()-> {
            var arrow=new Arrow(l,0,0,0,new ItemStack(Items.ARROW),null);
            arrow.setOwner(a);
            hit(c,l.damageSources().arrow(arrow,a),40);
            hp(h,c,980);
        });
        h.runAfterDelay(2,()-> {hit(c,first,50);hp(h,c,980);});
        h.runAfterDelay(3,()-> {hit(c,first,10);hp(h,c,980);});
        h.runAfterDelay(4,()-> {hit(c,first,10);hp(h,c,970);h.succeed();});
    }

    @GameTest(template="combat",batch="immune_hybrid")
    public static void globalAcrossHybridBodyAndReceivers(GameTestHelper h) {
        var c=core(h);
        h.assertTrue(c.editCore(TestActors.creative(h.getLevel()),"immuneSplit",0,""),"Unified setup");
        for(var m:c.modules().all()) m.edit("hitboxDamageMode",1,"");
        var a=TestActors.creative(h.getLevel());
        var b=TestActors.creative(h.getLevel());
        h.assertTrue(c.editCore(a,"immuneTime",.1,"") && c.editCore(a,"immuneGlobal",1,""),"Global setup");
        h.assertTrue(c.damageAt(c.getBlockPos(),10,a),"Body rejected");
        var shot=new Arrow(h.getLevel(),0,0,0,new ItemStack(Items.ARROW),null);
        shot.setOwner(b);
        hit(c,h.getLevel().damageSources().arrow(shot,b),20);
        hp(h,c,970);
        h.runAfterDelay(1,()-> {
            h.assertTrue(!c.damageFromHit(null,50,b,h.getLevel().damageSources().explosion(null,b),null),"Explosion bypassed global");
            hp(h,c,970);
        });
        h.runAfterDelay(2,()-> {
            hit(c,h.getLevel().damageSources().playerAttack(b),10);
            hp(h,c,970);
        });
        h.runAfterDelay(3,()-> {
            hit(c,h.getLevel().damageSources().playerAttack(b),10);
            hp(h,c,960);
        });
        h.runAfterDelay(4,()-> {
            h.assertTrue(!c.damageAt(c.getBlockPos(),10,a),"Body bypassed receiver protection");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="immune_config")
    public static void loadSettingsWithoutLiveTimers(GameTestHelper h) {
        var c=core(h);
        h.assertTrue(c.editCore(TestActors.creative(h.getLevel()),"immuneSplit",0,""),"Unified setup");
        var l=h.getLevel();
        var a=TestActors.creative(l);
        var guest=TestActors.creative(l);
        guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        h.assertTrue(!c.editCore(guest,"immuneTime",2,""),"Unauthorized edit");
        for(double bad:new double[]{-1,10.01,Double.NaN,Double.POSITIVE_INFINITY})
            h.assertTrue(!c.editCore(a,"immuneTime",bad,""),"Invalid duration");
        h.assertTrue(!c.editCore(a,"immuneGlobal",1,""),"Disabled scope edit");
        h.assertTrue(c.editCore(a,"immuneTime",10,"") && c.editCore(a,"immuneGlobal",1,""),"Edit failed");
        h.assertTrue(c.damage(1) && c.damage(1),"Same tick hits rejected");
        var tag=c.saveWithoutMetadata(l.registryAccess());
        var copy=new HeartBlockEntity(c.getBlockPos(),c.getBlockState());
        copy.loadWithComponents(tag,l.registryAccess());
        h.assertTrue(copy.hitImmunity().ticks()==200 && copy.hitImmunity().global(),"Save round trip failed");
        tag.remove("HitImmunityTicks");
        tag.remove("HitImmunityGlobal");
        copy.loadWithComponents(tag,l.registryAccess());
        h.assertTrue(copy.hitImmunity().ticks()==0 && !copy.hitImmunity().global(),"Old save inherited live settings");
        h.assertTrue(!c.editCore(guest,"immuneSplit",1,""),"Unauthorized timer change");
        h.runAfterDelay(1,()-> {
            h.assertTrue(c.editCore(a,"immuneTime",10,"") && !c.damage(1),"Repeated request reset timer");
            h.assertTrue(c.editCore(a,"immuneTime",0,"") && c.damage(1) && c.damage(1),"Off still filtered hits");
            h.succeed();
        });
    }
}
