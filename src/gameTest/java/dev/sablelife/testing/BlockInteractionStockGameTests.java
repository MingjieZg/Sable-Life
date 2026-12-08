package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.BlockInteractionItemMenu;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("sablelife_module_policy_tests")
@PrefixGameTestTemplate(false)
public final class BlockInteractionStockGameTests {
    private static final String USE_ITEM = "interactionUseItem";

    @GameTest(template = "combat", batch = "block_interaction_item_stock_persistence")
    public static void RealStockIsSavedPerModuleAndExcludedFromConfigurationCopy(GameTestHelper h) {
        var level = h.getLevel();
        int x = 2;
        for (var block : List.of(SableLife.SURVIVAL_LIFE_CORE.get(), SableLife.REDSTONE_CORE.get())) {
            var source = placeCore(h, block, x);
            var first = source.modules().add("block_interaction");
            var second = source.modules().add("block_interaction");
            h.assertTrue(first.value(USE_ITEM) == 0 && first.edit(USE_ITEM, 1, ""), "Held mode was enabled by default or refused");
            second.edit(USE_ITEM, 1, "");
            source.interactionStock().set(first.id(), new ItemStack(Items.RED_DYE, 17));
            source.interactionStock().set(second.id(), new ItemStack(Items.BLUE_DYE, 4));
            second.edit(USE_ITEM, 0, "");
            source.interactionStock().get(first.id()).shrink(3);

            var saved = source.saveWithoutMetadata(level.registryAccess());
            var restored = new HeartBlockEntity(source.getBlockPos(), source.getBlockState());
            restored.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(restored.modules().find(first.id()).value(USE_ITEM) == 1
                            && restored.interactionStock().get(first.id()).is(Items.RED_DYE)
                            && restored.interactionStock().get(first.id()).getCount() == 17
                            && restored.interactionStock().get(second.id()).is(Items.BLUE_DYE)
                            && restored.interactionStock().get(second.id()).getCount() == 4,
                    "Save reload lost held mode, transferred stock between modules, or exposed its mutable storage");

            var copy = placeCore(h, block, x + 2);
            var replaced = copy.modules().add("block_interaction");
            replaced.edit(USE_ITEM, 1, "");
            copy.interactionStock().set(replaced.id(), new ItemStack(Items.GREEN_DYE, 3));
            var author = TestActors.creative(level);
            author.setPos(copy.getBlockPos().getCenter());
            h.assertTrue(copy.pasteConfiguration(author, source.copyConfiguration())
                            && copy.modules().all().getFirst().value(USE_ITEM) == 1
                            && copy.modules().all().stream().allMatch(module -> copy.interactionStock().get(module.id()).isEmpty())
                            && author.getInventory().countItem(Items.GREEN_DYE) == 3
                            && source.interactionStock().get(first.id()).getCount() == 17,
                    "Configuration copy lost mode, duplicated source dyes, or discarded destination dyes");

            saved.remove("InteractionStock");
            restored.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(restored.interactionStock().get(first.id()).isEmpty()
                            && restored.interactionStock().get(second.id()).isEmpty(), "An older world save fabricated stock");
            x += 4;
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_sample_persistence")
    public static void CreativeItemSampleIsASettingAndOlderModuleStaysEmptyHanded(GameTestHelper h) {
        var source = placeCore(h, SableLife.HEART.get(), 2);
        var module = source.modules().add("block_interaction");
        var old = module.save();
        old.getCompound("Settings").remove(USE_ITEM);
        var legacy = VirtualModule.load(old);
        h.assertTrue(legacy.value(USE_ITEM) == 0 && legacy.interactionSample().isEmpty(), "Legacy module or its empty sample was migrated incorrectly");

        h.assertTrue(module.edit(USE_ITEM, 1, ""), "Could not select held mode");
        var author = TestActors.creative(h.getLevel());
        author.setPos(source.getBlockPos().getCenter());
        var menu = new BlockInteractionItemMenu(1, author.getInventory(), source, module);
        h.assertTrue(menu.editable() && !menu.stockSlot(), "Creative Heart Core did not open an editable sample slot");
        menu.setCarried(new ItemStack(Items.RED_DYE, 12));
        menu.clicked(0, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().getCount() == 12, "Selecting a sample consumed the player's actual items");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(0, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().isEmpty() && module.interactionSample().is(Items.RED_DYE),
                "Clicking an empty cursor onto the sample extracted real items or erased the template");
        var restored = VirtualModule.load(module.save());
        h.assertTrue(restored.value(USE_ITEM) == 1 && restored.interactionSample().is(Items.RED_DYE)
                        && restored.interactionSample().getCount() == 1, "Creative sample was not stored as a one-item template");

        var copy = placeCore(h, SableLife.HEART.get(), 5);
        author.setPos(copy.getBlockPos().getCenter());
        h.assertTrue(copy.pasteConfiguration(author, source.copyConfiguration()), "Creative configuration copy failed");
        var pasted = copy.modules().all().getFirst();
        h.assertTrue(pasted.value(USE_ITEM) == 1 && pasted.interactionSample().is(Items.RED_DYE)
                        && copy.interactionStock().get(pasted.id()).isEmpty(), "Creative configuration copy lost its sample or minted real stock");
        author.setPos(source.getBlockPos().getCenter());
        menu.setCarried(new ItemStack(Items.GLASS, 5));
        menu.clicked(0, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().getCount() == 5 && module.interactionSample().is(Items.GLASS)
                        && module.interactionSample().getCount() == 1, "Selecting a creative block sample spent items or did not replace the dye sample");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_empty_mode")
    public static void EmptyHeldModeCannotFallBackToVanillaInteraction(GameTestHelper h) {
        var level = h.getLevel();
        var original = placeCore(h, SableLife.REDSTONE_CORE.get(), 3);
        var pos = original.getBlockPos();
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var mark = core.getBlockPos().east();
        var anchor = ModuleAnchor.create(core, mark, Direction.NORTH);
        var world = BlockPos.containing(SableBodyProbe.toWorld(level, mark.getCenter())).north(3);
        var closed = Blocks.OAK_TRAPDOOR.defaultBlockState();
        level.setBlockAndUpdate(world, closed);
        var module = core.modules().add("block_interaction");
        module.anchors(List.of(anchor));
        module.edit("startDistance", 3, "");
        core.modules().tick(core);
        h.assertTrue(level.getBlockState(world).getValue(TrapDoorBlock.OPEN), "Default empty-hand mode no longer operated a trapdoor");

        level.setBlockAndUpdate(world, closed);
        module.edit(USE_ITEM, 1, "");
        core.modules().clearRuntime();
        core.modules().tick(core);
        h.assertTrue(!level.getBlockState(world).getValue(TrapDoorBlock.OPEN), "An empty held slot fell back to a vanilla click");

        module.edit(USE_ITEM, 0, "");
        core.modules().clearRuntime();
        core.modules().tick(core);
        h.assertTrue(level.getBlockState(world).getValue(TrapDoorBlock.OPEN), "Turning off held mode did not recover ordinary interaction");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_menu_permissions")
    public static void RealDyeSlotMovesItemsForItsAuthorizedEditorOnly(GameTestHelper h) {
        int x = 2;
        for (var block : List.of(SableLife.SURVIVAL_LIFE_CORE.get(), SableLife.REDSTONE_CORE.get())) {
            var core = placeCore(h, block, x);
            var module = core.modules().add("block_interaction");
            module.edit(USE_ITEM, 1, "");
            var editor = TestActors.creative(h.getLevel());
            editor.setGameMode(GameType.SURVIVAL);
            editor.setPos(core.getBlockPos().getCenter());
            var menu = new BlockInteractionItemMenu(1, editor.getInventory(), core, module);
            h.assertTrue(menu.stockSlot() && menu.editable() && menu.stillValid(editor), "Legitimate editor could not use the real dye slot");

            menu.setCarried(new ItemStack(Items.IRON_SWORD));
            menu.clicked(0, 0, ClickType.PICKUP, editor);
            h.assertTrue(core.interactionStock().get(module.id()).isEmpty() && menu.getCarried().is(Items.IRON_SWORD),
                    "Real stock slot accepted or destroyed an unsupported weapon");
            menu.setCarried(new ItemStack(Items.RED_DYE, 7));
            menu.clicked(0, 0, ClickType.PICKUP, editor);
            h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id()).getCount() == 7,
                    "Ordinary inventory click did not move the real dye into the core");

            var foreign = TestActors.creative(h.getLevel());
            foreign.setPos(core.getBlockPos().getCenter());
            menu.clicked(0, 0, ClickType.PICKUP, foreign);
            h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id()).getCount() == 7,
                    "A different player could use the editor's inventory menu");
            var near = editor.position();
            editor.setPos(near.add(128, 0, 0));
            menu.clicked(0, 0, ClickType.PICKUP, editor);
            h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id()).getCount() == 7,
                    "An out-of-range editor extracted the stocked dye");

            editor.setPos(near);
            menu.clicked(0, 0, ClickType.PICKUP, editor);
            h.assertTrue(menu.getCarried().is(Items.RED_DYE) && menu.getCarried().getCount() == 7
                            && core.interactionStock().get(module.id()).isEmpty(), "Picking up real stock duplicated or destroyed dye");
            menu.setCarried(ItemStack.EMPTY);
            editor.getInventory().setItem(0, new ItemStack(Items.GLASS, 5));
            h.assertTrue(!menu.quickMoveStack(editor, 28).isEmpty() && editor.getInventory().getItem(0).isEmpty()
                            && core.interactionStock().get(module.id()).is(Items.GLASS)
                            && core.interactionStock().get(module.id()).getCount() == 5,
                    "Shift-click did not move exactly the selected hotbar blocks into the real slot");
            h.assertTrue(!menu.quickMoveStack(editor, 0).isEmpty() && core.interactionStock().get(module.id()).isEmpty()
                            && editor.getInventory().countItem(Items.GLASS) == 5,
                    "Shift-click out did not return precisely the stocked blocks");
            core.interactionStock().set(module.id(), new ItemStack(Items.GREEN_DYE, 3));
            h.assertTrue(core.modules().remove(module.id(), editor) && editor.getInventory().countItem(Items.GREEN_DYE) == 3
                            && core.interactionStock().get(module.id()).isEmpty(), "Module removal did not refund its actual dye exactly once");
            x += 3;
        }
        h.succeed();
    }

    private static HeartBlockEntity placeCore(GameTestHelper h, Block block, int x) {
        var pos = h.absolutePos(new BlockPos(x, 10, 3));
        h.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return (HeartBlockEntity) h.getLevel().getBlockEntity(pos);
    }
}
