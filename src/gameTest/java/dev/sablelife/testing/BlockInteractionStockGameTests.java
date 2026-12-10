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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
    private static final int STOCK_SLOT = 0;
    private static final int DISPLAY_SLOT = BlockInteractionItemMenu.DISPLAY_SLOT;
    private static final int LAST_STOCK_SLOT = 63;
    private static final int LAST_STOCK_CELL = 26;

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
    public static void LegacySampleRemainsReadOnlyAndSurvivesConfigurationCopy(GameTestHelper h) {
        var source = placeCore(h, SableLife.HEART.get(), 2);
        var module = source.modules().add("block_interaction");
        var old = module.save();
        old.getCompound("Settings").remove(USE_ITEM);
        var legacy = VirtualModule.load(old);
        h.assertTrue(legacy.value(USE_ITEM) == 0 && legacy.interactionSample().isEmpty() && !legacy.interactionUsesStock(),
                "Legacy module or its empty sample was migrated incorrectly");

        var oldSample = new CompoundTag();
        oldSample.putString("Type", "block_interaction");
        oldSample.putInt("Version", 1);
        oldSample.putBoolean("Enabled", true);
        oldSample.putString("InteractionBlockSample", "minecraft:glass");
        var oldSettings = new CompoundTag();
        oldSettings.putDouble(USE_ITEM, 1);
        oldSample.put("Settings", oldSettings);
        var legacyHeld = VirtualModule.load(oldSample);
        h.assertTrue(legacyHeld.value(USE_ITEM) == 1 && legacyHeld.interactionSample().is(Items.GLASS)
                        && !legacyHeld.interactionUsesStock(),
                "Old held-item configuration did not continue to use its saved sample");

        h.assertTrue(module.edit(USE_ITEM, 1, "") && module.interactionSample(new ItemStack(Items.RED_DYE, 12)),
                "Could not restore a reusable saved item");
        var author = TestActors.creative(h.getLevel());
        author.setPos(source.getBlockPos().getCenter());
        var menu = new BlockInteractionItemMenu(1, author.getInventory(), source, module);
        h.assertTrue(menu.editable() && !module.interactionUsesStock()
                        && menu.getSlot(DISPLAY_SLOT).getItem().is(Items.RED_DYE)
                        && menu.getSlot(DISPLAY_SLOT).getItem().getCount() == 1,
                "Ordinary Heart Core did not display the legacy sample before receiving stock");
        menu.setCarried(new ItemStack(Items.GLASS, 5));
        menu.clicked(DISPLAY_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().is(Items.GLASS) && menu.getCarried().getCount() == 5
                        && module.interactionSample().is(Items.RED_DYE) && source.interactionStock().get(module.id()).isEmpty(),
                "Clicking the preview with a carried item changed the reusable setting or supplied real stock");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(DISPLAY_SLOT, 0, ClickType.PICKUP, author);
        menu.clicked(DISPLAY_SLOT, 2, ClickType.CLONE, author);
        h.assertTrue(menu.getCarried().isEmpty() && menu.quickMoveStack(author, DISPLAY_SLOT).isEmpty()
                        && module.interactionSample().is(Items.RED_DYE),
                "Picking up, cloning, or shift-clicking the sample extracted real items or erased the template");
        var restored = VirtualModule.load(module.save());
        h.assertTrue(restored.value(USE_ITEM) == 1 && restored.interactionSample().is(Items.RED_DYE)
                        && restored.interactionSample().getCount() == 1, "Creative sample was not stored as a one-item template");

        var copy = placeCore(h, SableLife.HEART.get(), 5);
        author.setPos(copy.getBlockPos().getCenter());
        h.assertTrue(copy.pasteConfiguration(author, source.copyConfiguration()), "Creative configuration copy failed");
        var pasted = copy.modules().all().getFirst();
        h.assertTrue(pasted.value(USE_ITEM) == 1 && pasted.interactionSample().is(Items.RED_DYE)
                        && copy.interactionStock().get(pasted.id()).isEmpty(), "Creative configuration copy lost its sample or minted real stock");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_ordinary_stock_menu")
    public static void OrdinaryHeartAutomaticallyKeepsStockAsItsSourceAfterSupply(GameTestHelper h) {
        var level = h.getLevel();
        var core = placeCore(h, SableLife.HEART.get(), 2);
        var module = core.modules().add("block_interaction");
        h.assertTrue(module.edit(USE_ITEM, 1, "") && module.interactionSample(new ItemStack(Items.RED_DYE)),
                "Could not create a legacy reusable sample");
        var author = TestActors.creative(level);
        var location = core.getBlockPos().getCenter();
        author.setPos(location);
        var menu = new BlockInteractionItemMenu(1, author.getInventory(), core, module);
        h.assertTrue(menu.editable() && menu.stillValid(author) && !module.interactionUsesStock(),
                "The legacy reusable sample was disabled without a successful deposit");
        menu.setCarried(new ItemStack(Items.IRON_SWORD));
        menu.clicked(STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().is(Items.IRON_SWORD)
                        && core.interactionStock().get(module.id()).isEmpty() && !module.interactionUsesStock(),
                "An unsupported item was deposited or stopped the module from using its legacy sample");
        menu.setCarried(new ItemStack(Items.GLASS, 5));
        menu.clicked(STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id()).getCount() == 5
                        && module.interactionSample().is(Items.RED_DYE) && module.interactionUsesStock(),
                "The first successful deposit did not automatically take over from the legacy setting");
        menu.setCarried(new ItemStack(Items.BLUE_DYE, 2));
        menu.clicked(LAST_STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id()).is(Items.GLASS)
                        && core.interactionStock().get(module.id(), LAST_STOCK_CELL).is(Items.BLUE_DYE)
                        && core.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2,
                "The last stock cell did not hold its distinct real item");

        var foreign = TestActors.creative(level);
        foreign.setPos(location);
        menu.clicked(LAST_STOCK_SLOT, 0, ClickType.PICKUP, foreign);
        h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2,
                "Another player used the author's stock through their menu");
        author.setPos(location.add(128, 0, 0));
        menu.clicked(LAST_STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2,
                "An out-of-range author extracted real stock");
        author.setPos(location);
        author.setGameMode(GameType.SPECTATOR);
        menu.clicked(LAST_STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2,
                "A spectator used a previously opened stock menu");
        author.setGameMode(GameType.CREATIVE);
        menu.clicked(STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().is(Items.GLASS) && menu.getCarried().getCount() == 5
                        && core.interactionStock().get(module.id()).isEmpty()
                        && core.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2
                        && menu.getSlot(DISPLAY_SLOT).getItem().is(Items.BLUE_DYE)
                        && menu.getSlot(DISPLAY_SLOT).getItem().getCount() == 2,
                "Picking up real stock lost or duplicated items or left a stale preview");
        menu.clicked(STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(DISPLAY_SLOT).getItem().is(Items.GLASS)
                        && menu.getSlot(DISPLAY_SLOT).getItem().getCount() == 5,
                "The preview did not show the full first stack in stock order");
        menu.setCarried(new ItemStack(Items.DIAMOND_BLOCK));
        menu.clicked(DISPLAY_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(menu.getCarried().is(Items.DIAMOND_BLOCK) && module.interactionSample().is(Items.RED_DYE)
                        && menu.getSlot(DISPLAY_SLOT).getItem().is(Items.GLASS) && menu.quickMoveStack(author, DISPLAY_SLOT).isEmpty(),
                "The stock preview was editable or extractable");
        menu.setCarried(ItemStack.EMPTY);
        h.assertTrue(!menu.clickMenuButton(author, 1) && !menu.clickMenuButton(author, 2) && !menu.clickMenuButton(author, 3)
                        && module.interactionUsesStock() && module.interactionSample().is(Items.RED_DYE),
                "Legacy clear-sample or source-selection requests still altered the used item");

        var saved = core.saveWithoutMetadata(level.registryAccess());
        var stockRows = saved.getList("InteractionStock", Tag.TAG_COMPOUND);
        h.assertTrue(stockRows.size() == 2
                        && stockRows.stream().map(row -> (CompoundTag) row)
                                .anyMatch(row -> row.getUUID("Module").equals(module.id()) && !row.contains("Slot"))
                        && stockRows.stream().map(row -> (CompoundTag) row)
                                .anyMatch(row -> row.getUUID("Module").equals(module.id()) && row.getInt("Slot") == LAST_STOCK_CELL),
                "Stock serialization did not preserve the legacy first row and mark the additional cell");
        var legacySave = saved.copy();
        var legacyModule = legacySave.getCompound("VirtualModules").getList("Modules", Tag.TAG_COMPOUND).getCompound(0);
        h.assertTrue(legacyModule.contains("InteractionUsesStock"), "Supplying stock did not save its source selection");
        legacyModule.remove("InteractionUsesStock");
        var loaded = new HeartBlockEntity(core.getBlockPos(), core.getBlockState());
        loaded.loadWithComponents(legacySave, level.registryAccess());
        var loadedModule = loaded.modules().find(module.id());
        h.assertTrue(loadedModule.interactionUsesStock() && loadedModule.interactionSample().is(Items.RED_DYE)
                        && loaded.interactionStock().get(module.id()).is(Items.GLASS)
                        && loaded.interactionStock().get(module.id()).getCount() == 5
                        && loaded.interactionStock().get(module.id(), LAST_STOCK_CELL).is(Items.BLUE_DYE)
                        && loaded.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2,
                "Valid stock did not take over from the sample while loading an earlier save without a selected source");
        var resaved = loaded.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(resaved.getCompound("VirtualModules").getList("Modules", Tag.TAG_COMPOUND)
                        .getCompound(0).getBoolean("InteractionUsesStock"),
                "Migrated supply selection was not saved for an ordinary Heart");
        resaved.remove("InteractionStock");
        loaded.loadWithComponents(resaved, level.registryAccess());
        h.assertTrue(loaded.modules().find(module.id()).interactionUsesStock()
                        && loaded.modules().find(module.id()).interactionSample().is(Items.RED_DYE)
                        && loaded.interactionStock().get(module.id()).isEmpty()
                        && loaded.interactionStock().get(module.id(), LAST_STOCK_CELL).isEmpty(),
                "Reloading a stock-mode core with no stock silently selected its sample");

        var destination = placeCore(h, SableLife.HEART.get(), 5);
        var replaced = destination.modules().add("block_interaction");
        replaced.edit(USE_ITEM, 1, "");
        destination.interactionStock().set(replaced.id(), new ItemStack(Items.GREEN_DYE, 3));
        h.assertTrue(replaced.interactionUsesStock(), "A direct valid supply did not activate stock for an ordinary Heart");
        author.setPos(destination.getBlockPos().getCenter());
        var destinationMenu = new BlockInteractionItemMenu(2, author.getInventory(), destination, replaced);
        destinationMenu.setCarried(new ItemStack(Items.YELLOW_DYE, 4));
        destinationMenu.clicked(LAST_STOCK_SLOT, 0, ClickType.PICKUP, author);
        h.assertTrue(destinationMenu.getCarried().isEmpty(), "Could not stock the destination's last cell before replacing it");
        h.assertTrue(destination.pasteConfiguration(author, core.copyConfiguration()), "Could not copy ordinary configuration");
        var pasted = destination.modules().all().getFirst();
        h.assertTrue(pasted.interactionUsesStock() && pasted.interactionSample().is(Items.RED_DYE)
                        && destination.interactionStock().get(pasted.id()).isEmpty()
                        && destination.interactionStock().get(pasted.id(), LAST_STOCK_CELL).isEmpty()
                        && author.getInventory().countItem(Items.GREEN_DYE) == 3
                        && author.getInventory().countItem(Items.YELLOW_DYE) == 4
                        && core.interactionStock().get(module.id()).getCount() == 5
                        && core.interactionStock().get(module.id(), LAST_STOCK_CELL).getCount() == 2,
                "Configuration paste lost the source or sample, copied real stock, or discarded destination stock");

        author.setPos(location);
        h.assertTrue(!menu.quickMoveStack(author, STOCK_SLOT).isEmpty()
                        && menu.getSlot(DISPLAY_SLOT).getItem().is(Items.BLUE_DYE)
                        && menu.getSlot(DISPLAY_SLOT).getItem().getCount() == 2,
                "After withdrawing the first stack the preview did not show the next used item");
        h.assertTrue(!menu.quickMoveStack(author, LAST_STOCK_SLOT).isEmpty() && menu.getSlot(DISPLAY_SLOT).getItem().isEmpty()
                        && author.getInventory().countItem(Items.GLASS) == 5 && author.getInventory().countItem(Items.BLUE_DYE) == 2
                        && module.interactionSample().is(Items.RED_DYE) && module.interactionUsesStock(),
                "The empty grid preview showed the reusable sample or withdrawing the grid changed its contents");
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
            h.assertTrue(menu.editable() && menu.stillValid(editor), "Legitimate editor could not use the real dye slot");

            menu.setCarried(new ItemStack(Items.IRON_SWORD));
            menu.clicked(0, 0, ClickType.PICKUP, editor);
            h.assertTrue(core.interactionStock().get(module.id()).isEmpty() && menu.getCarried().is(Items.IRON_SWORD),
                    "Real stock slot accepted or destroyed an unsupported weapon");
            menu.setCarried(new ItemStack(Items.RED_DYE, 7));
            menu.clicked(0, 0, ClickType.PICKUP, editor);
            h.assertTrue(menu.getCarried().isEmpty() && core.interactionStock().get(module.id()).getCount() == 7
                            && menu.getSlot(DISPLAY_SLOT).getItem().is(Items.RED_DYE)
                            && menu.getSlot(DISPLAY_SLOT).getItem().getCount() == 7,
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
