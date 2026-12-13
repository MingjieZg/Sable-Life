package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.heart.ManualFootProtection;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.module.LinearMovementGeometry;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.ModuleNetworking;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("sablelife_terrain_tests")
@PrefixGameTestTemplate(false)
public final class ManualFootProtectionGameTests {
    private record Fixture(HeartBlockEntity core, Player author, HeartSettingsMenu menu, BlockPos world) {}

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void MarkSaveReloadAndRemoveFootProtectionArea(GameTestHelper test) {
        var f = fixture(test);
        var terrain = f.core.terrainSettings();
        var before = f.core.saveWithoutMetadata(test.getLevel().registryAccess());
        test.assertTrue(terrain.floor() && terrain.footAreas().isEmpty(), "Legacy core did not default to automatic floor protection");
        var visitor = TestActors.creative(test.getLevel());
        visitor.setGameMode(GameType.SPECTATOR);
        visitor.setPos(f.author.position());
        var visitorMenu = new HeartSettingsMenu(2, visitor.getInventory(), f.core, 5);
        test.assertTrue(!action(test, visitorMenu, visitor, ManualFootProtection.MARK, ""), "Spectator could mark a foot area");
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.MARK, "extra"), "Unexpected marker payload was accepted");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, ""), "Authorized editor could not mark foot area");
        var point = f.core.getBlockPos();
        clickFace(f, point, 7);
        test.assertTrue(terrain.footAreas().isEmpty() && MarkingSessions.isMarking(f.author), "An out-of-reach click changed the area");
        clickFace(f, point, 2);
        test.assertTrue(terrain.footAreas().size() == 1 && !MarkingSessions.isMarking(f.author), "A single in-reach click did not finish marking");
        var area = terrain.footAreas().getFirst();
        var id = area.id();
        test.assertTrue(area.first().equals(area.second()), "Single point saved distinct corners");
        test.assertTrue(f.author.containerMenu instanceof HeartSettingsMenu opened && opened.snapshot().hasUUID("FootAreaEditor")
                && opened.snapshot().getUUID("FootAreaEditor").equals(id), "Marking did not reopen the new area's editor");
        test.assertTrue(!MarkingSessions.select(f.author, point, Direction.DOWN) && terrain.footAreas().size() == 1,
                "Completed marking session accepted another click");
        var marked = f.core.saveWithoutMetadata(test.getLevel().registryAccess());
        f.core.loadWithComponents(marked, test.getLevel().registryAccess());
        test.assertTrue(terrain.footAreas().size() == 1 && terrain.footAreas().getFirst().id().equals(id)
                && !ManualFootProtection.capture(f.core).isEmpty(), "Saved foot area or attachment was lost after reload");
        test.assertTrue(!f.core.copyConfiguration().getCompound("TerrainBreaking").contains(ManualFootProtection.AREAS_TAG), "Portable settings kept physical marks");
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.REMOVE, id + "x"), "Oversized zone ID was accepted");
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.REMOVE, UUID.randomUUID().toString()), "Stale zone ID removed an area");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.REMOVE, id.toString()), "Authorized editor could not remove the area");
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.REMOVE, id.toString()), "Repeated removal was accepted");
        f.core.loadWithComponents(before, test.getLevel().registryAccess());
        test.assertTrue(terrain.floor() && terrain.enabled() && terrain.footAreas().isEmpty(), "Legacy reload altered terrain settings");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void EditFootNameAndDimensionsAndRemarkWithoutLosingSettings(GameTestHelper test) {
        var f = fixture(test);
        var terrain = f.core.terrainSettings();
        var anchor = f.core.getBlockPos();
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                && MarkingSessions.select(f.author, anchor, Direction.DOWN), "Could not mark area for resizing");
        var original = terrain.footAreas().getFirst();
        var id = original.id();
        var center = ManualFootProtection.capture(f.core).getFirst().volume().center();
        var name = "右前脚 " + "a".repeat(36);
        test.assertTrue(name.length() == ManualFootProtection.NAME_LIMIT, "Name fixture is not exactly at the input limit");
        var edit = id + "|1.25|0.25|16|" + name;
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE, edit), "Valid rename and XYZ update was rejected");
        var updated = terrain.footAreas().getFirst();
        test.assertTrue(updated.id().equals(id) && updated.first().equals(original.first()) && updated.second().equals(original.second())
                && updated.name().equals(name) && updated.sizeX() == 1.25 && updated.sizeY() == .25 && updated.sizeZ() == 16,
                "Saving dimensions or name changed the marker or stored different settings");
        var volume = ManualFootProtection.capture(f.core).getFirst().volume();
        test.assertTrue(volume.center().distanceToSqr(center) < 1e-12 && volume.bounds().getXsize() == 1.25
                && volume.bounds().getYsize() == .75 && volume.bounds().getZsize() == 16,
                "XYZ resize moved the center or lost the extra half-block sole reach");

        var spectator = TestActors.creative(test.getLevel());
        spectator.setPos(f.author.position());
        spectator.setGameMode(GameType.SPECTATOR);
        var visitorMenu = new HeartSettingsMenu(2, spectator.getInventory(), f.core, 5);
        test.assertTrue(!action(test, visitorMenu, spectator, ManualFootProtection.SAVE, id + "|2|2|2|Unauthorized"),
                "A spectator could change foot settings");
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.SAVE, edit + "a"), "A 41-character foot name was accepted");
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.SAVE, UUID.randomUUID() + "|2|2|2|Stale"),
                "A stale zone ID was accepted for editing");
        for (var size : List.of("0.2499", "16.0001", "Infinity", "NaN", "invalid")) {
            test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.SAVE, id + "|2|3|" + size + "|Broken"),
                    "An invalid dimension was accepted: " + size);
        }
        test.assertTrue(terrain.footAreas().getFirst().equals(updated), "A rejected edit partially updated the stored name or dimensions");
        assertSaveCodecLimit(test, f.menu, id);

        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, id.toString()), "Existing area could not be re-marked");
        clickFace(f, anchor.above(), 2);
        test.assertTrue(terrain.footAreas().size() == 1 && !MarkingSessions.isMarking(f.author), "Re-mark created an extra area or kept the session open");
        var remarked = terrain.footAreas().getFirst();
        test.assertTrue(remarked.id().equals(id) && remarked.name().equals(name) && remarked.sizeX() == updated.sizeX()
                && remarked.sizeY() == updated.sizeY() && remarked.sizeZ() == updated.sizeZ() && remarked.first().equals(remarked.second())
                && remarked.first().offset().equals(updated.first().offset().above()), "Re-marking reset area identity, name, dimensions, or anchor");
        var saved = f.core.saveWithoutMetadata(test.getLevel().registryAccess());
        f.core.loadWithComponents(saved, test.getLevel().registryAccess());
        test.assertTrue(terrain.footAreas().getFirst().equals(remarked), "Exact name, dimensions, or re-marked anchor were lost on reload");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void FootPreviewsReopenTheRequestedListOrEditor(GameTestHelper test) {
        var f = fixture(test);
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                && MarkingSessions.select(f.author, f.core.getBlockPos(), Direction.DOWN), "Could not mark preview area");
        var id = f.core.terrainSettings().footAreas().getFirst().id();
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.PREVIEW, .5, id.toString())
                        && !action(test, f.menu, f.author, ManualFootProtection.PREVIEW, 1, id + "x"),
                "Invalid editor preview request was accepted");
        for (int fromEditor : new int[]{0, 1}) {
            test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.PREVIEW, fromEditor, id.toString()),
                    "Preview failed with return destination " + fromEditor);
            f.core.openLastEditor(f.author);
            test.assertTrue(f.author.containerMenu instanceof HeartSettingsMenu, "Reopen did not open core settings");
            var data = ((HeartSettingsMenu)f.author.containerMenu).snapshot();
            String expected = fromEditor == 1 ? "FootAreaEditor" : "FootAreaReveal";
            test.assertTrue(data.hasUUID(expected) && data.getUUID(expected).equals(id),
                    "Preview did not reopen its original page");
        }
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void LegacyTwoCornerAreaKeepsItsBounds(GameTestHelper test) {
        var f = fixture(test);
        var core = f.core;
        var body = LinearMovementGeometry.capture(core).getFirst().body();
        var local = core.getBlockPos();
        var offset = local.subtract(body.getPlot().getCenterBlock());
        var id = UUID.randomUUID();
        var old = new CompoundTag();
        old.putUUID("Id", id);
        old.put("First", new ModuleAnchor(body.getUniqueId(), offset, Direction.DOWN).save());
        old.put("Second", new ModuleAnchor(body.getUniqueId(), offset.above(), Direction.WEST).save());
        var oldAreas = new ListTag();
        oldAreas.add(old);
        var blockEntity = core.saveWithoutMetadata(test.getLevel().registryAccess());
        blockEntity.getCompound("TerrainBreaking").put(ManualFootProtection.AREAS_TAG, oldAreas);
        core.loadWithComponents(blockEntity, test.getLevel().registryAccess());
        var restored = core.terrainSettings().footAreas().getFirst();
        var oldVolume = ManualFootProtection.capture(core).getFirst().volume();
        var expectedCenter = body.logicalPose().transformPosition(local.getCenter().add(0, .25, 0));
        test.assertTrue(restored.id().equals(id) && !restored.wholePart() && !restored.fullProtection()
                && restored.sizeX() == 1 && restored.sizeY() == 2 && restored.sizeZ() == 1
                && oldVolume.center().distanceToSqr(expectedCenter) < 1e-12 && oldVolume.bounds().getYsize() == 2.5,
                "Migrating a legacy two-corner area changed its center or physical bounds");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE, id + "|3|2.5|4|Migrated"), "A migrated area could not be edited");
        var afterEdit = ManualFootProtection.capture(core).getFirst().volume();
        test.assertTrue(afterEdit.center().distanceToSqr(expectedCenter) < 1e-12 && afterEdit.bounds().getXsize() == 3
                && afterEdit.bounds().getYsize() == 3 && afterEdit.bounds().getZsize() == 4, "Resizing a legacy area moved its center");
        var migrated = core.saveWithoutMetadata(test.getLevel().registryAccess());
        core.loadWithComponents(migrated, test.getLevel().registryAccess());
        test.assertTrue(ManualFootProtection.capture(core).getFirst().volume().bounds().equals(afterEdit.bounds())
                && core.terrainSettings().footAreas().getFirst().name().equals("Migrated"), "Resaving migrated geometry changed its meaning");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void MarkedEmbeddedFootPreservesOnlyTheChosenArea(GameTestHelper test) {
        var f = fixture(test);
        var level = test.getLevel();
        var floor = f.world.below();
        var nextFloor = floor.east();
        var wall = f.world.east().above();
        var corner = f.core.getBlockPos();
        test.assertTrue(LinearMovementGeometry.move(level, LinearMovementGeometry.capture(f.core), new Vec3(0, -.7, 0)),
                "Could not position embedded foot");
        // This case starts inside terrain and has no earlier landing from above.
        LinearMovementGeometry.capture(f.core).forEach(body -> body.body().updateLastPose());
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        f.core.terrainBreaker().advance(f.core, LinearMovementGeometry.capture(f.core), Vec3.ZERO);
        test.assertTrue(level.getBlockState(floor).isAir(), "Deep embedded case did not exercise manual protection");

        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                        && MarkingSessions.select(f.author, corner, Direction.DOWN), "Could not mark the embedded foot");
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(nextFloor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        f.core.terrainBreaker().advance(f.core, LinearMovementGeometry.capture(f.core), new Vec3(.2, 0, 0));
        test.assertTrue(level.getBlockState(floor).is(Blocks.STONE), "Marked zone did not protect its deeply embedded floor block");
        test.assertTrue(level.getBlockState(nextFloor).is(Blocks.STONE), "Marked zone did not protect the next tile swept by an embedded foot");
        test.assertTrue(level.getBlockState(wall).isAir(), "Marked zone protected the adjacent unmarked wall");

        f.core.terrainSettings().edit("crushFloor", 0, "");
        f.core.terrainBreaker().advance(f.core, LinearMovementGeometry.capture(f.core), Vec3.ZERO);
        test.assertTrue(level.getBlockState(floor).isAir() && f.core.terrainSettings().footAreas().size() == 1,
                "Disabling floor protection kept breaking disabled or deleted a stored area");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void WholePartProtectsContactPastTheBoxAndRetainsItsSettings(GameTestHelper test) {
        var f = fixture(test);
        var level = test.getLevel();
        var terrain = f.core.terrainSettings();
        var anchor = f.core.getBlockPos();
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                && MarkingSessions.select(f.author, anchor, Direction.DOWN), "Could not mark part for whole-part protection");
        var original = terrain.footAreas().getFirst();
        var id = original.id();
        var update = id + "|1.25|0.5|3|Front | heel";
        test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, .5, update)
                && terrain.footAreas().getFirst().equals(original), "Invalid mode value changed the area");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 1, update), "Could not save whole-part mode");
        var selected = terrain.footAreas().getFirst();
        test.assertTrue(selected.wholePart() && selected.name().equals("Front | heel") && selected.sizeX() == 1.25
                && selected.sizeY() == .5 && selected.sizeZ() == 3, "Mode edit lost dimensions or a separator in the name");
        var coverage = ManualFootProtection.captureCoverage(f.core);
        test.assertTrue(coverage.frames().isEmpty() && coverage.wholeParts().keySet().equals(java.util.Set.of(selected.first().bodyId())),
                "Whole-part protection did not resolve the selected body");

        var visitor = TestActors.creative(level);
        visitor.setPos(f.author.position());
        visitor.setGameMode(GameType.SPECTATOR);
        test.assertTrue(!action(test, new HeartSettingsMenu(2, visitor.getInventory(), f.core, 5), visitor,
                ManualFootProtection.SAVE_MODE, 0, update), "A spectator could switch modes");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, id.toString())
                && MarkingSessions.select(f.author, anchor, Direction.NORTH)
                && terrain.footAreas().getFirst().wholePart(), "Re-marking reset whole-part mode");

        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE, id + "|1.25|0.5|3|Legacy rename"), "Old save action no longer works");
        test.assertTrue(terrain.footAreas().getFirst().wholePart(), "Old client renamed and disabled whole-part mode");
        var saved = f.core.saveWithoutMetadata(level.registryAccess());
        f.core.loadWithComponents(saved, level.registryAccess());
        test.assertTrue(terrain.footAreas().getFirst().wholePart() && terrain.footAreas().getFirst().name().equals("Legacy rename"),
                "Whole-part mode was not restored with the area");
        assertSaveCodecLimit(test, f.menu, id, ManualFootProtection.SAVE_MODE, 1);

        var wall = f.world.east().above();
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var move = new Vec3(.2, 0, 0);
        var bodies = LinearMovementGeometry.capture(f.core);
        f.core.terrainBreaker().advance(f.core, bodies, move);
        test.assertTrue(level.getBlockState(wall).is(Blocks.STONE), "Collision outside the box on the marked part destroyed terrain");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 0, update), "Could not restore box protection");
        test.assertTrue(ManualFootProtection.captureCoverage(f.core).wholeParts().isEmpty()
                && ManualFootProtection.capture(f.core).getFirst().volume().bounds().getZsize() == 3,
                "Leaving whole-part mode did not restore the original box dimensions");
        f.core.terrainBreaker().advance(f.core, bodies, move);
        test.assertTrue(level.getBlockState(wall).isAir(), "Box mode still protected the high wall outside its area");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void CompleteProtectionRetainsTerrainAndDecorationsWithAutomaticSupportOff(GameTestHelper test) {
        var f = fixture(test);
        var level = test.getLevel();
        var terrain = f.core.terrainSettings();
        var point = f.core.getBlockPos();
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                && MarkingSessions.select(f.author, point, Direction.DOWN), "Could not mark part for complete protection");
        var original = terrain.footAreas().getFirst();
        var id = original.id();
        var update = id + "|1.25|0.5|3|Complete foot";
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 1, update), "Could not save legacy whole-part mode");
        var legacy = f.core.saveWithoutMetadata(level.registryAccess());
        var savedArea = legacy.getCompound("TerrainBreaking").getList(ManualFootProtection.AREAS_TAG, 10).getCompound(0);
        test.assertTrue(!savedArea.contains("FullProtection"), "Standard whole mode unexpectedly persisted a complete flag");
        f.core.loadWithComponents(legacy, level.registryAccess());
        test.assertTrue(terrain.footAreas().getFirst().wholePart() && !terrain.footAreas().getFirst().fullProtection(),
                "Older whole marker silently became complete");

        var wall = f.world.east().above();
        var plant = f.world.west().above();
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(plant.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(plant, Blocks.DANDELION.defaultBlockState());
        var bodies = LinearMovementGeometry.capture(f.core);
        f.core.terrainBreaker().advance(f.core, bodies, new Vec3(.2, 0, 0));
        f.core.terrainBreaker().advance(f.core, bodies, new Vec3(-.8, 0, 0));
        test.assertTrue(level.getBlockState(wall).is(Blocks.STONE) && level.getBlockState(plant).isAir(),
                "Standard whole mode should keep its former solid-only behavior");

        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 2, update), "Could not save complete mode");
        for (double invalid : new double[]{-1, 1.5, 3, Double.NaN}) {
            test.assertTrue(!action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, invalid, update), "An invalid mode was accepted");
        }
        var visitor = TestActors.creative(level);
        visitor.setPos(f.author.position());
        visitor.setGameMode(GameType.SPECTATOR);
        test.assertTrue(!action(test, new HeartSettingsMenu(2, visitor.getInventory(), f.core, 5), visitor,
                ManualFootProtection.SAVE_MODE, 2, update), "A spectator could enable complete protection");
        assertSaveCodecLimit(test, f.menu, id, ManualFootProtection.SAVE_MODE, 2);
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE, id + "|1.25|0.5|3|Legacy rename")
                && action(test, f.menu, f.author, ManualFootProtection.MARK, id.toString())
                && MarkingSessions.select(f.author, point, Direction.NORTH), "Could not edit and re-mark a fully protected part");
        var remarked = terrain.footAreas().getFirst();
        test.assertTrue(remarked.fullProtection() && remarked.name().equals("Legacy rename"), "Re-marking or the legacy save cleared the complete flag");
        terrain.edit("crushFloor", 0, "");
        f.core.loadWithComponents(f.core.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        test.assertTrue(terrain.footAreas().getFirst().equals(remarked)
                && ManualFootProtection.captureCoverage(f.core).fullyProtectedParts().equals(Set.of(original.first().bodyId())),
                "Complete coverage was lost on reload or disabled by automatic support Off");

        level.setBlockAndUpdate(plant, Blocks.DANDELION.defaultBlockState());
        test.assertTrue(!f.core.terrainBreaker().advance(f.core, bodies, new Vec3(.2, 0, 0))
                && !f.core.terrainBreaker().advance(f.core, bodies, new Vec3(-.8, 0, 0))
                && level.getBlockState(wall).is(Blocks.STONE) && level.getBlockState(plant).is(Blocks.DANDELION),
                "A fully protected part broke terrain or decoration or armed a pending break");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 0, update), "Could not turn the parent mode off");
        test.assertTrue(!terrain.footAreas().getFirst().fullProtection(), "Box mode kept the complete flag");
        f.core.terrainBreaker().advance(f.core, bodies, new Vec3(.2, 0, 0));
        test.assertTrue(level.getBlockState(wall).isAir(), "The fully protected part did not resume breaking after the parent mode was turned off");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void CompleteProtectionPreservesSharedContactsAndAllowsOtherBodyToBreakItsOwnWall(GameTestHelper test)
            throws ReflectiveOperationException {
        var f = fixture(test);
        var level = test.getLevel();
        var root = LinearMovementGeometry.capture(f.core).getFirst().body();
        var joint = f.core.getBlockPos().west(2);
        var bearing = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("simulated", "swivel_bearing"));
        test.assertTrue(bearing != Blocks.AIR, "Native swivel fixture dependency missing");
        level.setBlockAndUpdate(joint.east(), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(joint, bearing.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(joint.above(), Blocks.IRON_BLOCK.defaultBlockState());
        var controller = level.getBlockEntity(joint);
        controller.getClass().getMethod("assemble").invoke(controller);
        var bodies = LinearMovementGeometry.capture(f.core);
        test.assertTrue(bodies.size() == 2, "The unprotected body must be connected to the same core");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                && MarkingSessions.select(f.author, f.core.getBlockPos(), Direction.DOWN), "Could not mark the protected body");
        var id = f.core.terrainSettings().footAreas().getFirst().id();
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 2, id + "|1|1|1|Protected part"),
                "Could not set complete protection");
        f.core.terrainSettings().edit("crushFloor", 0, "");

        var otherBody = bodies.stream().filter(body -> body.body() != root).toList();
        var commonPlant = f.world.above();
        var wall = BlockPos.containing(otherBody.getFirst().box().getCenter()).south(2);
        level.setBlockAndUpdate(commonPlant.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(commonPlant, Blocks.DANDELION.defaultBlockState());
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var towardsPlant = new Vec3(1.8, 0, 0);
        f.core.terrainBreaker().advance(f.core, otherBody, towardsPlant);
        test.assertTrue(level.getBlockState(commonPlant).is(Blocks.DANDELION),
                "An overlapping unprotected part destroyed a decoration in contact with the protected part");
        f.core.terrainBreaker().advance(f.core, otherBody, new Vec3(0, 0, 1.25));
        test.assertTrue(level.getBlockState(wall).isAir(), "The complete flag disabled the unmarked body's separate collision");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.SAVE_MODE, 1, id + "|1|1|1|Protected part"),
                "Could not restore standard mode");
        f.core.terrainBreaker().advance(f.core, otherBody, towardsPlant);
        test.assertTrue(level.getBlockState(commonPlant).isAir(), "Fixture could not reproduce an unprotected shared contact");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "manual_foot_areas")
    public static void ThirtySecondAreaCanBeMarkedAndSavedButThirtyThirdIsRejected(GameTestHelper test) {
        var f = fixture(test);
        var terrain = f.core.terrainSettings();
        var actual = ModuleAnchor.create(f.core, f.core.getBlockPos(), Direction.DOWN);
        test.assertTrue(actual != null, "No mounted area anchor for the limit fixture");
        var oldAreas = new ListTag();
        for (int i = 1; i < 32; i++) {
            var mark = new ModuleAnchor(actual.bodyId(), actual.offset().east(i), actual.face());
            oldAreas.add(new ManualFootProtection.Area(UUID.randomUUID(), mark, mark).save());
        }
        var old = f.core.saveWithoutMetadata(test.getLevel().registryAccess());
        old.getCompound("TerrainBreaking").put(ManualFootProtection.AREAS_TAG, oldAreas);
        f.core.loadWithComponents(old, test.getLevel().registryAccess());
        test.assertTrue(terrain.footAreas().size() == 31, "The new area limit still discarded configurations above eight");
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, "")
                && MarkingSessions.select(f.author, f.core.getBlockPos(), Direction.DOWN), "The 32nd area could not be marked");
        test.assertTrue(terrain.footAreas().size() == 32 && !action(test, f.menu, f.author, ManualFootProtection.MARK, ""),
                "The server allowed a 33rd area or didn't retain all 32");
        var id = terrain.footAreas().getLast().id();
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, id.toString())
                && MarkingSessions.select(f.author, f.core.getBlockPos().above(), Direction.DOWN), "Re-marking was blocked at the area limit");

        var saved = f.core.saveWithoutMetadata(test.getLevel().registryAccess());
        var areas = saved.getCompound("TerrainBreaking").getList(ManualFootProtection.AREAS_TAG, 10);
        test.assertTrue(areas.size() == 32, "Serialized list lost valid areas");
        var overflow = new ModuleAnchor(actual.bodyId(), actual.offset().east(33), actual.face());
        areas.add(new ManualFootProtection.Area(UUID.randomUUID(), overflow, overflow).save());
        f.core.loadWithComponents(saved, test.getLevel().registryAccess());
        test.assertTrue(terrain.footAreas().size() == 32 && terrain.footAreas().getLast().id().equals(id),
                "Reloading an oversized list replaced or discarded a valid area");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "step_assist_parts")
    public static void StepPartImportMarkPreviewAndReload(GameTestHelper test) {
        var f = fixture(test);
        var heart = f.core;
        test.assertTrue(action(test, f.menu, f.author, ManualFootProtection.MARK, ""), "Foot area");
        clickFace(f, heart.getBlockPos(), 2);
        var m = heart.modules().add(VirtualModule.STEP_ASSIST);
        test.assertTrue(m.edit("stepScope", 1, ""), "Step scope");
        var legacy = m.save();
        legacy.getCompound("Settings").remove("stepLift");
        legacy.getCompound("Settings").remove("stepExtra");
        var oldModule = VirtualModule.load(legacy);
        test.assertTrue(oldModule.value("stepExtra") == .035 && VirtualModule.load(oldModule.save()).value("stepExtra") == .035,
                "Old step clearance changed after reload");
        test.assertTrue(!oldModule.edit("stepExtra", Double.NaN, "") && oldModule.value("stepExtra") == .035,
                "Invalid extra lift value changed the setting");
        test.assertTrue(oldModule.edit("stepExtra", 1.5, "") && oldModule.value("stepExtra") == 1
                && oldModule.edit("stepExtra", -.1, "") && oldModule.value("stepExtra") == 0,
                "Extra lift outside the allowed range");
        test.assertTrue(oldModule.value("stepLift") == 0 && oldModule.value("stepScope") == 1, "Legacy step settings");
        heart.openDashboard(f.author);
        var menu = (HeartDashboardMenu)f.author.containerMenu;
        test.assertTrue(!step(test, f, menu, m, "import", -1, ""), "Imported while active");
        heart.resetForCreative(f.author);
        heart.openDashboard(f.author);
        menu = (HeartDashboardMenu)f.author.containerMenu;
        test.assertTrue(stepAction(test, f, menu, m, "edit", "stepLift", 1, "")
                && m.value("stepLift") == 1, "Physical mode menu edit");
        test.assertTrue(stepAction(test, f, menu, m, "edit", "stepExtra", .375, "")
                && m.value("stepExtra") == .375 && m.value("stepHeight") == 1, "Extra lift menu edit");
        int old = heart.modules().revision();
        test.assertTrue(step(test, f, menu, m, "import", -1, "") && m.anchors().size() == 1, "Import");
        test.assertTrue(!step(test, f, menu, m, "import", -1, ""), "Duplicate import");
        test.assertTrue(!menu.action(f.author, old, m.id(), "step_parts", "remove", 0, ""), "Stale revision");
        var other = TestActors.creative(test.getLevel());
        other.setGameMode(GameType.SPECTATOR);
        other.setPos(f.author.position());
        var visitor = new HeartDashboardMenu(87, other.getInventory(), heart);
        test.assertTrue(!visitor.action(other, heart.modules().revision(), m.id(), "step_parts", "remove", 0, ""), "Spectator edit");
        test.assertTrue(!visitor.action(other, heart.modules().revision(), m.id(), "edit", "stepLift", 0, "")
                && m.value("stepLift") == 1, "Spectator changed lift mode");
        String name = "脚".repeat(40);
        test.assertTrue(step(test, f, menu, m, "rename", 0, name), "Rename");
        test.assertTrue(!menu.action(f.author, heart.modules().revision(), m.id(), "step_parts", "rename", 0, name+"x"), "Long name");
        try {
            step(test, f, menu, m, "rename", 0, name+"x");
            test.fail("Oversize name encoded");
        } catch (EncoderException expected) {}
        var loaded = VirtualModule.load(m.save());
        test.assertTrue(loaded.value("stepLift") == 1 && loaded.value("stepExtra") == .375, "Lost lift settings");
        test.assertTrue(loaded.anchors().equals(m.anchors()) && loaded.stepName(m.anchors().getFirst().bodyId()).equals(name)
                && heart.terrainSettings().footAreas().getFirst().name().isEmpty(), "Independent name persistence");
        test.assertTrue(step(test, f, menu, m, "preview", 0, "") && heart.reopenLastPreview(f.author), "Preview return");
        menu = (HeartDashboardMenu)f.author.containerMenu;
        test.assertTrue(menu.snapshot().getUUID("StepPart").equals(m.anchors().getFirst().bodyId()), "Preview lost part");
        test.assertTrue(step(test, f, menu, m, "remove", 0, "") && m.anchors().isEmpty(), "Removal");
        test.assertTrue(step(test, f, menu, m, "mark", -1, ""), "Step mark");
        clickFace(f, heart.getBlockPos(), 2);
        test.assertTrue(m.anchors().size() == 1 && f.author.containerMenu instanceof HeartDashboardMenu back
                && back.snapshot().getUUID("StepModule").equals(m.id()), "Mark did not return");
        test.assertTrue(step(test, f, (HeartDashboardMenu)f.author.containerMenu, m, "mark", 0, ""), "Re-mark");
        clickFace(f, heart.getBlockPos().above(), 2);
        test.assertTrue(m.anchors().size() == 1 && m.anchors().getFirst().offset().getY() == 1, "Re-mark changed wrong row");
        var many = new java.util.ArrayList<ModuleAnchor>();
        for (int i=0; i<35; i++) many.add(new ModuleAnchor(UUID.randomUUID(), BlockPos.ZERO, Direction.NORTH));
        many.addFirst(m.anchors().getFirst());
        many.addFirst(m.anchors().getFirst());
        m.anchors(many);
        test.assertTrue(VirtualModule.load(m.save()).anchors().size() == 32 && !m.anchors().get(0).equals(m.anchors().get(1)),
                "Limit and deduplication");
        test.assertTrue(dev.sablelife.module.HeartModules.status(m, heart).equals("valid"), "Missing legs disabled connected foot");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "step_assist_distant_parts")
    public static void distantStepMarkAndRemarkReturnToTheSelectedPartOnce(GameTestHelper test) {
        var f = fixture(test);
        var heart = f.core;
        heart.resetForCreative(f.author);
        var m = heart.modules().add(VirtualModule.STEP_ASSIST);
        test.assertTrue(m.edit("stepScope", 1, ""), "Step scope");
        var home = f.author.position();
        heart.openDashboard(f.author);
        for (int row : List.of(-1, 0)) {
            var menu = (HeartDashboardMenu) f.author.containerMenu;
            test.assertTrue(step(test, f, menu, m, "mark", row, ""), "Could not begin step marking");
            f.author.setPos(home.add(18, 0, 0));
            var point = row < 0 ? heart.getBlockPos() : heart.getBlockPos().above();
            test.assertTrue(MarkingSessions.select(f.author, point, Direction.DOWN), "Step mark rejected");
            test.assertTrue(!(f.author.containerMenu instanceof HeartDashboardMenu) && !heart.reopenLastPreview(f.author),
                    "Opened the dashboard while out of range");
            f.author.setPos(home);
            heart.openLastEditor(f.author);
            var snapshot = ((HeartDashboardMenu) f.author.containerMenu).snapshot();
            test.assertTrue(snapshot.hasUUID("StepModule") && snapshot.getUUID("StepModule").equals(m.id())
                    && snapshot.hasUUID("StepPart") && snapshot.getUUID("StepPart").equals(m.anchors().getFirst().bodyId()),
                    "Lost selected step part on return");
            test.assertTrue(!heart.reopenLastPreview(f.author), "Reused the step part destination");
        }
        test.succeed();
    }

    private static boolean step(GameTestHelper test, Fixture f, HeartDashboardMenu menu, VirtualModule m, String key, int row, String text) {
        return stepAction(test, f, menu, m, "step_parts", key, row, text);
    }

    private static boolean stepAction(GameTestHelper test, Fixture f, HeartDashboardMenu menu, VirtualModule m,
                                      String operation, String key, double value, String text) {
        var packet = new ModuleNetworking.Action(menu.containerId, f.core.modules().revision(), m.id(), operation, key, value, text);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(bytes, packet);
            var decoded = ModuleNetworking.Action.CODEC.decode(bytes);
            test.assertTrue(decoded.equals(packet), "Step edit wire round trip");
            return menu.action(f.author, decoded.revision(), m.id(), decoded.operation(), decoded.key(), decoded.value(), decoded.text());
        } finally { bytes.release(); }
    }

    private static Fixture fixture(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 8, 4));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.above()), new BoundingBox3i(
                pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY() + 1, pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var player = new MenuPlayer(level);
        player.setPos(ModuleArena.corePosition(core));
        core.tryActivate(player);
        core.terrainSettings().edit("crushEnabled", 1, "");
        return new Fixture(core, player, new HeartSettingsMenu(1, player.getInventory(), core, 5), pos);
    }

    private static void clickFace(Fixture f, BlockPos point, double distance) {
        var body = LinearMovementGeometry.capture(f.core).getFirst().body();
        var face = Direction.EAST;
        var center = body.logicalPose().transformPosition(point.getCenter());
        var faceCenter = body.logicalPose().transformPosition(point.getCenter().add(.5, 0, 0));
        var eye = faceCenter.add(faceCenter.subtract(center).normalize().scale(distance));
        var look = center.subtract(eye);
        f.author.setPos(eye.subtract(0, f.author.getEyeHeight(), 0));
        f.author.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        f.author.setXRot((float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
        CommonHooks.onRightClickBlock(f.author, InteractionHand.MAIN_HAND, point, new BlockHitResult(faceCenter, face, point, false));
    }

    private static void assertSaveCodecLimit(GameTestHelper test, HeartSettingsMenu menu, UUID id) {
        assertSaveCodecLimit(test, menu, id, ManualFootProtection.SAVE, 0);
    }

    private static void assertSaveCodecLimit(GameTestHelper test, HeartSettingsMenu menu, UUID id, String key, double value) {
        var decimal = "1." + "0".repeat(22);
        var text = id + "|" + decimal + "|" + decimal + "|" + decimal + "|" + "脚".repeat(ManualFootProtection.NAME_LIMIT);
        test.assertTrue(text.length() == ManualFootProtection.SAVE_TEXT_LIMIT, "Codec fixture is not exactly at the packet limit");
        var packet = new ModuleNetworking.Action(menu.containerId, 0, new UUID(0, 0), "core", key, value, text);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(bytes, packet);
            test.assertTrue(packet.equals(ModuleNetworking.Action.CODEC.decode(bytes)), "Max-length foot edit failed wire round trip");
            var oversized = text + "x";
            bytes.clear();
            try {
                ModuleNetworking.Action.CODEC.encode(bytes, new ModuleNetworking.Action(menu.containerId, 0, packet.module(),
                        packet.operation(), packet.key(), value, oversized));
                test.fail("Oversized foot edit encoded");
            } catch (EncoderException expected) {
                // A client must use the same bound as the server.
            }
            bytes.clear();
            bytes.writeVarInt(menu.containerId);
            bytes.writeVarInt(0);
            bytes.writeUUID(packet.module());
            bytes.writeUtf(packet.operation(), 16);
            bytes.writeUtf(packet.key(), 64);
            bytes.writeDouble(value);
            bytes.writeUtf(oversized, oversized.length());
            try {
                ModuleNetworking.Action.CODEC.decode(bytes);
                test.fail("Oversized inbound foot edit decoded");
            } catch (DecoderException expected) {
                // Decode applies the same bound even to traffic bypassing the official encoder.
            }
        } finally {
            bytes.release();
        }
    }

    private static boolean action(GameTestHelper test, HeartSettingsMenu menu, Player player, String key, String text) {
        return action(test, menu, player, key, 0, text);
    }

    private static boolean action(GameTestHelper test, HeartSettingsMenu menu, Player player, String key, double value, String text) {
        var packet = new ModuleNetworking.Action(menu.containerId, 0, new UUID(0, 0), "core", key, value, text);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(bytes, packet);
            var decoded = ModuleNetworking.Action.CODEC.decode(bytes);
            test.assertTrue(decoded.equals(packet), "Foot area menu packet changed across codec");
            return menu.action(player, decoded.key(), decoded.value(), decoded.text());
        } finally {
            bytes.release();
        }
    }

    private static final class MenuPlayer extends FakePlayer {
        private int nextMenu;

        private MenuPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "FootAreaAuthor"));
            setGameMode(GameType.CREATIVE);
        }

        @Override public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> writer) {
            closeContainer();
            containerMenu = provider.createMenu(++nextMenu, getInventory(), this);
            return OptionalInt.of(nextMenu);
        }
    }
}
