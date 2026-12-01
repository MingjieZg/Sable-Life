package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.ownership.LoadedCoreIndex;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_scorched_guns_tests")
@PrefixGameTestTemplate(false)
public final class ScorchedGunsPenetratorGameTests {
    private static final float HEALTH = 100;

    @GameTestGenerator
    public static List<TestFunction> poweredPenetratorCases() {
        if (!ModList.get().isLoaded("scguns")) return List.of();
        var cases = List.of(test("penetrator_powered_body", false), test("penetrator_powered_hybrid", true));
        String requested = System.getProperty("sablelife.scgunsTestCases", "");
        if (requested.isBlank()) return cases;
        var names = Arrays.asList(requested.split(","));
        return cases.stream().filter(test -> names.contains(test.testName().substring("scguns_native_".length()))).toList();
    }

    private static TestFunction test(String name, boolean hybrid) {
        String id = "scguns_native_" + name;
        return new TestFunction(id, id, "sablelife_scorched_guns_tests:combat", 100, 0, true,
                helper -> poweredPenetrator(helper, hybrid));
    }

    private static void poweredPenetrator(GameTestHelper helper, boolean hybrid) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(4, 32, 4));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        helper.assertTrue(core != null && core.configure(HEALTH, 60), "Could not configure Penetrator test core");
        if (hybrid) {
            for (int i = 0; i < 2; i++) {
                var module = core.modules().add("entity_hitbox");
                module.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
                module.edit("hitboxDamageMode", 1, "");
            }
        }
        var owner = TestActors.creative(level);
        core.tryActivate(owner);
        helper.assertTrue(core.operational(), "Penetrator test core did not activate");
        LoadedCoreIndex.observe(core);

        helper.runAfterDelay(3, () -> {
            core.modules().damageBoxes.tick(core);
            var receivers = core.modules().damageBoxes.entities();
            helper.assertTrue(receivers.size() == (hybrid ? 2 : 0), "Wrong Penetrator receiver count");
            if (hybrid) {
                helper.assertTrue(receivers.getFirst().getBoundingBox().intersects(receivers.getLast().getBoundingBox()),
                        "Penetrator Hybrid fixture did not overlap its hitboxes");
            }
            var coreCenter = SableBodyProbe.toWorld(level, core.getBlockPos().getCenter());
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("scguns", "penetrator"));
            var charge = BlockPos.containing(coreCenter).north(2);
            var power = charge.north();
            var tunnel = charge.south(3);
            var outside = charge.west(4);
            level.setBlockAndUpdate(tunnel, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(outside, Blocks.STONE.defaultBlockState());
            try {
                for (int detonation = 1; detonation <= 2; detonation++) {
                    level.setBlockAndUpdate(charge, block.defaultBlockState());
                    level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
                    helper.assertTrue(level.getBlockState(charge).isAir(), "Redstone did not detonate the Penetrator");
                    helper.assertTrue(level.getBlockState(tunnel).isAir() && level.getBlockState(outside).is(Blocks.STONE),
                            "Native tunnel carving changed");
                    core.modules().damageBoxes.flush(core);
                    float loss = HEALTH - core.health().current();
                    helper.assertTrue(Math.abs(loss - 9 * detonation) < .02,
                            "Each Penetrator detonation must deal exactly 9 core HP. Got total " + loss
                                    + " after " + detonation + " detonations");
                    level.setBlockAndUpdate(power, Blocks.AIR.defaultBlockState());
                }
                helper.succeed();
            } finally {
                core.resetForCreative(owner);
                for (BlockPos position : List.of(charge, power, tunnel, outside)) {
                    level.setBlockAndUpdate(position, Blocks.AIR.defaultBlockState());
                }
            }
        });
    }
}
