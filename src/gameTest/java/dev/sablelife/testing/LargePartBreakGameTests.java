package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.DetachedLimbCleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.sablelife.testing.PartBreakGameTests.*;

@GameTestHolder("sablelife_hitbox_tests")
@PrefixGameTestTemplate(false)
public final class LargePartBreakGameTests {
    @GameTest(template="combat",batch="large_cut_core_moves",timeoutTicks=900)
    public static void LargerLimbSurvivesCleanup(GameTestHelper h) {
        check(h,true);
    }

    @GameTest(template="combat",batch="large_cut_damage",timeoutTicks=900)
    public static void MidSearchReloadAndSeparateDamage(GameTestHelper h) {
        check(h,false);
    }

    private static void check(GameTestHelper h, boolean heavy) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(4,96,4));
        int left = heavy ? 8 : 18;
        int right = heavy ? 24 : 6;
        // Solid slabs joined through three single-block links. The centre link is
        // the only explicit release cut. The left link may later take other damage.
        var blocks = new ArrayList<BlockPos>();
        BlockPos.betweenClosed(origin, origin.offset(left-1,15,15)).forEach(p -> blocks.add(p.immutable()));
        for (int i=0; i<3; i++) blocks.add(origin.east(left+i));
        var end = origin.offset(left+2+right,15,15);
        // Both plots must stay in the simulated area throughout the delayed split.
        var tickets = new ArrayList<net.minecraft.world.level.ChunkPos>();
        var startChunk = new net.minecraft.world.level.ChunkPos(origin);
        var endChunk = new net.minecraft.world.level.ChunkPos(end);
        for (int x=startChunk.x-1; x<=endChunk.x+1; x++) for (int z=startChunk.z-1; z<=endChunk.z+1; z++)
            if (level.setChunkForced(x,z,true)) tickets.add(new net.minecraft.world.level.ChunkPos(x,z));
        var floor = BlockPos.betweenClosed(origin.below(2),end.below(17));
        for (var p : floor) level.setBlock(p,Blocks.BEDROCK.defaultBlockState(),2);
        BlockPos.betweenClosed(origin.east(left+3),end).forEach(p -> blocks.add(p.immutable()));
        for (var p : blocks) level.setBlock(p, Blocks.IRON_BLOCK.defaultBlockState(), 2);
        level.setBlockAndUpdate(origin, SableLife.HEART.get().defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level,origin,blocks,
                new BoundingBox3i(origin.getX(),origin.getY(),origin.getZ(),end.getX(),end.getY(),end.getZ()));
        var root = body.getPlot().getCenterBlock();
        var core = (HeartBlockEntity) level.getBlockEntity(root);
        core.configure(100,100);
        core.limbCleanup().edit("limbCleanupMode",heavy ? DetachedLimbCleanup.CLEANUP : DetachedLimbCleanup.KEEP);
        core.limbCleanup().edit("limbCleanupDelay",1);
        var cut = core.modules().add("part_break");
        cut.edit("partBreakRelease",1,"");
        cut.anchors(List.of(mark(core,root.east(left+1))));
        var tip = core.modules().add("arrow");
        tip.edit("enabled",0,"");
        tip.anchors(List.of(mark(core,root.east(left+2))));
        var control = core.modules().add("arrow");
        control.edit("enabled",0,"");
        control.anchors(List.of(mark(core,root.east(left))));
        activate(h,core);
        var id = core.creatureId();
        var owners = BodyOwnership.get(level);
        core.modules().partBreak.tick(core);
        h.assertTrue(level.getBlockState(root.east(left+1)).isAir(),"Connector did not break");
        if (!heavy) {
            h.assertTrue(owners.breakMarkedBlock(level,root.east(left-1),id,body),"Independent hit failed");
            var pending = core.limbCleanup().save();
            h.assertTrue(pending.hasUUID("CutRoot") && pending.getLongArray("CutLosses").length>0,"No pending search");
            core.limbCleanup().load(pending);
        }
        h.runAfterDelay(700,()->{
            for (var chunk : tickets) level.setChunkForced(chunk.x,chunk.z,false);
            for (var p : floor) level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
            var current = owners.loadedHeart(level,id);
            h.assertTrue(current!=null && current.operational(),"Lost core");
            var module = current.modules().find(tip.id());
            var marker = module.anchors().getFirst();
            var limb = marker.body(current);
            h.assertTrue(limb!=null && !limb.isRemoved() && module.invalidated(),"Limb removed or marker still live");
            var from = marker.position(limb);
            h.assertTrue(owners.owner(from)==null && level.getBlockState(from).is(Blocks.IRON_BLOCK)
                    && owners.owner(from.offset(right,15,15))==null
                    && level.getBlockState(from.offset(right,15,15)).is(Blocks.IRON_BLOCK),"Partial release");
            var other = current.modules().find(control.id()).anchors().getFirst();
            var kept = other.body(current);
            h.assertTrue(kept!=null && !kept.isRemoved() && id.equals(owners.owner(other.position(kept))),
                    "Released unrelated core-side block");
            h.succeed();
        });
    }
}
