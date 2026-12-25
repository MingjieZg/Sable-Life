package dev.sablelife.testing;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.compat.photomancy.SpawnTemplateBridge;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.StepParts;
import dev.sablelife.module.VirtualModule;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;

@GameTestHolder("sablelife_terrain_tests")
@PrefixGameTestTemplate(false)
public final class StepBlueprintGameTests {
    @GameTest(template = "combat", batch = "step_assist_blueprint", timeoutTicks = 100)
    public static void selectedPartsSurviveBlueprint(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var destination = h.absolutePos(new BlockPos(3, 22, 3));
        var p = destination.above(14);
        var input = List.of(p, p.east(), p.south(), p.east().south(), p.east(2));
        for (var pos : input) level.setBlock(pos, (pos.equals(p) ? SableLife.HEART.get() : Blocks.STONE).defaultBlockState(), 2);
        var body = SubLevelAssemblyHelper.assembleBlocks(level, p, input,
                new BoundingBox3i(p.getX(), p.getY(), p.getZ(), p.getX()+2, p.getY(), p.getZ()+1));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var origin = core.getBlockPos();
        var names = List.of("Left Rear", "Right Front", "脚".repeat(40));
        for (var point : List.of(origin.south(), origin.east(), origin.east(2))) {
            var m = core.modules().add(VirtualModule.STEP_ASSIST);
            h.assertTrue(m != null && m.edit("stepScope", 1, ""), "Cannot create selected step module");
            h.assertTrue(m.edit("stepExtra", .375, ""), "Cannot set lift clearance");
            m.anchors(List.of(ModuleAnchor.create(core, point, Direction.DOWN)));
        }
        var data = core.modules().save();
        for (int i = 0; i < names.size(); i++)
            data.getList("Modules", Tag.TAG_COMPOUND).getCompound(i).getList("Anchors", Tag.TAG_COMPOUND)
                    .getCompound(0).putString(StepParts.NAME_TAG, names.get(i));
        core.modules().load(data);
        // One mark is intact, one is air inside the part, one is outside the remaining blocks.
        level.setBlock(origin.east(2), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(origin.east(), Blocks.AIR.defaultBlockState(), 3);
        for (int i = 0; i < names.size(); i++) {
            var source = core.modules().all().get(i);
            h.assertTrue(source.anchors().size() == 1 && names.get(i).equals(source.stepName(body.getUniqueId())),
                    "Source part missing before export " + i);
        }
        var raw = SableBlueprintExporter.exportSelected(level, ModuleArena.corePosition(core), List.of(body.getUniqueId())).save();
        // Avoid a synthetic method signature that requires Photomancy during GameTest discovery.
        var entities = new java.util.ArrayList<CompoundTag>();
        for (var part : SableBlueprint.load(raw).subLevels()) entities.addAll(part.blockEntities());
        var exportedCore = entities.stream().filter(tag -> tag.contains("VirtualModules")).findFirst().orElseThrow();
        var exported = exportedCore.getCompound("VirtualModules").getList("Modules", Tag.TAG_COMPOUND);
        for (int i = 0; i < names.size(); i++) {
            var marks = exported.getCompound(i).getList("Anchors", Tag.TAG_COMPOUND);
            h.assertTrue(marks.size() == 1 && names.get(i).equals(marks.getCompound(0).getString(StepParts.NAME_TAG))
                    && !marks.getCompound(0).hasUUID("Body"), "Export lost a name or kept the old body ID " + i);
        }
        var spawn = PhotomancyRespawnBridge.createSpawn(SpawnTemplateBridge.inspect(raw).template(),
                new CompoundTag(), destination.getCenter(), new Quaterniond());
        h.assertTrue("DONE".equals(spawn.step(level)), "Could not place blueprint");
        var placed = spawn.heart(level);
        var newBody = Sable.HELPER.getContaining(level, placed.getBlockPos()).getUniqueId();
        h.assertTrue(!newBody.equals(body.getUniqueId()) && placed.modules().all().size() == names.size(),
                "Expected a separate copy with all step modules");
        for (int i = 0; i < names.size(); i++) {
            var module = VirtualModule.load(placed.modules().all().get(i).save());
            var marks = module.anchors();
            h.assertTrue(marks.size() == 1 && marks.getFirst().bodyId().equals(newBody)
                    && module.value("stepExtra") == .375 && names.get(i).equals(module.stepName(newBody)) && module.value("stepScope") == 1,
                    "Placed or reloaded module lost selected step part " + i);
        }
        h.succeed();
    }
}
