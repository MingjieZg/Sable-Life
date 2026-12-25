package dev.sablelife.testing;

import dev.rew1nd.sableschematicapi.blueprint.*;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolService;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.compat.photomancy.SpawnTemplateBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.neoforged.fml.ModList;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.ownership.*;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import static dev.sablelife.testing.BlueprintSpawnGameTests.*;

@GameTestHolder("sablelife_pocket_tests")
@PrefixGameTestTemplate(false)
public final class PocketBlueprintGameTests {
    @GameTest(template="combat", timeoutTicks=600)
    public static void scaledPlacement(GameTestHelper h) {
        withWorkbenchIndex(h, 100, test -> {
            if (!ModList.get().isLoaded("pocket")) {
                // Verify a foreign scaled file and an unscaled legacy file in a clean server.
                verify(test,0,4,false,1);
                verify(test,20,4,true,1);
                test.runAfterDelay(3, test::succeed);
                return;
            }
            verify(test,-20,0,false,.0625);
            verify(test,-10,4,false,.25,.25);
            verify(test,0,0,false,.5,.25,.125);
            verify(test,10,4,false,2,2);
            verify(test,20,4,true,1);
            test.runAfterDelay(3, test::succeed);
        });
    }

    private static void verify(GameTestHelper h, int x, int gap, boolean legacy, double... scales) throws Exception {
        var level=h.getLevel();
        var server=level.getServer();
        var target=h.absolutePos(new BlockPos(x,24,18));
        for(int i=-3;i<=3;i++) level.setBlockAndUpdate(target.offset(i,0,0), Blocks.STONE.defaultBlockState());
        var player=admin(h);
        player.setPos(target.getX()+.5,target.getY()+3,target.getZ()-23.5);
        player.setYRot(0);
        player.setXRot(0);
        var parts=new ArrayList<UUID>();
        for(int i=0;i<scales.length;i++) {
            var pos=target.offset(i*3,14+i,8);
            level.setBlockAndUpdate(pos,i==0?SableLife.HEART.get().defaultBlockState():Blocks.IRON_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(pos.above(),Blocks.IRON_BLOCK.defaultBlockState());
            var body=SubLevelAssemblyHelper.assembleBlocks(level,pos,List.of(pos,pos.above()),
                    new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX(),pos.getY()+1,pos.getZ()));
            if (scales[i]!=1) {
                var api=Class.forName("com.misterblusky9.pym.api.Pym").getMethod("resize").invoke(null);
                var request=api.getClass().getMethod("request",ServerSubLevel.class).invoke(api,body);
                request=request.getClass().getMethod("scaleTo",double.class).invoke(request,scales[i]);
                request=request.getClass().getMethod("immediate").invoke(request);
                request.getClass().getMethod("submit").invoke(request);
            }
            h.assertTrue(Math.abs(body.logicalPose().scale().x()-scales[i])<1e-7,"Source scale failed");
            parts.add(body.getUniqueId());
        }
        var source=actualBounds(level,Set.copyOf(parts));
        var original = parts.stream().map(id -> actualBounds(level,Set.of(id))).toList();
        var blueprint=SableBlueprintExporter.exportSelected(level,Vec3.atCenterOf(target.above(14)),parts);
        var tag = blueprint.save();
        var extra = tag.getCompound("global_extra_data");
        if (legacy) extra.remove("pym:scales");
        else if (!ModList.get().isLoaded("pocket")) {
            var size = new CompoundTag();
            size.putInt("id", blueprint.subLevels().getFirst().id());
            size.putDouble("scale", .25);
            var list = new ListTag();
            list.add(size);
            var data = new CompoundTag();
            data.put("scales",list);
            extra.put("pym:scales",data);
        }
        tag.put("global_extra_data",extra);
        h.assertTrue(SableBlueprint.load(tag).globalExtraData().contains("pym:scales") == !legacy,
                "Unexpected Pym metadata after blueprint reload");
        var occupied=SpawnTemplateBridge.occupiedBounds(tag);
        h.assertTrue(occupied.size()==2*parts.size(),"Missing collision boxes");
        h.assertTrue(Math.abs(occupied.stream().mapToDouble(b->b.getXsize()).sum()-2*Arrays.stream(scales).sum())<1e-6,
                "Collision boxes use the wrong scale");
        var projection=SpawnTemplateBridge.projection(tag,UUID.randomUUID(),false,Vec3.ZERO);
        h.assertTrue(projection.parts().size()==scales.length,"Missing preview part");
        var projected=projection.parts().stream().mapToDouble(p->p.scale().x).sorted().toArray();
        h.assertTrue(Arrays.equals(projected,Arrays.stream(scales).sorted().toArray()),"Wrong preview scale");
        var name="scale_"+UUID.randomUUID();
        var wildPath=SableBlueprintRootFiles.path(server,name);
        var manualPath=SableBlueprintFiles.path(server,name);
        var container=SubLevelContainer.getContainer(level);
        var known=new HashSet<UUID>();
        container.getAllSubLevels().forEach(b->known.add(b.getUniqueId()));
        var wild=new HashSet<UUID>();
        var manual=new HashSet<UUID>();
        var destination=Vec3.atCenterOf(target.offset(0,5,-9));
        try {
            for(var path:List.of(wildPath,manualPath)) {
                Files.createDirectories(path.getParent());
                NbtIo.writeCompressed(tag,path);
            }
            var encounters=new WildEncounters();
            encounters.loadBlueprint(level,"",name,true);
            encounters.configure(level,name,gap,0,30,false,false,FactionRegistry.WILDS,
                    new WildEncounters.Conditions(true,false,false,Set.of(),0),1);
            var attempt=encounters.attemptPreviewOrSpawn(player,name,false);
            h.assertTrue(attempt.success(),"Wild "+attempt.reason());
            container.getAllSubLevels().forEach(b->{if(known.add(b.getUniqueId()))wild.add(b.getUniqueId());});
            level.getChunkAt(BlockPos.containing(destination));
            var placed=BlueprintToolService.loadBytes(level,destination,Files.readAllBytes(manualPath),name);
            h.assertTrue(placed.success(),"Tool "+placed.message());
            container.getAllSubLevels().forEach(b->{if(known.add(b.getUniqueId()))manual.add(b.getUniqueId());});
        } finally {
            Files.deleteIfExists(wildPath);
            Files.deleteIfExists(manualPath);
        }
        // The source parts fall freely alongside the copies. A grounded part stops at the
        // floor, while the other unconnected parts continue falling independently.
        java.util.function.Consumer<Boolean> verifyPlacement = afterTick -> {
            for (var ids : List.of(wild, manual)) {
                var center = ids == wild ? Vec3.atCenterOf(target) : destination;
                double bottom = ids == wild ? target.getY() + 1 + gap : destination.y + 5;
                var offset = new Vec3(center.x - source.getCenter().x, bottom - source.minY,
                        center.z - source.getCenter().z);
                h.assertTrue(ids.size() == scales.length, "Wrong number of parts");
                var placedParts = ids.stream().map(id -> actualBounds(level, Set.of(id)))
                        .sorted(Comparator.comparingDouble(b -> b.minX)).toList();
                for (int i = 0; i < parts.size(); i++) {
                    var expected = original.get(i).move(offset);
                    if (afterTick) {
                        var control = actualBounds(level, Set.of(parts.get(i)));
                        double fall = control.minY - original.get(i).minY;
                        if (ids == wild) fall = Math.max(fall, target.getY() + 1 - expected.minY);
                        expected = expected.move(0, fall, 0);
                    }
                    var actual = placedParts.get(i);
                    h.assertTrue(actual.getCenter().distanceTo(expected.getCenter()) < .01
                                    && Math.abs(actual.getXsize() - expected.getXsize()) < .01
                                    && Math.abs(actual.getYsize() - expected.getYsize()) < .01
                                    && Math.abs(actual.getZsize() - expected.getZsize()) < .01,
                            "Part " + i + " changed size or shifted from " + expected + " to " + actual);
                }
                var box = actualBounds(level, ids);
                System.out.println("Pocket " + Arrays.toString(scales) + (ids == wild ? " Wild " : " Tool ")
                        + (afterTick ? "tick 1 " : "tick 0 ") + box + " expected bottom " + bottom);
                h.assertTrue(Math.abs(box.minY - bottom) < (afterTick ? .04 : .001)
                                && Math.abs(box.getCenter().x - center.x) < .01
                                && Math.abs(box.getCenter().z - center.z) < .01,
                        "Placement " + box + " expected " + center + " bottom " + bottom);
            }
        };
        verifyPlacement.accept(false);
        h.runAfterDelay(1, () -> verifyPlacement.accept(true));
    }
}
