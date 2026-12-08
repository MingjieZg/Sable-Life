package dev.sablelife.testing;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.InteractionStock;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.BodyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

@GameTestHolder("sablelife_module_policy_tests")
@PrefixGameTestTemplate(false)
public final class BlockInteractionPlacementGameTests {
    private static final String USE_ITEM = ModuleFields.INTERACTION_USE_ITEM;

    @GameTest(template = "combat", batch = "block_interaction_item_place_creative")
    public static void CreativeSamplePlacesWithoutConsumingInWorldAndOnLife(GameTestHelper test) {
        verifyPlacement(test, fixture(test, SableLife.HEART.get(), false), true);
        verifyPlacement(test, fixture(test, SableLife.HEART.get(), true), true);
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_survival")
    public static void SurvivalModuleSpendsOneRealBlockInWorldAndOnLife(GameTestHelper test) {
        verifyPlacement(test, fixture(test, SableLife.SURVIVAL_LIFE_CORE.get(), false), false);
        verifyPlacement(test, fixture(test, SableLife.SURVIVAL_LIFE_CORE.get(), true), false);
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_redstone")
    public static void RedstoneModuleSpendsOneRealBlockInWorldAndOnStructure(GameTestHelper test) {
        verifyPlacement(test, fixture(test, SableLife.REDSTONE_CORE.get(), false), false);
        verifyPlacement(test, fixture(test, SableLife.REDSTONE_CORE.get(), true), false);
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_permissions")
    public static void NativeClickAndPlacementDenialsDoNotSpendBlocks(GameTestHelper test) {
        var fixture = fixture(test, SableLife.REDSTONE_CORE.get(), false);
        var level = test.getLevel();
        fixture.module().edit(USE_ITEM, 1, "");
        supply(fixture, false, new ItemStack(Items.GLASS, 2));

        var clicks = new AtomicInteger();
        Consumer<PlayerInteractEvent.RightClickBlock> denyClick = event -> {
            if (event.getEntity() instanceof FakePlayer && event.getPos().equals(fixture.support())) {
                clicks.incrementAndGet();
                event.setUseItem(TriState.FALSE);
            }
        };
        withDenial(PlayerInteractEvent.RightClickBlock.class, EventPriority.HIGHEST, denyClick, () -> pulse(fixture));
        test.assertTrue(clicks.get() == 1 && stock(fixture, false).getCount() == 2 && level.isEmptyBlock(fixture.place()),
                "UseItem denial was skipped or spent stock without placing a block");

        var placements = new AtomicInteger();
        Consumer<BlockEvent.EntityPlaceEvent> denyPlacement = event -> {
            if (event.getEntity() instanceof FakePlayer && event.getPos().equals(fixture.place())) {
                placements.incrementAndGet();
                event.setCanceled(true);
            }
        };
        withDenial(BlockEvent.EntityPlaceEvent.class, EventPriority.HIGHEST, denyPlacement, () -> pulse(fixture));
        test.assertTrue(placements.get() == 1 && stock(fixture, false).getCount() == 2 && level.isEmptyBlock(fixture.place()),
                "Place event cancellation was bypassed, failed to roll back the block, or charged inventory");

        pulse(fixture);
        test.assertTrue(level.getBlockState(fixture.place()).is(Blocks.GLASS) && stock(fixture, false).getCount() == 1,
                "Removing the denials did not restore normal use and single-item consumption");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_selection")
    public static void BlockSamplePersistsByIdAndRejectsWeapons(GameTestHelper test) {
        var sample = new VirtualModule("block_interaction");
        test.assertTrue(sample.interactionSample(new ItemStack(Items.GLASS, 11))
                        && sample.interactionSample().is(Items.GLASS)
                        && sample.interactionSample().getCount() == 1, "Creative block sample did not keep just the item type");
        var restored = VirtualModule.load(sample.save());
        test.assertTrue(restored.interactionSample().is(Items.GLASS) && restored.interactionSample().getCount() == 1,
                "Saved creative block sample was not restored");

        for (var item : List.of(Items.IRON_SWORD, Items.BOW, Items.WATER_BUCKET, Items.COMMAND_BLOCK)) {
            var unsupported = new ItemStack(item);
            test.assertTrue(!InteractionStock.supportedItem(unsupported) && !restored.interactionSample(unsupported)
                            && restored.interactionSample().is(Items.GLASS), "An unsupported item became an activatable sample or erased the prior selection");
        }
        var unloaded = restored.save();
        unloaded.putString("InteractionBlockSample", "missing_fixture:shared_block");
        var unavailable = VirtualModule.load(unloaded);
        test.assertTrue(unavailable.interactionSampleUnavailable() && unavailable.interactionSample().isEmpty()
                        && unavailable.save().getString("InteractionBlockSample").equals("missing_fixture:shared_block"),
                "Missing mod's sample did not stay unavailable and portable");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_door")
    public static void NativeDoorWritesBothHalvesForOneItemAndBothRollBackOnDenial(GameTestHelper test) {
        verifyDoor(test, fixture(test, SableLife.REDSTONE_CORE.get(), false), false);
        verifyDoor(test, fixture(test, SableLife.HEART.get(), true), true);
        test.succeed();
    }

    private static void verifyDoor(GameTestHelper test, Fixture fixture, boolean sample) {
        var level = test.getLevel();
        var lower = fixture.place();
        var upper = lower.above();
        level.setBlockAndUpdate(lower.below(), Blocks.STONE.defaultBlockState());
        fixture.module().edit(USE_ITEM, 1, "");
        supply(fixture, sample, new ItemStack(Items.OAK_DOOR, 2));

        var cancelCount = new AtomicInteger();
        Consumer<BlockEvent.EntityMultiPlaceEvent> denyDoor = event -> {
            if (!(event.getEntity() instanceof FakePlayer) || !event.getPos().equals(lower)) return;
            var cells = event.getReplacedBlockSnapshots().stream().map(snapshot -> snapshot.getPos()).toList();
            if (cells.contains(lower) && cells.contains(upper)) cancelCount.incrementAndGet();
            event.setCanceled(true);
        };
        withDenial(BlockEvent.EntityMultiPlaceEvent.class, EventPriority.LOWEST, denyDoor, () -> pulse(fixture));
        test.assertTrue(cancelCount.get() == 1 && level.isEmptyBlock(lower) && level.isEmptyBlock(upper)
                        && stock(fixture, sample).getCount() == (sample ? 1 : 2),
                "Late native multi-place cancellation did not include both door halves, roll both back, or preserve the door slot");

        pulse(fixture);
        var bottom = level.getBlockState(lower);
        var top = level.getBlockState(upper);
        test.assertTrue(bottom.is(Blocks.OAK_DOOR) && bottom.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                        && top.is(Blocks.OAK_DOOR) && top.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                        && stock(fixture, sample).getCount() == 1,
                "Native door placement did not settle both halves for exactly one item use");
        if (fixture.structure()) {
            var owner = fixture.core().creatureId();
            var ownership = BodyOwnership.get(level);
            test.assertTrue(owner.equals(ownership.owner(lower)) && owner.equals(ownership.owner(upper)),
                    "A successful multi-block body placement did not assign ownership to both halves");
        }
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_late_body_cancel")
    public static void LatePlaceEventVetoDoesNotLeaveAProtectedBlockOnTheBody(GameTestHelper test) {
        var fixture = fixture(test, SableLife.HEART.get(), true);
        var level = test.getLevel();
        var ownership = BodyOwnership.get(level);
        fixture.module().edit(USE_ITEM, 1, "");
        supply(fixture, true, new ItemStack(Items.GLASS));
        test.assertTrue(BodyProtection.locked(level, fixture.support()), "Fixture does not have active body protection");
        var cancellations = new AtomicInteger();
        Consumer<BlockEvent.EntityPlaceEvent> deny = event -> {
            if (event.getEntity() instanceof FakePlayer && event.getPos().equals(fixture.place())) {
                cancellations.incrementAndGet();
                System.out.println("BLOCK_INTERACTION_LATE_BODY_VETO destinationOwner=" + ownership.owner(fixture.place()));
                event.setCanceled(true);
            }
        };
        withDenial(BlockEvent.EntityPlaceEvent.class, EventPriority.LOWEST, deny, () -> pulse(fixture));
        test.assertTrue(cancellations.get() == 1 && level.isEmptyBlock(fixture.place())
                        && ownership.owner(fixture.place()) == null && stock(fixture, true).getCount() == 1,
                "Late cancelled placement left a block, rebound ownership, or spent the sample on the active body");
        pulse(fixture);
        test.assertTrue(level.getBlockState(fixture.place()).is(Blocks.GLASS)
                        && fixture.core().creatureId().equals(ownership.owner(fixture.place())),
                "Authorized retry did not place and bind a new block after cancelling the previous attempt");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_place_owned_replaceable")
    public static void CancellingReplacementKeepsExistingBodyOwnerAndMarker(GameTestHelper test) {
        var fixture = fixture(test, SableLife.HEART.get(), true);
        var level = test.getLevel();
        var core = fixture.core();
        var destination = fixture.place();
        var ownership = BodyOwnership.get(level);
        var author = TestActors.creative(level);
        test.assertTrue(core.editCore(author, "breaking", 1, "") && core.allowBreaking(), "Could not allow fixture replacements");
        level.setBlockAndUpdate(destination.below(), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(destination, Blocks.SNOW.defaultBlockState());
        BodyProtection.recordPlacement(level, destination);
        test.assertTrue(level.getBlockState(destination).is(Blocks.SNOW)
                        && core.creatureId().equals(ownership.owner(destination)), "The fixture did not own its replaceable snow");
        var watched = core.modules().add("sensor");
        watched.edit("enabled", 0, "");
        watched.anchors(List.of(ModuleAnchor.create(core, destination, Direction.UP)));
        fixture.module().edit(USE_ITEM, 1, "");
        supply(fixture, true, new ItemStack(Items.GLASS));

        var cancellations = new AtomicInteger();
        Consumer<BlockEvent.EntityPlaceEvent> deny = event -> {
            if (event.getEntity() instanceof FakePlayer && event.getPos().equals(destination)) {
                cancellations.incrementAndGet();
                event.setCanceled(true);
            }
        };
        withDenial(BlockEvent.EntityPlaceEvent.class, EventPriority.LOWEST, deny, () -> pulse(fixture));
        System.out.println("BLOCK_INTERACTION_REPLACEABLE_VETO state=" + level.getBlockState(destination)
                + " owner=" + ownership.owner(destination) + " invalidated=" + watched.invalidated());
        test.assertTrue(cancellations.get() == 1 && level.getBlockState(destination).is(Blocks.SNOW)
                        && core.creatureId().equals(ownership.owner(destination)) && !watched.invalidated(),
                "Cancelled replacement of an owned snow layer lost its block, ownership, or existing module marker");

        pulse(fixture);
        test.assertTrue(level.getBlockState(destination).is(Blocks.GLASS)
                        && core.creatureId().equals(ownership.owner(destination)) && watched.invalidated(),
                "Successful replacement did not bind the new block and invalidate the old block's marker");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "block_interaction_item_dye_datapack_sign")
    public static void TestDatapackCanOptVanillaSignIntoNativeDyeUse(GameTestHelper test) {
        var fixture = fixture(test, SableLife.REDSTONE_CORE.get(), false);
        var level = test.getLevel();
        var pos = fixture.support();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.OAK_SIGN.defaultBlockState());
        var sign = (SignBlockEntity) level.getBlockEntity(pos);
        var line = Component.literal("Dye test");
        sign.setText(sign.getFrontText().setMessage(0, line), true);
        sign.setText(sign.getBackText().setMessage(0, line), false);

        fixture.module().edit(USE_ITEM, 1, "");
        supply(fixture, false, new ItemStack(Items.RED_DYE, 2));
        pulse(fixture);
        test.assertTrue((sign.getFrontText().getColor() == DyeColor.RED || sign.getBackText().getColor() == DyeColor.RED)
                        && stock(fixture, false).getCount() == 1, "Test tag did not admit the sign's actual dye action and native cost");
        pulse(fixture);
        test.assertTrue(stock(fixture, false).getCount() == 1, "The already-red sign spent another dye");
        test.succeed();
    }

    private static <T extends net.neoforged.bus.api.Event> void withDenial(Class<T> type, EventPriority priority,
                                                                        Consumer<T> listener, Runnable attempt) {
        NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
        try {
            attempt.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    private static void verifyPlacement(GameTestHelper test, Fixture fixture, boolean sample) {
        var level = test.getLevel();
        var context = fixture.core().getBlockState().getBlock() + (fixture.structure() ? " body" : " world");
        test.assertTrue(fixture.module().value(USE_ITEM) == 0, "Held-item mode no longer defaults Off for " + context);
        supply(fixture, sample, new ItemStack(Items.GLASS, 2));
        pulse(fixture);
        test.assertTrue(level.isEmptyBlock(fixture.place()), "Default-Off interaction placed a held block in " + context);

        test.assertTrue(fixture.module().edit(USE_ITEM, 1, ""), "Could not enable held item placement in " + context);
        pulse(fixture);
        test.assertTrue(level.getBlockState(fixture.place()).is(Blocks.GLASS)
                        && level.getBlockState(fixture.support()).is(Blocks.IRON_BLOCK)
                        && level.isEmptyBlock(fixture.support().relative(fixture.face().getOpposite()))
                        && stock(fixture, sample).getCount() == 1,
                "Placement did not use just the marked face or changed the wrong amount of stock in " + context);

        pulse(fixture);
        test.assertTrue(level.getBlockState(fixture.place()).is(Blocks.GLASS) && stock(fixture, sample).getCount() == 1,
                "Trying to place into an occupied cell overwrote it or lost stock in " + context);

        clearFixtureDestination(test, fixture);
        pulse(fixture);
        test.assertTrue(level.getBlockState(fixture.place()).is(Blocks.GLASS)
                        && stock(fixture, sample).getCount() == (sample ? 1 : 0),
                "Successful retry did not settle the sample or consume one block in " + context);

        clearFixtureDestination(test, fixture);
        if (sample) supply(fixture, true, ItemStack.EMPTY);
        pulse(fixture);
        test.assertTrue(level.isEmptyBlock(fixture.place()), "An empty held slot still placed a block in " + context);

        if (fixture.structure() && !fixture.core().isControlCore()) verifyManualProtection(test, fixture);
        System.out.println("BLOCK_INTERACTION_NATIVE_PLACEMENT_PASS " + context + " stockOrSample=" + (sample ? "sample" : "inventory"));
    }

    private static void clearFixtureDestination(GameTestHelper test, Fixture fixture) {
        var level = test.getLevel();
        var destination = fixture.place();
        var previous = BodyProtection.AUTHOR_BREAK.get();
        BodyProtection.AUTHOR_BREAK.set(destination);
        try {
            test.assertTrue(level.removeBlock(destination, false) && level.isEmptyBlock(destination),
                    "Fixture could not clear its previously placed block");
        } finally {
            if (previous == null) BodyProtection.AUTHOR_BREAK.remove();
            else BodyProtection.AUTHOR_BREAK.set(previous);
        }
    }

    private static void verifyManualProtection(GameTestHelper test, Fixture fixture) {
        var player = TestActors.creative(test.getLevel());
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS));
        var face = fixture.face();
        var hit = fixture.support().getCenter().add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5));
        var event = CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, fixture.support(),
                new BlockHitResult(hit, face, fixture.support(), false));
        test.assertTrue(event.isCanceled() || event.getUseItem() == TriState.FALSE,
                "The module's own-body placement permission leaked to a normal survival click");
    }

    private static void supply(Fixture fixture, boolean sample, ItemStack stack) {
        if (sample) fixture.module().interactionSample(stack);
        else fixture.core().interactionStock().set(fixture.module().id(), stack);
    }

    private static ItemStack stock(Fixture fixture, boolean sample) {
        return sample ? fixture.module().interactionSample() : fixture.core().interactionStock().get(fixture.module().id());
    }

    private static void pulse(Fixture fixture) {
        fixture.core().modules().clearRuntime();
        fixture.core().modules().tick(fixture.core());
    }

    private record Fixture(HeartBlockEntity core, VirtualModule module, BlockPos support, BlockPos place,
                           Direction face, boolean structure) {}

    private static Fixture fixture(GameTestHelper test, Block coreBlock, boolean structure) {
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(2, structure ? 16 : 10, 5));
        level.setBlockAndUpdate(origin, coreBlock.defaultBlockState());
        level.setBlockAndUpdate(origin.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 1, origin.getY(), origin.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, origin.east()), bounds);
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var face = structure ? Direction.NORTH : Direction.EAST;
        var mark = core.getBlockPos().east();
        var anchor = ModuleAnchor.create(core, mark, face);
        var distance = structure ? 0 : 4;
        var support = structure ? mark : BlockPos.containing(anchor.world(core, false)).relative(face, distance).north(2);
        var placement = support.relative(face);
        if (!structure) level.setBlockAndUpdate(support, Blocks.IRON_BLOCK.defaultBlockState());
        else test.assertTrue(Sable.HELPER.getContaining(level, support) == body
                        && Sable.HELPER.getContaining(level, placement) == body,
                "Placement fixture crossed a physical Sable plot boundary");
        var author = TestActors.creative(level);
        author.setPos(anchor.world(core, false));
        if (core.isSurvivalCore()) test.assertTrue(core.depositSurvivalTokens(author, new ItemStack(Items.NETHERITE_INGOT, 3)),
                "Native life core fixture could not acquire activation energy");
        if (!core.isControlCore()) core.tryActivate(author);
        test.assertTrue(core.operational(), "Placement fixture core was not operational");
        var module = core.modules().add("block_interaction");
        module.anchors(List.of(anchor));
        module.edit("startDistance", distance, "");
        module.edit("interactionSpace", structure ? 1 : 0, "");
        module.edit("interactionOffsetZ", structure ? 0 : -2, "");
        return new Fixture(core, module, support, placement, face, structure);
    }
}
