package dev.sablelife.testing;

import java.util.*;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.sablelife.ownership.LoadedCoreIndex;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("sablelife_priority_tests") @PrefixGameTestTemplate(false)
public final class TargetPriorityGameTests {
    private static HeartBlockEntity core(GameTestHelper h,int offset){var l=h.getLevel();var p=h.absolutePos(new BlockPos(4+offset,40,4));l.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());l.setBlockAndUpdate(p.east(),Blocks.IRON_BLOCK.defaultBlockState());var body=SubLevelAssemblyHelper.assembleBlocks(l,p,List.of(p,p.east()),new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY(),p.getZ()));var c=(HeartBlockEntity)l.getBlockEntity(body.getPlot().getCenterBlock());LoadedCoreIndex.observe(c);return c;}
    private static net.neoforged.neoforge.common.util.FakePlayer player(GameTestHelper h,Vec3 position){var p=TestActors.creative(h.getLevel());p.setGameMode(GameType.SURVIVAL);p.setNoGravity(true);h.getLevel().addNewPlayer(p);p.setPos(position);return p;}
    @GameTest(template="combat",batch="priority_aim")
    public static void AllPrefersPlayersAndFallsBackAfterExclusionAndTypeFiltering(GameTestHelper h){var c=core(h,0);var m=c.modules().add("gun");m.anchors(List.of(ModuleAnchor.create(c,c.getBlockPos(),Direction.NORTH)));m.edit("shotAim",1,"");m.edit("lineOfSight",0,"");m.edit("target",2,"");m.edit("targetRange",8,"");var start=ModuleCombat.nozzle(c,m);var cow=EntityType.COW.create(h.getLevel());cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(start.add(2,0,0));h.getLevel().addFreshEntity(cow);var p=player(h,start.add(0,0,5));
        h.assertTrue(ProjectileAim.directions(c,m,start).getFirst().x>.8,"Default nearest changed");c.relations().priority(1);h.assertTrue(ProjectileAim.directions(c,m,start).getFirst().z>.8,"Player priority ignored by projectile aiming");m.edit("targetMultiple",1,"");var many=ProjectileAim.directions(c,m,start);h.assertTrue(many.getFirst().z>.8&&many.stream().anyMatch(direction->direction.x>.8),"Multiple mode dropped lower priority target or order: "+many);m.edit("targetMultiple",0,"");c.relations().exclude(p.getGameProfile().getName());h.assertTrue(ProjectileAim.directions(c,m,start).getFirst().x>.8,"Priority bypassed player exclusion");c.relations().remove(p.getGameProfile().getName());m.edit("target",1,"");h.assertTrue(ProjectileAim.directions(c,m,start).getFirst().x>.8,"Priority added a player outside configured target type");p.discard();cow.discard();h.succeed();}
    @GameTest(template="combat",batch="priority_facing")
    public static void LifePriorityRespectsFactionsAndMobPriorityRespectsDistance(GameTestHelper h){var c=core(h,0);var life=core(h,8);life.tryActivate(TestActors.creative(h.getLevel()));LoadedCoreIndex.observe(life);var pivot=SableBodyProbe.toWorld(h.getLevel(),c.getBlockPos().getCenter()).add(0,1,0);var cow=EntityType.COW.create(h.getLevel());cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(pivot.add(2,0,0));h.getLevel().addFreshEntity(cow);var p=player(h,pivot.add(0,0,4));var facing=c.modules().add("auto_facing");facing.edit("target",2,"");facing.edit("facingRange",16,"");c.relations().priority(2);h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(),c,facing,pivot).getUUID().equals(life.creatureId()),"Life priority not applied to auto facing");var owner=TestActors.creative(h.getLevel());var faction=FactionRegistry.get(h.getLevel().getServer()).create(owner,"P"+UUID.randomUUID().toString().substring(0,8));c.relations().faction(faction);life.relations().faction(faction);h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(),c,facing,pivot).getUUID().equals(cow.getUUID()),"Preferred ally bypassed faction filtering");c.relations().priority(1);h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(),c,facing,pivot).getUUID().equals(p.getUUID()),"Player priority missing");c.relations().priority(3);h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(),c,facing,pivot).getUUID().equals(cow.getUUID()),"Mob priority missing");p.discard();cow.discard();h.succeed();}
    @GameTest(template="combat",batch="priority_cache")
    public static void SummonCacheAppliesPriorityOnlyWhenReselectingAndFallsBack(GameTestHelper h){var c=core(h,0);var origin=SableBodyProbe.toWorld(h.getLevel(),c.getBlockPos().getCenter()).add(0,2,0);var cow=EntityType.COW.create(h.getLevel());cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(origin.add(2,0,0));h.getLevel().addFreshEntity(cow);var p=player(h,origin.add(0,0,5));var cache=new SummonTargetCache();c.relations().priority(1);cache.prepare(h.getLevel(),c.creatureId(),2,List.of(origin),16,0);h.assertTrue(cache.select(null,origin,16,true).equals(p.getUUID()),"Formation cache ignored priority");h.assertTrue(cache.select(cow.getUUID(),origin,16,false).equals(cow.getUUID()),"Priority broke target lock");c.relations().exclude(p.getGameProfile().getName());cache.prepare(h.getLevel(),c.creatureId(),2,List.of(origin),16,1);h.assertTrue(cache.select(null,origin,16,true).equals(cow.getUUID()),"Cached excluded player stayed preferred");p.discard();cow.discard();h.succeed();}
    @GameTest(template = "combat", batch = "priority_layers")
    public static void CoreTiersAndIndependentWeaponSort(GameTestHelper h) {
        var core = core(h, 0);
        var gun = core.modules().add("gun");
        gun.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.NORTH)));
        gun.edit("shotAim", 1, "");
        gun.edit("lineOfSight", 0, "");
        gun.edit("target", 2, "");
        gun.edit("targetRange", 10, "");
        var center = ModuleCombat.nozzle(core, gun);
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(center.add(3, 0, 0));
        h.getLevel().addFreshEntity(cow);
        var player = player(h, center.add(0, 0, 6));
        try {
            core.relations().targetSort(8);
            var random = ModuleTargets.comparator(core, entity -> entity.distanceToSqr(center));
            int first = random.compare(cow, player);
            h.assertTrue(first != 0 && random.compare(player, cow) == -first
                    && ModuleTargets.comparator(core, entity -> entity.distanceToSqr(center)).compare(cow, player) == first,
                    "Inconsistent random ordering");
            core.relations().priority(1);
            // Each search captures its type preference when the comparator is created.
            h.assertTrue(ModuleTargets.comparator(core, entity -> entity.distanceToSqr(center)).compare(player, cow) < 0,
                    "Random ignored type priority");
            core.relations().targetSort(3);
            core.relations().priority(1);
            h.assertTrue(ProjectileAim.directions(core, gun, center).getFirst().z > .8, "Type must precede HP");
            core.relations().prioritizeMob("minecraft:cow");
            h.assertTrue(ProjectileAim.directions(core, gun, center).getFirst().x > .8, "List must precede type");
            gun.edit(ModuleFields.SENSOR_PRIORITY, 2, "");
            h.assertTrue(ProjectileAim.directions(core, gun, center).getFirst().z > .8, "Explicit sort must override list");
            gun.edit(ModuleFields.SENSOR_PRIORITY, 0, "");
            core.relations().priority(0);
            core.relations().removePriorityMob("minecraft:cow");
            core.relations().targetSort(6);
            h.assertTrue(ProjectileAim.directions(core, gun, center).getFirst().z > .8, "Weapon ignored core sort");
        } finally {
            cow.discard();
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "priority_module_settings")
    public static void IndependentSortRoundTripsForEveryTargetingModule(GameTestHelper h) {
        for (String type : List.of("sensor", "move_set", "auto_facing", "navigation", "relative_follow",
                "target_state_sensor", "linear_movement", "altitude_control", "mob_model", "sensor_mine",
                "arrow", "gun", "slash", "laser", "homing", "mortar", "ground_strike", "quake", "grab",
                "sphere_blast", "pull", "freeze", "pulse", "summoned_weapon")) {
            var m = new VirtualModule(type);
            String key = ModuleFields.SENSOR_PRIORITY;
            h.assertTrue(ModuleFields.forType(type).stream().filter(f -> key.equals(f.key())).count() == 1, type);
            h.assertTrue(m.value(key) == 0 && m.edit(key, 7, "") && VirtualModule.load(m.save()).value(key) == 7, type);
            var old = m.save();
            old.getCompound("Settings").remove(key);
            h.assertTrue(VirtualModule.load(old).value(key) == 0, "Legacy " + type);
            h.assertTrue(m.edit(key, 8, "") == type.equals("sensor") && !m.edit(key, 9, ""), "Random scope " + type);
            if (ModuleFields.find(type, "facingSource") != null) {
                m.edit("facingSource", 1, "");
                h.assertTrue(!ModuleFields.selfTargeting(m), "Shared source exposed local priority " + type);
            }
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="priority_save")
    public static void SettingsPersistCopyAndValidatePermissionsAndLegacyDefaults(GameTestHelper h){var c=core(h,0);var p=TestActors.creative(h.getLevel());p.setPos(SableBodyProbe.toWorld(h.getLevel(),c.getBlockPos().getCenter()));var menu=new HeartSettingsMenu(1,p.getInventory(),c);h.assertTrue(c.relations().priority()==0,"Legacy/default priority changed");h.assertTrue(menu.action(p,"targetPriority",2,"")&&menu.snapshot().getInt("targetPriority")==2,"Core settings did not sync priority");var saved=c.copyConfiguration();h.assertTrue(saved.getCompound("Relations").getInt("TargetPriority")==2,"Clipboard lost priority");var restored=new CoreRelations();restored.load(c.relations().save());h.assertTrue(restored.priority()==2,"Priority lost on reload");restored.load(new net.minecraft.nbt.CompoundTag());h.assertTrue(restored.priority()==0,"Old core did not default to nearest");h.assertTrue(!menu.action(p,"targetPriority",4,"")&&!menu.action(p,"targetPriority",1.5,""),"Invalid priority accepted");p.setGameMode(GameType.SURVIVAL);h.assertTrue(!menu.action(p,"targetPriority",1,"")&&c.relations().priority()==2,"Survival changed life-core priority");h.succeed();}

    @GameTest(template = "combat", batch = "damage_priority_settings")
    public static void DamagePrioritySettingsStayOptionalAndUseCorePermissions(GameTestHelper h) {
        var core = core(h, 0);
        var level = h.getLevel();
        var editor = TestActors.creative(level);
        editor.setPos(ModuleArena.corePosition(core));
        var menu = new HeartSettingsMenu(1, editor.getInventory(), core);
        var request = new ModuleNetworking.Action(1, 0, new UUID(0, 0), "core", "targetSort", 7, "");
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, request);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(menu.snapshot().getInt("targetSort") == 1 && decoded.equals(request)
                    && menu.action(editor, decoded.key(), decoded.value(), decoded.text())
                    && menu.snapshot().getInt("targetSort") == 7, "Core sort packet");
        } finally { buffer.release(); }
        for (double invalid : new double[]{0, 9, 1.5, Double.NaN, Double.POSITIVE_INFINITY})
            h.assertTrue(!menu.action(editor, "targetSort", invalid, ""), "Invalid core sort");
        h.assertTrue(menu.action(editor, "targetSort", 8, "") && menu.snapshot().getInt("targetSort") == 8, "Random sort rejected");
        String interval = CoreRelations.RANDOM_TICKS;
        h.assertTrue(menu.snapshot().getInt(interval) == 100, "Legacy random interval");
        for (double bad : new double[]{0, 12001, .7, Double.NaN, Double.POSITIVE_INFINITY})
            h.assertTrue(!menu.action(editor, interval, bad, ""), "Invalid random interval");
        for (int valid : new int[]{1,12000,3})
            h.assertTrue(menu.action(editor,interval,valid,"") && menu.snapshot().getInt(interval)==valid,"Interval sync");
        var restoredSort = new CoreRelations();
        restoredSort.load(core.relations().save());
        h.assertTrue(restoredSort.randomTicks() == 3 && restoredSort.targetSort() == 8 && menu.action(editor, "targetSort", 7, ""), "Random sort reload");
        h.assertTrue(!menu.snapshot().getBoolean("targetDamagePriority")
                && menu.snapshot().getInt("targetDamageDuration") == 3 && menu.snapshot().getInt("targetDamageCooldown") == 3,
                "Damage priority changed old defaults");
        h.assertTrue(menu.action(editor, "targetDamagePriority", 1, "")
                && menu.action(editor, "targetDamageDuration", 6, "") && menu.action(editor, "targetDamageCooldown", 9, ""),
                "The core settings menu rejected valid edits");
        for (double invalid : new double[]{0, .5, 31, Double.NaN, Double.POSITIVE_INFINITY}) {
            h.assertTrue(!menu.action(editor, "targetDamageDuration", invalid, "")
                    && !menu.action(editor, "targetDamageCooldown", invalid, ""), "Invalid duration accepted: " + invalid);
        }
        var loaded = new HeartBlockEntity(core.getBlockPos(), core.getBlockState());
        loaded.loadWithComponents(core.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(loaded.relations().targetSort() == 7 && loaded.relations().targetDamagePriority() && loaded.relations().targetDamageDuration() == 6
                && loaded.relations().targetDamageCooldown() == 9 && !loaded.damagePriorityActive(level.getGameTime()),
                "Core reload lost settings or restored live combat state");
        var copied = new CoreRelations();
        copied.load(core.copyConfiguration().getCompound("Relations"));
        h.assertTrue(copied.targetSort() == 7 && copied.targetDamagePriority() && copied.targetDamageDuration() == 6 && copied.targetDamageCooldown() == 9,
                "Core configuration copy omitted damage priority");
        editor.setGameMode(GameType.SURVIVAL);
        copied.load(new net.minecraft.nbt.CompoundTag());
        h.assertTrue(copied.randomTicks() == 100 && !menu.action(editor, interval, 5, "") && copied.targetSort() == 1 && !menu.action(editor, "targetSort", 2, ""), "Legacy sort or permission");
        h.assertTrue(!menu.action(editor, "targetDamagePriority", 0, "")
                && !menu.action(editor, "targetDamageCooldown", 8, "") && core.relations().targetDamagePriority(),
                "An unauthorized player edited an ordinary life core");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "damage_priority_cooldown", timeoutTicks = 85)
    public static void AHighDamageMobCanBreakALockAndCooldownReturnsToThePlayer(GameTestHelper h) {
        var core = core(h, 0);
        var level = h.getLevel();
        var editor = TestActors.creative(level);
        core.configure(1000, 60);
        core.relations().priority(1);
        core.relations().targetDamagePriority(true);
        core.relations().targetDamageDuration(1);
        core.relations().targetDamageCooldown(2);
        var alignment = core.modules().add("navigation");
        var mark = ModuleAnchor.create(core, core.getBlockPos(), Direction.NORTH);
        alignment.anchors(List.of(mark));
        alignment.edit("target", 2, "");
        alignment.edit("targetLock", 0, "");
        alignment.edit("lineOfSight", 0, "");
        alignment.edit("radius", 16, "");
        var hover = core.modules().add("hover_anchor");
        hover.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
        core.tryActivate(editor);
        var center = mark.world(core, false);
        var nearbyPlayer = player(h, center.add(0, 0, 5));
        var attacker = EntityType.COW.create(level);
        attacker.setCustomName(net.minecraft.network.chat.Component.literal("Sustained attacker"));
        attacker.setNoAi(true);
        attacker.setNoGravity(true);
        attacker.setPos(center.add(0, 0, -6));
        level.addFreshEntity(attacker);
        var events = core.modules().events();
        var navigation = events.navigation();
        Runnable expectPlayer = () -> h.assertTrue(navigation.name(alignment.id()).equals(nearbyPlayer.getName().getString()),
                "Expected player lock, got " + navigation.name(alignment.id()));
        Runnable expectMob = () -> h.assertTrue(navigation.name(alignment.id()).equals(attacker.getName().getString()),
                "Expected high damage mob lock, got " + navigation.name(alignment.id()));
        events.tick(core);
        expectPlayer.run();
        var projectile = EntityType.ARROW.create(level);
        projectile.setOwner(attacker);
        long start = level.getGameTime();
        h.assertTrue(core.damageAt(core.getBlockPos(), 4, projectile, true), "Projectile damage did not settle");
        h.assertTrue(core.targetDamageScore(attacker.getUUID(), start) == 4
                && core.targetDamageScore(projectile.getUUID(), start) == 0, "Projectile damage was not attributed to its shooter");
        core.relations().targetSort(2);
        var listed = EntityType.PIG.create(level);
        listed.setHealth(10);
        core.relations().prioritizeMob("minecraft:pig");
        var ranked = List.<net.minecraft.world.entity.LivingEntity>of(nearbyPlayer, listed, attacker);
        var inherited = ModuleTargets.comparator(core, alignment, e -> 0);
        h.assertTrue(ranked.stream().sorted(inherited).toList().equals(List.of(attacker, listed, nearbyPlayer)),
                "Damage should precede the priority list, which should precede type");
        var independent = new VirtualModule("auto_facing");
        independent.edit(ModuleFields.SENSOR_PRIORITY, 2, "");
        h.assertTrue(ranked.stream().min(ModuleTargets.comparator(core, independent, e -> 0)).orElseThrow() == nearbyPlayer,
                "Independent HP order should override damage and list preferences");
        core.relations().removePriorityMob("minecraft:pig");
        h.runAfterDelay(7, expectMob);
        h.runAfterDelay(15, () -> h.assertTrue(core.damageAt(core.getBlockPos(), 3, attacker), "Second hit did not settle"));
        h.runAfterDelay(27, () -> {
            expectPlayer.run();
            h.assertTrue(core.damagePriorityCooldown(level.getGameTime()) == start + 60,
                    "More hits extended or shortened the first reaction cycle");
            h.assertTrue(core.damageAt(core.getBlockPos(), 8, attacker) && core.targetDamageScore(attacker.getUUID(), level.getGameTime()) == 0,
                    "An attack bypassed cooldown");
        });
        h.runAfterDelay(45, expectPlayer);
        h.runAfterDelay(63, () -> {
            expectPlayer.run();
            h.assertTrue(core.damageAt(core.getBlockPos(), 4, attacker) && core.damagePriorityActive(level.getGameTime()),
                    "A new hit did not reopen damage priority after cooldown");
        });
        h.runAfterDelay(71, () -> {
            try {
                expectMob.run();
                h.succeed();
            } finally {
                nearbyPlayer.discard();
                attacker.discard();
            }
        });
    }
}
