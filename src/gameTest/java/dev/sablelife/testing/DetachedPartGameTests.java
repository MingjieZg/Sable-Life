package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.compat.photomancy.SpawnTemplateBridge;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.ModuleLoot;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.DetachedLimbCleanup;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;

import static dev.sablelife.testing.PartBreakGameTests.*;

@GameTestHolder("sablelife_hitbox_tests")
@PrefixGameTestTemplate(false)
public final class DetachedPartGameTests {
    private static final String MODE="limbCleanupMode", RELEASE="partBreakRelease";

    private static ServerSubLevel split(GameTestHelper h,BlockPos pos) {
        return SubLevelAssemblyHelper.assembleBlocks(h.getLevel(),pos,List.of(pos),
                new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX(),pos.getY(),pos.getZ()));
    }

    @GameTest(template="combat",batch="detach_settings")
    public static void SettingsAndPartBreakEditsAreValidated(GameTestHelper h) {
        for (boolean survival : new boolean[]{false,true}) {
            var core=fixture(h,survival);
            var author=TestActors.creative(h.getLevel());
            author.setPos(SableBodyProbe.toWorld(h.getLevel(),core.getBlockPos().getCenter()));
            var settings=new HeartSettingsMenu(1,author.getInventory(),core,6);
            for(double invalid : new double[]{-1,0.5,3,Double.NaN,Double.POSITIVE_INFINITY})
                h.assertTrue(!settings.action(author,MODE,invalid,""),"Accepted invalid setting");
            h.assertTrue(settings.action(author,MODE,2,"")!=survival,"Wrong permission for global mode");
            var cut=core.modules().add("part_break");
            h.assertTrue(cut.value(RELEASE)==0,"New cut opted in to release");
            var menu=new HeartDashboardMenu(2,author.getInventory(),core);
            for(double invalid : new double[]{-1,0.5,2,Double.NaN})
                h.assertTrue(!dashboardAction(menu,author,new ModuleNetworking.Action(2,core.modules().revision(),
                        cut.id(),"edit",RELEASE,invalid,"")),"Accepted invalid switch "+invalid);
            var packet=new ModuleNetworking.Action(2,core.modules().revision(),cut.id(),"edit",RELEASE,1,"");
            h.assertTrue(dashboardAction(menu,author,packet)!=survival && cut.value(RELEASE)==(survival?0:1),
                    "Wrong permission for cut override");
            h.assertTrue(!dashboardAction(menu,author,packet),"Accepted stale or forbidden packet");
            author.setGameMode(GameType.SPECTATOR);
            h.assertTrue(!settings.action(author,MODE,0,"") && !dashboardAction(menu,author,new ModuleNetworking.Action(
                    2,core.modules().revision(),cut.id(),"edit",RELEASE,0,"")),"Spectator changed settings");
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="detach_global",timeoutTicks=180)
    public static void GlobalReleaseRetiresMarksSkipsLootAndSurvivesDeath(GameTestHelper h) {
        var core=fixture(h,false);
        core.configure(100,5);
        core.limbCleanup().edit(MODE,2);
        var pos=core.getBlockPos();
        var attack=core.modules().add("arrow");
        attack.anchors(List.of(mark(core,pos.east(3))));
        var table=core.modules().add("move_set").moveSet();
        table.edit("add",0,"",core.modules());
        var saved=table.save();
        var config=saved.getCompound(0).getCompound("Config");
        config.put("DamageMark",mark(core,pos.east(3)).save());
        config.put("GroundMark",mark(core,pos.east()).save());
        table.load(saved);
        h.assertTrue(table.get(0).config().damageMark()!=null,"Move fixture missing mark");
        var loot=core.modules().add("loot");
        loot.anchors(List.of(mark(core,pos.east(3))));
        activate(h,core);
        var level=h.getLevel();
        var first=split(h,pos.east(3));
        var second=split(h,pos.east(2));
        var a=first.getPlot().getCenterBlock();
        var b=second.getPlot().getCenterBlock();
        var owners=BodyOwnership.get(level);
        h.assertTrue(core.creatureId().equals(owners.owner(a)) && core.creatureId().equals(owners.owner(b)),
                "Transfer lost ownership before confirmation");
        ModuleLoot.tick(core);
        h.runAfterDelay(28,()->{
            h.assertTrue(owners.owner(a)==null && owners.owner(b)==null && !BodyOwnership.protects(level,a)
                    && core.creatureId().equals(owners.owner(pos)),"Ownership or protection not isolated");
            h.assertTrue(dev.sablelife.combat.BodyCombat.findDamageHeart(level,a)==null
                    && !dev.sablelife.combat.BodyCombat.ownsDamageBlock(level,core,a),"Damage still forwarded");
            h.assertTrue(attack.invalidated() && loot.rewardOwner()==null && owners.part(a)==null,"Reward or mark survived");
            var rules=table.get(0).config();
            h.assertTrue(rules.damageMark()==null && rules.groundMark()!=null,"Wrong Move Set mark retired");
            core.limbCleanup().tick(core,level);
            core.damageAt(pos,500);
        });
        h.runAfterDelay(115,()->{
            h.assertTrue(!first.isRemoved() && !second.isRemoved() && level.getBlockState(a).is(Blocks.IRON_BLOCK)
                    && level.getBlockState(b).is(Blocks.IRON_BLOCK) && !owners.hasOwned(core.creatureId()),
                    "Death cleanup affected the released structures or failed to complete");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="detach_local")
    public static void KeepAndReleaseOnlyThisCut(GameTestHelper h) { selective(h,0); }

    @GameTest(template="combat",batch="detach_priority")
    public static void ReleaseOverridesCleanupOnlyForTheCut(GameTestHelper h) { selective(h,1); }

    private static void selective(GameTestHelper h,int mode) {
        var core=fixture(h,false);
        core.limbCleanup().edit(MODE,mode);
        core.limbCleanup().edit("limbCleanupDelay",1);
        var pos=core.getBlockPos();
        var level=h.getLevel();
        level.setBlockAndUpdate(pos.west(),Blocks.IRON_BLOCK.defaultBlockState());
        var cut=core.modules().add("part_break");
        cut.edit("partBreakMode",1,"");
        cut.edit("partBreakThreshold",1,"");
        cut.edit(RELEASE,1,"");
        cut.anchors(List.of(mark(core,pos.east(2))));
        cut.watchedPart(mark(core,pos.east()));
        var tip=core.modules().add("arrow");
        tip.anchors(List.of(mark(core,pos.east(3))));
        activate(h,core);
        core.damageAt(pos.east(),2);
        core.modules().partBreak.tick(core);
        var pending=core.limbCleanup().save();
        h.assertTrue(!pending.getList("CutEdges",10).isEmpty() && level.getBlockState(pos.east(2)).isAir(),
                "No witness for delayed plot transfer");
        h.assertTrue(!core.copyConfiguration().getCompound("DetachedLimbCleanup").contains("CutEdges"),"Cut copied as a setting");
        core.limbCleanup().clear();
        core.limbCleanup().load(pending);
        // Sable splits the arm itself after the cut. A separate plot moves on the same tick.
        var other=split(h,pos.west());
        var owners=BodyOwnership.get(level);
        var b=other.getPlot().getCenterBlock();
        h.assertTrue(core.creatureId().equals(owners.owner(b)),"Missing control ownership");
        h.runAfterDelay(9,()->{
            var transferred=tip.anchors().getFirst();
            var first=transferred.body(core);
            h.assertTrue(first!=null && !first.isRemoved() && tip.invalidated(),"Sable did not split and retire the tip");
            var a=transferred.position(first);
            h.assertTrue(owners.owner(a)==null && core.creatureId().equals(owners.owner(b)),
                    "Cut selected the wrong part or missed the delayed transfer");
            h.runAfterDelay(60,()->{
                h.assertTrue(!first.isRemoved() && level.getBlockState(a).is(Blocks.IRON_BLOCK)
                        && (mode==0 ? core.creatureId().equals(owners.owner(b)) : other.isRemoved()),
                        "Global handling did not apply to the unrelated limb");
                h.succeed();
            });
        });
    }


    @GameTest(template="combat",batch="detach_heavy")
    public static void AHeavierArmCannotReleaseTheCore(GameTestHelper h) {
        var core=fixture(h,false);
        var pos=core.getBlockPos();
        var tip=core.modules().add("arrow");
        tip.anchors(List.of(mark(core,pos.east(3))));
        var cut=core.modules().add("part_break");
        cut.anchors(List.of(mark(core,pos.east())));
        cut.edit(RELEASE,1,"");
        activate(h,core);
        var id=core.creatureId();
        core.modules().partBreak.tick(core);
        h.runAfterDelay(12,()->{
            var owners=BodyOwnership.get(h.getLevel());
            var current=owners.loadedHeart(h.getLevel(),id);
            h.assertTrue(current!=null && id.equals(owners.owner(current.getBlockPos())),"Moved or released the core incorrectly");
            var attack=current.modules().find(tip.id());
            var mark=attack.anchors().getFirst();
            var part=mark.body(current);
            h.assertTrue(part!=null && !part.isRemoved() && attack.invalidated() && owners.owner(mark.position(part))==null,
                    "Larger detached part was not released");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="detach_adjacent")
    public static void ASingleTipBreakCannotReleaseLaterUnrelatedDamage(GameTestHelper h) {
        var core=fixture(h,false);
        core.limbCleanup().edit(MODE,0);
        var p=core.getBlockPos();
        var first=core.modules().add("part_break");
        first.anchors(List.of(mark(core,p.east(3))));
        first.edit(RELEASE,1,"");
        var second=core.modules().add("part_break");
        second.anchors(List.of(mark(core,p.east())));
        var target=core.modules().add("arrow");
        target.anchors(List.of(mark(core,p.east(2))));
        activate(h,core);
        core.modules().partBreak.tick(core);
        var level=h.getLevel();
        h.assertTrue(level.getBlockState(p.east(3)).isAir() && !level.getBlockState(p.east()).isAir(),"Cuts were not sequential");
        h.runAfterDelay(10,()->{
            var marker=target.anchors().getFirst();
            var body=marker.body(core);
            h.assertTrue(level.getBlockState(p.east()).isAir() && body!=null && !body.isRemoved()
                            && core.creatureId().equals(BodyOwnership.get(level).owner(marker.position(body))),
                    "Unrelated second cut consumed an old witness");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="detach_guard")
    public static void IndependentHeartsAndClaimedLootAreExcluded(GameTestHelper h) {
        var core=fixture(h,false);
        core.limbCleanup().edit(MODE,2);
        activate(h,core);
        var level=h.getLevel();
        var pos=core.getBlockPos();
        var owners=BodyOwnership.get(level);
        var claimed=split(h,pos.east(3)).getPlot().getCenterBlock();
        var guarded=split(h,pos.east(2)).getPlot().getCenterBlock();
        var reward=java.util.UUID.randomUUID();
        owners.bindPart(claimed,reward);
        level.setBlockAndUpdate(guarded.above(),dev.sablelife.SableLife.HEART.get().defaultBlockState());
        h.assertTrue(level.getBlockEntity(guarded.above()) instanceof HeartBlockEntity,"Missing independent heart");
        h.runAfterDelay(48,()->{
            h.assertTrue(reward.equals(owners.part(claimed)) && core.creatureId().equals(owners.owner(claimed))
                    && core.creatureId().equals(owners.owner(guarded)),"Released a claimed plot or another core");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="detach_survival")
    public static void ImportedReleaseCannotRunInSurvival(GameTestHelper h) {
        var core=fixture(h,true);
        core.limbCleanup().edit(MODE,2);
        var cut=core.modules().add("part_break");
        cut.edit(RELEASE,1,"");
        cut.anchors(List.of(mark(core,core.getBlockPos().east(2))));
        var tip=core.modules().add("arrow");
        tip.anchors(List.of(mark(core,core.getBlockPos().east(3))));
        activate(h,core);
        core.modules().partBreak.tick(core);
        h.runAfterDelay(42,()->{
            var marker=tip.anchors().getFirst();
            var body=marker.body(core);
            h.assertTrue(body!=null && !body.isRemoved() && core.creatureId().equals(BodyOwnership.get(h.getLevel()).owner(marker.position(body)))
                    && h.getLevel().getBlockState(core.getBlockPos().east(2)).isAir(),"Survival released a limb or lost Part Break");
            h.succeed();
        });
    }


    @GameTest(template="combat",batch="detach_reload")
    public static void PendingCutRestoresOnceAndExpiresSafely(GameTestHelper h) {
        var core=fixture(h,false);
        core.limbCleanup().edit(MODE,0);
        activate(h,core);
        var level=h.getLevel();
        var owners=BodyOwnership.get(level);
        var pos=core.getBlockPos();
        var target=split(h,pos.east(3));
        var stale=split(h,pos.east(2));
        var data=core.limbCleanup().saveSettings();
        var bodies=new net.minecraft.nbt.ListTag();
        for(var body:List.of(target,target,stale)) {
            var record=new CompoundTag();
            record.putUUID("Body",body.getUniqueId());
            record.putLong("Until",level.getGameTime()+(body==stale?-1:15));
            bodies.add(record);
        }
        data.put("CutBodies",bodies);
        core.limbCleanup().load(data);
        core.limbCleanup().tick(core,level);
        var a=target.getPlot().getCenterBlock();
        var b=stale.getPlot().getCenterBlock();
        h.assertTrue(core.creatureId().equals(owners.owner(a)) && !core.limbCleanup().reserves(stale.getUniqueId()),
                "Released without confirmation or kept an expired claim");
        h.runAfterDelay(6,()->{
            h.assertTrue(owners.owner(a)==null && core.creatureId().equals(owners.owner(b))
                    && !core.limbCleanup().save().contains("CutBodies"),"Pending release replayed or selected stale target");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="detach_foreign")
    public static void ForeignOwnerPreventsPartialReleaseThenAllowsRetry(GameTestHelper h) {
        var core=fixture(h,false);
        var level=h.getLevel();
        var pos=core.getBlockPos();
        core.limbCleanup().edit(MODE,2);
        activate(h,core);
        var p=pos.east(2);
        var body=SubLevelAssemblyHelper.assembleBlocks(level,p,List.of(p,p.east()),
                new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY(),p.getZ()));
        var a=body.getPlot().getCenterBlock();
        var b=a.east();
        var owners=BodyOwnership.get(level);
        var foreign=java.util.UUID.randomUUID();
        owners.forget(b);
        owners.bind(b,foreign);
        h.runAfterDelay(28,()->{
            h.assertTrue(foreign.equals(owners.owner(b)) && core.creatureId().equals(owners.owner(a)),
                    "Changed ownership before validating every block");
            owners.forget(b);
            owners.bind(b,core.creatureId());
        });
        h.runAfterDelay(60,()->{
            h.assertTrue(!body.isRemoved() && owners.owner(a)==null && owners.owner(b)==null
                    && level.getBlockState(b).is(Blocks.IRON_BLOCK),"Retry did not preserve the complete structure");
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="detach_blueprint")
    public static void NewBlueprintRetainsSettingsWithoutRuntimeClaims(GameTestHelper h) {
        var core=fixture(h,false);
        var level=h.getLevel();
        var cut=core.modules().add("part_break");
        cut.edit(RELEASE,1,"");
        cut.anchors(List.of(mark(core,core.getBlockPos().east())));
        core.limbCleanup().edit(MODE,2);
        var tag=core.limbCleanup().saveSettings();
        var pending=new net.minecraft.nbt.ListTag();
        var row=new CompoundTag();
        row.putUUID("Body",java.util.UUID.randomUUID());
        row.putLong("Until",level.getGameTime()+20);
        row.putLong("Pos",core.getBlockPos().asLong());
        pending.add(row);
        tag.put("CutBodies",pending);
        tag.put("CutEdges",pending.copy());
        core.limbCleanup().load(tag);
        var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(level,core.getBlockPos());
        var raw=dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter.exportSelected(level,
                dev.sablelife.module.ModuleArena.corePosition(core),List.of(body.getUniqueId())).save();
        var center=h.absolutePos(new BlockPos(4,56,10));
        level.getChunkAt(center);
        var spawn=PhotomancyRespawnBridge.createSpawn(SpawnTemplateBridge.inspect(raw).template(),
                new CompoundTag(),center.getCenter(),new Quaterniond());
        h.assertTrue("DONE".equals(spawn.step(level)),"New blueprint spawn failed");
        var clone=spawn.heart(level);
        var data=clone.limbCleanup().save();
        h.assertTrue(!data.contains("CutBodies") && !data.contains("CutEdges") && clone.limbCleanup().mode()==2
                && clone.modules().all().getFirst().value(RELEASE)==1
                && core.limbCleanup().save().contains("CutEdges"),"Blueprint leaked pending claims or changed source");
        h.succeed();
    }

    @GameTest(template="combat",batch="detach_migration")
    public static void LegacyDataAndBlueprints(GameTestHelper h) throws Exception {
        var level=h.getLevel();
        var core=fixture(h,false);
        for(int i=0;i<2;i++) {
            var cfg=new CompoundTag();
            cfg.putBoolean("Enabled",i==1);
            cfg.putInt("Delay",17);
            var settings=new DetachedLimbCleanup();
            settings.load(cfg);
            h.assertTrue(settings.mode()==i && settings.delay()==17,"Legacy boolean migration");
            // Optional snapshots generated by a pristine 0.1.518 installation.
            var file=Path.of("legacy"+i+".nbt");
            if(!Files.exists(file)) continue;
            var saved=NbtIo.readCompressed(file,NbtAccounter.create(2097152));
            h.assertTrue(!saved.getCompound("DetachedLimbCleanup").contains("Mode"),"Fixture already migrated");
            for(int n=0;n<2;n++) {
                var fresh=new HeartBlockEntity(core.getBlockPos(),core.getBlockState());
                fresh.loadWithComponents(saved,level.registryAccess());
                verifyLegacy(h,fresh,i);
                var upgraded=Path.of("upgraded"+i+".nbt");
                NbtIo.writeCompressed(fresh.saveWithoutMetadata(level.registryAccess()),upgraded);
                saved=NbtIo.readCompressed(upgraded,NbtAccounter.create(2097152));
            }
            var raw=NbtIo.readCompressed(Path.of("legacyBP"+i+".nbt"),NbtAccounter.create(2097152));
            var center=h.absolutePos(new BlockPos(4,46+i*6,10));
            level.getChunkAt(center);
            var spawn=PhotomancyRespawnBridge.createSpawn(SpawnTemplateBridge.inspect(raw).template(),
                    new CompoundTag(),center.getCenter(),new Quaterniond());
            h.assertTrue("DONE".equals(spawn.step(level)),"Legacy blueprint spawn failed");
            verifyLegacy(h,spawn.heart(level),i);
            System.out.println("DETACH_LEGACY mode="+i+" save and blueprint passed");
        }
        h.succeed();
    }

    private static void verifyLegacy(GameTestHelper h,HeartBlockEntity core,int mode) {
        var cut=core.modules().all().getFirst();
        h.assertTrue(core.limbCleanup().mode()==mode && core.limbCleanup().delay()==17
                        && cut.type().equals("part_break") && cut.value(RELEASE)==0
                        && cut.value("partBreakThreshold")==15 && cut.anchors().size()==1,
                "Legacy module, mark or settings changed");
    }
}
