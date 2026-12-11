package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.compat.StructureRemovalApi;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("sablelife_whole_cleanup_tests") @PrefixGameTestTemplate(false)
public final class WholeLifeCleanupGameTests {
 private static final BlockPos ORIGIN = new BlockPos(5, 35, 5);

 private static void afterFootprintLoads(GameTestHelper h, BlockPos end, Runnable test) {
  var level = h.getLevel();
  var first = new ChunkPos(h.absolutePos(ORIGIN));
  var last = new ChunkPos(h.absolutePos(end));
  var footprint = new ArrayList<ChunkPos>();
  var tickets = new GameTestChunkTickets(h);
  // The Sable physics footprint includes neighboring world chunks beyond each body's blocks.
  for (int x = Math.min(first.x, last.x) - 1; x <= Math.max(first.x, last.x) + 1; x++) {
   for (int z = Math.min(first.z, last.z) - 1; z <= Math.max(first.z, last.z) + 1; z++) {
    var chunk = new ChunkPos(x, z);
    footprint.add(chunk);
    tickets.load(x, z);
   }
  }
  h.startSequence()
   .thenWaitUntil(() -> h.assertTrue(footprint.stream().allMatch(chunk ->
           PhysicsChunkTicketManager.isChunkLoadedEnough(level, chunk.x, chunk.z)),
           "Waiting for the fixture's world chunks to tick"))
   .thenExecute(test);
 }

 private static ServerSubLevel body(GameTestHelper h,int offset,int size,boolean heart){
  var l=h.getLevel();var p=h.absolutePos(ORIGIN.east(offset));var positions=new ArrayList<BlockPos>();
  for(int x=0;x<size;x++)for(int y=0;y<size;y++)for(int z=0;z<size;z++){var pos=p.offset(x,y,z);positions.add(pos);l.setBlockAndUpdate(pos,heart&&x==0&&y==0&&z==0?SableLife.HEART.get().defaultBlockState():Blocks.IRON_BLOCK.defaultBlockState());}
  return SubLevelAssemblyHelper.assembleBlocks(l,p,positions,new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX()+size-1,p.getY()+size-1,p.getZ()+size-1));
 }
 private static void bind(GameTestHelper h,ServerSubLevel body,UUID owner){
  var data=BodyOwnership.get(h.getLevel());for(var holder:body.getPlot().getLoadedChunks())for(var section:holder.getChunk().getSections())if(!section.hasOnlyAir()){
   int index=Arrays.asList(holder.getChunk().getSections()).indexOf(section);int bottom=holder.getChunk().getSectionYFromSectionIndex(index)<<4;
   for(int x=0;x<16;x++)for(int y=0;y<16;y++)for(int z=0;z<16;z++)if(!section.getBlockState(x,y,z).isAir())data.bind(new BlockPos(holder.getChunk().getPos().getMinBlockX()+x,bottom+y,holder.getChunk().getPos().getMinBlockZ()+z),owner);
  }
 }
 @GameTest(template="combat",batch="whole_large",timeoutTicks=200) public static void LargeDisconnectedPartsAllDisappearInOneTickAfterDelay(GameTestHelper h) {
  afterFootprintLoads(h, ORIGIN.offset(48, 0, 31), () -> {
   var level = h.getLevel();
   var container = SubLevelContainer.getContainer(level);
   var main = body(h, 0, 32, true);
   var all = List.of(main, body(h, 36, 2, false), body(h, 42, 2, false));
   var sentinel = body(h, 48, 1, false);
   var core = (HeartBlockEntity) level.getBlockEntity(main.getPlot().getCenterBlock());
   int delay = 10;
   h.assertTrue(core.configure(100, delay) && core.activateForRespawn(), "Core fixture failed");
   for (var part : all) bind(h, part, core.creatureId());
   long deathTick = level.getGameTime();
   core.forceDeath();

   h.onEachTick(() -> {
    long removed = all.stream().filter(part -> StructureRemovalApi.permanentlyRemoved(container, part)).count();
    h.assertTrue(removed == all.size() || all.stream()
                    .allMatch(part -> !part.isRemoved() && container.getSubLevel(part.getUniqueId()) == part),
            "Whole cleanup unloaded an owned body or only removed part of the group in one tick");
    h.assertTrue(!sentinel.isRemoved() && container.getSubLevel(sentinel.getUniqueId()) == sentinel,
            "Nearby unrelated body left the loaded fixture");
    if (removed == 0) return;
    h.assertTrue(level.getGameTime() >= deathTick + delay, "Whole cleanup ran before the death delay");
    h.assertTrue(!BodyOwnership.get(level).hasOwned(core.creatureId()), "Whole cleanup retained ownership");
    h.succeed();
   });
  });
 }
 @GameTest(template="combat",batch="whole_mixed",timeoutTicks=100) public static void MixedOwnershipFallsBackAndKeepsForeignBlock(GameTestHelper h) {
  afterFootprintLoads(h, ORIGIN.offset(1, 0, 1), () -> {
   var level = h.getLevel();
   var main = body(h, 0, 2, true);
   var core = (HeartBlockEntity) level.getBlockEntity(main.getPlot().getCenterBlock());
   h.assertTrue(core.configure(100, 0) && core.activateForRespawn(), "Core fixture failed");
   var foreign = core.getBlockPos().east();
   var data = BodyOwnership.get(level);
   var stranger = UUID.randomUUID();
   data.forget(foreign);
   data.bind(foreign, stranger);
   h.assertTrue(stranger.equals(data.owner(foreign)), "Mixed fixture did not create foreign ownership");
   core.forceDeath();
   h.succeedWhen(() -> {
    h.assertTrue(LifeLifecycle.get(level.getServer()).finished(core.creatureId()), "Waiting for fallback cleanup");
    h.assertTrue(!main.isRemoved() && level.getBlockState(foreign).is(Blocks.IRON_BLOCK) && stranger.equals(data.owner(foreign)),
            "Foreign block or mixed plot deleted: removed=" + main.isRemoved() + " state="
                    + level.getBlockState(foreign) + " owner=" + data.owner(foreign) + " expected=" + stranger);
   });
  });
 }
 @GameTest(template="combat",batch="whole_wait_reload",timeoutTicks=150) public static void UnloadedOwnershipWaitsAcrossSavedDataReloadWithoutPartialRemoval(GameTestHelper h) {
  afterFootprintLoads(h, ORIGIN.offset(6, 0, 1), () -> {
   var level = h.getLevel();
   var main = body(h, 0, 2, true);
   var limb = body(h, 5, 2, false);
   var core = (HeartBlockEntity) level.getBlockEntity(main.getPlot().getCenterBlock());
   h.assertTrue(core.configure(100, 0) && core.activateForRespawn(), "Core fixture failed");
   bind(h, limb, core.creatureId());
   var unknown = new BlockPos(1000000, 80, 1000000);
   var ownership = BodyOwnership.get(level);
   ownership.bind(unknown, core.creatureId());
   core.forceDeath();
   h.runAfterDelay(4, () -> {
    h.assertTrue(!main.isRemoved() && !limb.isRemoved() && !level.hasChunkAt(unknown),
            "Waiting job partially deleted life or forced unknown chunks");
    var server = level.getServer();
    var saved = LifeLifecycle.get(server).save(new CompoundTag(), level.registryAccess());
    server.overworld().getDataStorage().set("sablelife_lifecycle", LifeLifecycle.load(saved, level.registryAccess()));
    h.runAfterDelay(4, () -> {
     h.assertTrue(!main.isRemoved() && !limb.isRemoved(), "Reload bypassed unloaded validation");
     ownership.forget(unknown);
    });
    h.succeedWhen(() -> {
     var container = SubLevelContainer.getContainer(level);
     h.assertTrue(StructureRemovalApi.permanentlyRemoved(container, main) && StructureRemovalApi.permanentlyRemoved(container, limb),
             "Loaded ownership did not complete whole cleanup");
     h.assertTrue(!level.hasChunkAt(unknown), "Retry forced unknown chunk");
    });
   });
  });
 }
}
