package dev.sablelife.testing;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.spell.wrapped_caster.PlayerCaster;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.spell.effect.*;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.ownership.LoadedCoreIndex;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_ars_tests")
@PrefixGameTestTemplate(false)
public class ArsDamageGameTests {
    static final float HEALTH=1000;
    record Fixture(HeartBlockEntity core,ServerPlayer owner){}
    private static Fixture fixture(GameTestHelper h, int receivers, boolean hybrid, boolean elevated) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 32, 4));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ()));
        for(int dx=-1;dx<=2;dx++)level.setBlockAndUpdate(pos.offset(dx,-1,0),Blocks.BEDROCK.defaultBlockState());
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        h.assertTrue(core != null && core.configure(HEALTH, 60), "Could not configure Ars test core");
        for (int i = 0; i < receivers; i++) {
            var module = core.modules().add("entity_hitbox");
            module.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
            module.edit("hitboxDamageMode", hybrid ? 1 : 0, "");
            if(elevated){module.edit("hitboxHeight",3,"");module.edit("hitboxWidth",3,"");}
            module.edit("hitboxOffsetY", elevated ? 4 : 0, "");
            module.edit("hitboxOffsetZ", elevated ? 0 : .25, "");
        }
        var owner = TestActors.creative(level);
        core.tryActivate(owner);
        core.relations().targetDamagePriority(true);
        h.assertTrue(core.operational(), "Core did not activate in Ars test");
        LoadedCoreIndex.observe(core);

        return new Fixture(core,owner);
    }


    enum Target {
        BODY, SINGLE, OVERLAP, HYBRID_BODY, HYBRID_BOX, BOX_ONLY_BODY;
        boolean aimAtBox() { return this == SINGLE || this == OVERLAP || this == HYBRID_BOX; }
    }

    @GameTestGenerator public static List<TestFunction> cases() {
        var cases = new ArrayList<TestFunction>();
        for (var target : Target.values()) for (boolean touch : List.of(false,true)) {
            String name = "ars_" + target.name().toLowerCase(java.util.Locale.ROOT) + (touch ? "_touch" : "_projectile");
            cases.add(new TestFunction(name,name,"sablelife_ars_tests:combat",80,0,true,
                    helper -> run(helper,target,touch)));
        }
        return cases;
    }

    private static void run(GameTestHelper helper, Target target, boolean touch) {
        int count = target == Target.BODY ? 0 : target == Target.SINGLE ? 1 : 2;
        boolean hybrid = target == Target.HYBRID_BODY || target == Target.HYBRID_BOX;
        var f = fixture(helper,count,hybrid,target != Target.HYBRID_BODY);
        var core = f.core();
        var level = helper.getLevel();
        var caster = TestActors.creative(level);
        for (int tick : new int[]{0,1,9,10,11,20}) helper.runAfterDelay(4 + tick, () -> {
            var boxes = core.modules().damageBoxes;
            boxes.tick(core);
            helper.assertTrue(boxes.entities().size() == count,"Receiver count changed");
            var center = target.aimAtBox() ? boxes.entities().getFirst().getBoundingBox().getCenter()
                    : SableBodyProbe.toWorld(level,core.getBlockPos().getCenter());
            caster.setPos(center.add(0,-caster.getEyeHeight(),-3));
            caster.setYRot(0);
            caster.setXRot(0);
            caster.setOldPosAndRot();
            var spell = new Spell(touch ? MethodTouch.INSTANCE : MethodProjectile.INSTANCE,EffectHarm.INSTANCE);
            var resolver = new SpellResolver(new SpellContext(level,spell,caster,new PlayerCaster(caster))).withSilent(true);
            if (touch) {
                resolver.onResolveEffect(level, target.aimAtBox() ? new EntityHitResult(boxes.entities().getFirst())
                        : new BlockHitResult(core.getBlockPos().getCenter(),Direction.NORTH,core.getBlockPos(),false));
            } else {
                var shot = new EntityProjectileSpell(level,resolver);
                shot.setPos(center.add(0,0,-3));
                shot.setDeltaMovement(0,0,1.5);
                level.addFreshEntity(shot);
                try {
                    for (int i=0; i<5 && !shot.isRemoved(); i++) shot.tick();
                    helper.assertTrue(shot.isRemoved(),"Projectile missed at tick " + tick);
                } finally {
                    shot.discard();
                }
            }
            boxes.flush(core);
            float expected = target == Target.BOX_ONLY_BODY ? 0 : 5 * (1 + tick / 10);
            helper.assertTrue(HEALTH - core.health().current() == expected,"Unexpected HP at tick " + tick
                    + " lost " + (HEALTH - core.health().current()) + " expected " + expected);
        });
        helper.runAfterDelay(26,() -> {
            core.resetForCreative(f.owner());
            helper.succeed();
        });
    }
    enum Glyph {
        CRUSH_WET(EffectCrush.INSTANCE), CRUSH_WET_AMP(EffectCrush.INSTANCE), COLD_WET(EffectColdSnap.INSTANCE),
        DOUBLE_WITHER(EffectWither.INSTANCE,EffectWither.INSTANCE),
        CUT_AMP(EffectCut.INSTANCE), CRUSH_AMP(EffectCrush.INSTANCE), EMPTY_ROCKET(EffectFirework.INSTANCE),
        WIND_AIR(EffectWindshear.INSTANCE), HEAL(EffectHeal.INSTANCE),
        CUT(EffectCut.INSTANCE), CRUSH(EffectCrush.INSTANCE), WIND(EffectWindshear.INSTANCE),
        COLD(EffectColdSnap.INSTANCE), FLARE(EffectFlare.INSTANCE),
        ICE_COMBO(EffectFreeze.INSTANCE, EffectColdSnap.INSTANCE),
        FIRE_COMBO(EffectIgnite.INSTANCE, EffectFlare.INSTANCE),
        WITHER(EffectWither.INSTANCE), BOLT(EffectLightning.INSTANCE), FANGS(EffectFangs.INSTANCE),
        ROCKET(EffectFirework.INSTANCE), BLAST(EffectExplosion.INSTANCE);
        final AbstractEffect[] effects;
        Glyph(AbstractEffect... effects) { this.effects = effects; }
    }

    @GameTestGenerator public static List<TestFunction> glyphs() {
        var cases = new ArrayList<TestFunction>();
        for (var target : Target.values()) for (var glyph : Glyph.values()) {
            String name = "ars_" + glyph + "_" + target;
            cases.add(new TestFunction(name,name.toLowerCase(java.util.Locale.ROOT),"sablelife_ars_tests:combat",120,0,true,
                    helper -> cast(helper,target,glyph)));
        }
        return cases;
    }

    private static void cast(GameTestHelper helper, Target target, Glyph glyph) {
        int count = target == Target.BODY ? 0 : target == Target.SINGLE ? 1 : 2;
        boolean hybrid = target == Target.HYBRID_BODY || target == Target.HYBRID_BOX;
        var f = fixture(helper,count,hybrid,target != Target.HYBRID_BODY);
        var core = f.core();
        var level = helper.getLevel();
        var caster = TestActors.creative(level);
        if (glyph == Glyph.WIND_AIR) {
            var pos = helper.absolutePos(new BlockPos(4,31,4));
            for (int x=-1;x<=2;x++) level.setBlockAndUpdate(pos.offset(x,0,0),Blocks.AIR.defaultBlockState());
        }
        if (glyph == Glyph.FANGS) {
            var floor = helper.absolutePos(new BlockPos(4,31,4));
            if (target.aimAtBox()) floor = floor.above(3);
            for(int z=-5;z<8;z++) level.setBlockAndUpdate(floor.offset(0,0,z),Blocks.BEDROCK.defaultBlockState());
        }
        helper.runAfterDelay(4, () -> {
            var boxes = core.modules().damageBoxes;
            boxes.tick(core);
            var center = target.aimAtBox() ? boxes.entities().getFirst().getBoundingBox().getCenter()
                    : SableBodyProbe.toWorld(level,core.getBlockPos().getCenter());
            caster.setPos(center.add(0,-caster.getEyeHeight(),-3));
            caster.setYRot(0);
            caster.setXRot(0);
            caster.setOldPosAndRot();
            if (glyph == Glyph.CRUSH_WET || glyph == Glyph.CRUSH_WET_AMP || glyph == Glyph.COLD_WET) {
                var pos = BlockPos.containing(center);
                for (int dy=-2;dy<=2;dy++) {
                    var cell = pos.above(dy);
                    if (level.isEmptyBlock(cell)) level.setBlockAndUpdate(cell,Blocks.WATER.defaultBlockState());
                }
            }
            var spell = new Spell(MethodTouch.INSTANCE,glyph.effects[0]);
            for (int i=1;i<glyph.effects.length;i++) spell = spell.add(glyph.effects[i]);
            if (glyph == Glyph.ROCKET || glyph == Glyph.CUT_AMP || glyph == Glyph.CRUSH_AMP
                    || glyph == Glyph.CRUSH_WET_AMP) spell = spell.add(com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify.INSTANCE);
            var resolver = new SpellResolver(new SpellContext(level,spell,caster,new PlayerCaster(caster))).withSilent(true);
            if (glyph == Glyph.FANGS) caster.setPos(center.add(0,-.4,-3));
            resolver.onResolveEffect(level, target.aimAtBox() ? new EntityHitResult(boxes.entities().getFirst())
                    : new BlockHitResult(core.getBlockPos().getCenter(),Direction.NORTH,core.getBlockPos(),false));
            if (glyph == Glyph.ROCKET && !target.aimAtBox()) {
                // Hold the real star rocket near the body until it explodes.
                for (var rocket : level.getEntitiesOfClass(net.minecraft.world.entity.projectile.FireworkRocketEntity.class,
                        net.minecraft.world.phys.AABB.ofSize(center,6,6,6))) {
                    rocket.setPos(center.add(0,0,-1.5));
                    rocket.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    var data = rocket.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    data.putInt("LifeTime",0);
                    rocket.load(data);
                }
            }
            boxes.flush(core);
        });
        // Sample settled HP, not the number of hurt callbacks from overlapping boxes.
        var pulses = new java.util.LinkedHashMap<Integer,Float>();
        float[] previous = {HEALTH};
        for (int t=5;t<=64;t++) {
            int tick=t;
            helper.runAfterDelay(tick,() -> {
                float hp = core.health().current();
                if (hp != previous[0]) pulses.put(tick, previous[0]-hp);
                previous[0] = hp;
            });
        }
        helper.runAfterDelay(65,() -> {
            float loss = HEALTH-core.health().current();
            core.resetForCreative(f.owner());
            boolean blocked = target == Target.BOX_ONLY_BODY;
            boolean ok = switch (glyph) {
                case CUT -> loss == (blocked ? 0 : 1);
                case CUT_AMP -> loss == (blocked ? 0 : 2);
                case CRUSH -> loss == (blocked ? 0 : 3);
                case CRUSH_AMP -> loss == (blocked ? 0 : 4);
                // Ars 5.10.6 triples the base damage underwater, then adds Amplify.
                case CRUSH_WET -> loss == (blocked ? 0 : 9);
                case CRUSH_WET_AMP -> loss == (blocked ? 0 : 10);
                case COLD, FLARE, HEAL, EMPTY_ROCKET -> loss == 0;
                case FIRE_COMBO -> loss == (blocked ? 0 : 7);
                case WIND -> loss == (target.aimAtBox() ? 7 : 0);
                case WIND_AIR -> loss == (blocked ? 0 : 16);
                case WITHER, DOUBLE_WITHER -> blocked ? loss == 0 : pulses.equals(java.util.Map.of(5,1f,45,1f));
                case FANGS -> loss == (blocked ? 0 : 6);
                case COLD_WET, ICE_COMBO -> blocked ? loss == 0 : pulses.getOrDefault(5,0f) == 6
                        && pulses.entrySet().stream().allMatch(e -> e.getKey()==5 || e.getValue()==2 || e.getValue()==3);
                case BOLT -> !pulses.isEmpty() && pulses.values().stream().allMatch(v -> v==5)
                        && separated(pulses.keySet(),10);
                case ROCKET -> pulses.size()==1 && (target.aimAtBox() ? loss==7 : loss>0 && loss<7);
                case BLAST -> loss == (blocked ? 0 : target.aimAtBox() ? 6 : 11.5f);
            };
            helper.assertTrue(ok, glyph+" "+target+" HP losses "+pulses);
            helper.succeed();
        });
    }

    private static boolean separated(java.util.Set<Integer> ticks, int gap) {
        int last = -gap;
        for (int tick : ticks) {
            if (tick-last < gap) return false;
            last = tick;
        }
        return true;
    }
}
