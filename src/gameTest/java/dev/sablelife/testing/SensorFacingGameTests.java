package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("sablelife_sensor_facing_tests")
@PrefixGameTestTemplate(false)
public final class SensorFacingGameTests {
    @GameTest(template = "combat", batch = "sensor_facing_life")
    public static void OrdinaryCoreFollowsFarSensorTargetInsteadOfNearRearMob(GameTestHelper h) {
        sensorFollow(h, SableLife.HEART.get());
    }

    @GameTest(template = "combat", batch = "sensor_facing_control")
    public static void RedstoneCoreFollowsFarSensorTargetInsteadOfNearRearMob(GameTestHelper h) {
        sensorFollow(h, SableLife.REDSTONE_CORE.get());
    }

    @GameTest(template = "combat", batch = "sensor_facing_survival")
    public static void SurvivalCoreFollowsFarSensorTargetInsteadOfNearRearMob(GameTestHelper h) {
        sensorFollow(h, SableLife.SURVIVAL_LIFE_CORE.get());
    }

    private static void sensorFollow(GameTestHelper h, Block block) {
        var heart = fixture(h, block);
        var facing = heart.modules().add("auto_facing");
        facing.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos(), Direction.NORTH)));
        facing.edit("trigger", 0, "");
        facing.edit("facingSource", 1, "");
        facing.edit("facingRange", 1, "");
        var front = sensor(heart, Direction.NORTH);
        var rear = sensor(heart, Direction.SOUTH);
        facing.facingSensor(front.id());
        var author = TestActors.creative(h.getLevel());
        author.setPos(SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter()));
        if (heart.isSurvivalCore()) heart.depositSurvivalTokens(author,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COPPER_INGOT, 10));
        heart.tryActivate(author);
        h.assertTrue(heart.operational(), "Core did not activate");
        var pivot = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var far = EntityType.COW.create(h.getLevel());
        far.setNoAi(true); far.setNoGravity(true); far.setPos(pivot.add(0, -far.getBbHeight() / 2, -20)); h.getLevel().addFreshEntity(far);
        var near = EntityType.COW.create(h.getLevel());
        near.setNoAi(true); near.setNoGravity(true); near.setPos(pivot.add(0, -near.getBbHeight() / 2, 3)); h.getLevel().addFreshEntity(near);
        try {
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == far,
                    "Auto facing ignored its sensor or applied its independent type/range");
            facing.facingSensor(rear.id());
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == near, "Wrong sensor was followed");
            facing.facingSensor(front.id());
            front.edit("sensorInvert", 1, ""); heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == far, "Inversion discarded a detected target");
            front.edit("enabled", 0, "");
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Disabled sensor gave a target");
            front.edit("enabled", 1, ""); front.edit("trigger", 2, ""); heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Untriggered sensor gave a target");
            front.edit("trigger", 0, ""); far.discard(); heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Lost target fell back to the rear mob");
            heart.modules().remove(front.id());
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Deleted sensor redirected the binding");
            facing.facingSensor(UUID.randomUUID());
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Foreign sensor ID was accepted");
            h.succeed();
        } finally { far.discard(); near.discard(); }
    }

    @GameTest(template = "combat", batch = "sensor_facing_binding")
    public static void BindingUsesCodecAndSurvivesRenameReorderSaveCopyAndPreset(GameTestHelper h) {
        var heart = fixture(h, SableLife.SURVIVAL_LIFE_CORE.get());
        var player = TestActors.creative(h.getLevel());
        player.setPos(SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter()));
        var facing = heart.modules().add("auto_facing");
        var sensor = sensor(heart, Direction.NORTH);
        facing.anchors(sensor.anchors());
        var unrelated = heart.modules().add("auto_facing");
        var menu = new HeartDashboardMenu(1, player.getInventory(), heart);
        var request = new ModuleNetworking.Action(1, heart.modules().revision(), facing.id(), "edit", "facingSensor", 2, "");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, request);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(decoded.equals(request) && menu.action(player, decoded.revision(), decoded.module(), decoded.operation(), decoded.key(),
                    decoded.value(), decoded.text()), "Encoded binding request failed");
        } finally { buffer.release(); }
        h.assertTrue(sensor.id().equals(facing.facingSensorId()), "Binding used a different sensor");
        h.assertTrue(!menu.action(player, request.revision(), facing.id(), "edit", "facingSensor", 0, ""), "Repeated stale request changed binding");
        for (double value : new double[]{-1, .5, 4, Double.NaN, Double.POSITIVE_INFINITY})
            h.assertTrue(!menu.action(player, heart.modules().revision(), facing.id(), "edit", "facingSensor", value, ""), "Invalid index accepted");
        h.assertTrue(!menu.action(player, heart.modules().revision(), facing.id(), "edit", "facingSensor", 3, ""), "Non-sensor was accepted");
        h.assertTrue(!menu.action(player, heart.modules().revision(), unrelated.id(), "edit", "facingSensor", 2, "unexpected"), "Unexpected text accepted");
        sensor.edit("name", 0, "Front lookout"); heart.modules().reorder(sensor.id(), -1);
        facing.edit("facingSource", 1, "");
        var saved = VirtualModule.load(facing.save());
        h.assertTrue(sensor.id().equals(saved.facingSensorId()) && saved.value("facingSource") == 1, "Binding changed on reload/reorder");
        var preview = InspectionSnapshot.capture(UUID.randomUUID(), heart, false).rows().stream()
                .filter(row -> row.id().equals(facing.id())).findFirst().orElseThrow();
        h.assertTrue(preview.pieces().stream().noneMatch(piece -> piece.shape() == InspectionSnapshot.Shape.RING),
                "Sensor mode preview retained the unused self-targeting range");
        h.assertTrue(sensor.id().equals(heart.modules().copy(facing.id()).facingSensorId()), "Local duplication lost sensor binding");
        var preset = ModulePreset.create(facing.save());
        h.assertTrue(preset.facingSensorId() == null && preset.value("facingSource") == 1, "Portable preset retained foreign sensor ID");
        var old = facing.save(); old.getCompound("Settings").remove("facingSource"); old.getCompound("Settings").remove("FacingSensorId");
        var legacy = VirtualModule.load(old);
        h.assertTrue(legacy.value("facingSource") == 0 && legacy.facingSensorId() == null, "Old modules changed targeting defaults");
        var configuration = heart.copyConfiguration();
        h.assertTrue(heart.pasteConfiguration(player, configuration), "Configuration paste failed");
        var copiedSensor = heart.modules().all().stream().filter(m -> m.type().equals("sensor")).findFirst().orElseThrow();
        h.assertTrue(!copiedSensor.id().equals(sensor.id()) && heart.modules().all().stream().filter(m -> m.type().equals("auto_facing")
                && m.value("facingSource") == 1).allMatch(m -> copiedSensor.id().equals(m.facingSensorId())), "Configuration copy did not remap sensor binding");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var permitted = new HeartDashboardMenu(2, player.getInventory(), heart);
        var copiedFacing = heart.modules().all().stream().filter(m -> m.type().equals("auto_facing")).findFirst().orElseThrow();
        h.assertTrue(permitted.action(player, heart.modules().revision(), copiedFacing.id(), "edit", "facingSensor", 1, ""), "Survival player could not bind a Survival Core sensor");
        h.succeed();
    }

    private static VirtualModule sensor(HeartBlockEntity heart, Direction direction) {
        var sensor = heart.modules().add("sensor");
        sensor.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos(), direction)));
        sensor.edit("trigger", 0, ""); sensor.edit("target", 1, ""); sensor.edit("shape", 1, "");
        sensor.edit("radius", 64, ""); sensor.edit("frontWidth", 4, ""); sensor.edit("lineOfSight", 1, "");
        return sensor;
    }

    @GameTest(template = "combat", batch = "sensor_short_wide_edge")
    public static void ShortWideSensorDetectsTheSideBoundaryAndOmniStillUsesItsRadii(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius", 4, "");
        sensor.edit("frontWidth", 16, "");
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = sensor.anchors().getFirst().world(heart, false);
        var events = heart.modules().events();
        var target = namedCow(h, "Short wide cone edge", center.add(2, 0, 8.25));
        try {
            events.tick(heart);
            h.assertTrue(events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == target,
                    "The sensor missed a loaded target exactly on the short, wide cone's side");

            placeAtCenter(target, center.add(2, 0, 8.5));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(!events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == null,
                    "The larger candidate search included a target beyond the exact cone edge");

            sensor.edit("shape", 0, "");
            sensor.edit("innerRadius", 2, "");
            placeAtCenter(target, center.add(-3, 0, 0));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == target,
                    "Omnidirectional detection stopped finding targets behind the mark");

            placeAtCenter(target, center.add(-1, 0, 0));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(!events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == null,
                    "Omnidirectional detection stopped excluding its inner radius");
        } finally {
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_short_wide_rotated_links")
    public static void RotatedShortWideSensorSuppliesTheSameTargetToAlignmentAndMoveSet(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius", 4, "");
        sensor.edit("frontWidth", 16, "");
        var alignment = alignment(heart, 0);
        alignment.edit("radius", 16, "");
        alignment.edit("lineOfSight", 1, "");
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        var controller = heart.modules().add("move_set");
        controller.edit("facingSource", 1, "");
        controller.facingSensor(sensor.id());
        var moves = controller.moveSet();
        h.assertTrue(moves.edit("add", 0, "", heart.modules())
                        && moves.edit("action_add", 0, "0|" + alignment.id(), heart.modules()),
                "Could not bind the alignment to the Move Set action");
        moves.get(0).config().edit("inheritMoveTarget", 1, "");

        heart.tryActivate(TestActors.creative(h.getLevel()));
        var mark = sensor.anchors().getFirst();
        mark.body(heart).logicalPose().orientation().rotateZ(.4);
        var center = mark.world(heart, false);
        var forward = ModuleCombat.direction(heart, sensor);
        var upward = new Vec3(0, 0, 1).cross(forward).normalize();
        var edge = forward.scale(2.5).add(upward.scale(9.8));
        h.assertTrue(edge.y > 6 && ModuleEvents.withinShape(heart, sensor, edge),
                "The rotated cone fixture did not extend past the old world-axis query");
        var target = namedCow(h, "Rotated cone edge", center.add(edge));
        try {
            heart.modules().tick(heart);
            var events = heart.modules().events();
            h.assertTrue(events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == target,
                    "The rotated short cone did not acquire its off-axis candidate");
            h.assertTrue(target.getUUID().equals(heart.modules().moveTarget(alignment.id())),
                    "The Move Set did not inherit the sensor's off-axis candidate");
            h.assertTrue(events.navigation().name(alignment.id()).equals(target.getName().getString()),
                    "The linked alignment did not track the same candidate");
        } finally {
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_facing_blueprint")
    public static void BlueprintRemapsBoundSensorAndOrdinaryCoreRejectsSurvivalEdits(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        var facing = heart.modules().add("auto_facing");
        facing.anchors(sensor.anchors()); facing.edit("facingSource", 1, ""); facing.facingSensor(sensor.id());
        var player = TestActors.creative(h.getLevel());
        var center = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        player.setPos(center);
        var menu = new HeartDashboardMenu(1, player.getInventory(), heart);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        h.assertTrue(!menu.action(player, heart.modules().revision(), facing.id(), "edit", "facingSensor", 0, ""),
                "Survival player edited an ordinary creative core");
        h.assertTrue(sensor.id().equals(facing.facingSensorId()), "Rejected request changed the binding");
        var template = dev.sablelife.compat.photomancy.PhotomancyRespawnBridge.capture(heart, center);
        var build = dev.sablelife.compat.photomancy.PhotomancyRespawnBridge.createSpawn(template,
                new net.minecraft.nbt.CompoundTag(), center.add(0, 10, 40), new org.joml.Quaterniond());
        h.assertTrue(build.step(h.getLevel()).equals("DONE"), "Blueprint placement failed");
        var copy = build.heart(h.getLevel());
        h.assertTrue(copy != null, "Placed blueprint core missing");
        var copiedSensor = copy.modules().find(build.module(sensor.id()));
        var copiedFacing = copy.modules().find(build.module(facing.id()));
        h.assertTrue(copiedSensor != null && copiedFacing != null && !copiedSensor.id().equals(sensor.id())
                && copiedSensor.id().equals(copiedFacing.facingSensorId()), "Blueprint retained the original core's sensor ID");
        h.assertTrue(copiedFacing.anchors().getFirst().body(copy) != null, "Blueprint lost facing mark");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_facing_sight")
    public static void SensorSightBlocksHiddenTargetsAndRestoresAfterWallRemoval(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        sensor.edit("lineOfSight", 0, "");
        var facing = heart.modules().add("auto_facing");
        facing.anchors(sensor.anchors()); facing.edit("facingSource", 1, ""); facing.facingSensor(sensor.id());
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var pivot = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var cow = EntityType.COW.create(h.getLevel()); cow.setNoAi(true); cow.setNoGravity(true);
        cow.setPos(pivot.add(0, -cow.getBbHeight() / 2, -12)); h.getLevel().addFreshEntity(cow);
        var wall = BlockPos.containing(pivot).north(6);
        try {
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == cow, "Visible sensor target missing");
            for (var pos : BlockPos.betweenClosed(wall.offset(-2, -1, 0), wall.offset(2, 2, 0)))
                h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Sensor selected target through wall");
            for (var pos : BlockPos.betweenClosed(wall.offset(-2, -1, 0), wall.offset(2, 2, 0)))
                h.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == cow, "Removing wall did not restore target");
            h.succeed();
        } finally { cow.discard(); }
    }

    @GameTest(template = "combat", batch = "sight_memory", timeoutTicks = 45)
    public static void SensorAndAlignmentRememberOnlyTheLastVisiblePoint(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        sensor.edit("radius", 12, "");
        sensor.edit("lineOfSight", 0, "");
        sensor.edit(SightMemory.FIELD, 6, "");
        var alignment = heart.modules().add("navigation");
        alignment.anchors(sensor.anchors());
        alignment.edit("trigger", 0, "");
        alignment.edit("target", 1, "");
        alignment.edit("lineOfSight", 0, "");
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var pivot = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true); cow.setNoGravity(true);
        cow.setPos(pivot.add(0, -cow.getBbHeight() / 2, -8)); h.getLevel().addFreshEntity(cow);
        var wall = BlockPos.containing(pivot).north(4);
        var initial = heart.modules().events().sensorAim(heart, sensor.id());
        h.assertTrue(initial != null && initial.visible(), "Initial visible target missing");
        // GameTest callbacks can install the wall before the first block-entity tick following assembly.
        heart.modules().events().tick(heart);
        h.assertTrue(!heart.modules().events().navigation().name(alignment.id()).isEmpty(),
                "Alignment did not observe the target before the wall was placed");
        h.runAfterDelay(1, () -> {
            for (var pos : BlockPos.betweenClosed(wall.offset(-3, -1, 0), wall.offset(3, 2, 0)))
                h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            cow.setPos(cow.position().add(1, 0, -2));
        });
        h.runAfterDelay(3, () -> {
            var memory = heart.modules().events().sensorAim(heart, sensor.id());
            h.assertTrue(memory != null && !memory.visible() && memory.point().equals(initial.point()),
                    "Sensor followed live movement behind the wall");
            h.assertTrue(heart.modules().events().sensorDetected(sensor.id()), "Sensor lost its signal during the grace period");
            h.assertTrue(!heart.modules().events().navigation().name(alignment.id()).isEmpty(),
                    "Alignment did not use the sensor's memory when its own delay was zero");
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(heart.modules().events().sensorAim(heart, sensor.id()) == null, "Sensor memory failed to expire");
            h.assertTrue(heart.modules().events().navigation().name(alignment.id()).isEmpty(), "Alignment extended its source's timer");
            sensor.edit("lineOfSight", 1, ""); heart.modules().changed();
            var throughWall = heart.modules().events().sensorAim(heart, sensor.id());
            h.assertTrue(throughWall != null && throughWall.visible(), "LOS Off did not allow current detection");
            sensor.edit("lineOfSight", 0, ""); heart.modules().changed();
            h.assertTrue(sensor.value(SightMemory.FIELD) == 6 && heart.modules().events().sensorAim(heart, sensor.id()) == null,
                    "Re-enabling sight reused a lock acquired with it Off");
            cow.discard();
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "sensor_player_height")
    public static void SensorSeesOverCoverAtPlayerChestHeight(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        sensor.edit("shape", 0, "");
        sensor.edit("target", 0, "");
        sensor.edit("lineOfSight", 0, "");
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var player = new SlashGuardGameTests.Defender(h.getLevel());
        player.setNoGravity(true);
        player.setPos(center.x, Math.floor(center.y) - .02, center.z - 12);
        h.getLevel().addNewPlayer(player);
        var halfHeightCover = BlockPos.containing(center).north(10);
        try {
            for (int x = -1; x <= 1; x++)
                h.getLevel().setBlockAndUpdate(halfHeightCover.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
            h.assertTrue(!ModuleTargets.visible(h.getLevel(), heart.creatureId(), center.add(0, 0, -.8), player),
                    "The test cover did not block the old center ray");
            var selected = heart.modules().events().sensorAim(heart, sensor.id());
            h.assertTrue(selected != null && selected.id().equals(player.getUUID()), "Sensor missed the player's exposed chest");
            var laser = heart.modules().add("laser");
            laser.anchors(sensor.anchors());
            laser.edit("laserAim", 1, "");
            laser.edit("target", 0, "");
            laser.edit("lineOfSight", 1, "");
            laser.edit("chargeTime", 0, "");
            var runtime = new ModuleLaser();
            runtime.tick(heart);
            h.assertTrue(runtime.aimPoint(laser.id()).distanceTo(ModuleTargets.upperChest(player)) < .0001,
                    "Tracking laser did not aim at the player's upper chest");
            h.assertTrue(player.getHealth() < player.getMaxHealth(), "The exposed chest was not hit");
            runtime.clear();
            laser.edit("enabled", 0, "");
            for (int x = -1; x <= 1; x++)
                h.getLevel().setBlockAndUpdate(halfHeightCover.offset(x, 1, 0), Blocks.STONE.defaultBlockState());
            heart.modules().changed();
            h.assertTrue(heart.modules().events().sensorAim(heart, sensor.id()) == null, "Sensor saw a fully covered player");
            h.succeed();
        } finally { player.discard(); }
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_settings")
    public static void AlignmentInnerRadiusDefaultsRoundsAndPersists(GameTestHelper h) {
        var alignment = new VirtualModule("navigation");
        alignment.edit("radius", 12, "");
        var oldTag = alignment.save();
        oldTag.getCompound("Settings").remove("innerRadius");
        alignment = VirtualModule.load(oldTag);
        h.assertTrue(alignment.value("innerRadius") == 0 && alignment.value("radius") == 12,
                "Legacy Target Alignment did not keep its original search radius with an empty exclusion zone");
        h.assertTrue(alignment.edit("innerRadius", 2.6, "") && alignment.value("innerRadius") == 3,
                "Target Alignment did not accept the new field in whole blocks");
        alignment.edit("innerRadius", -1, "");
        h.assertTrue(alignment.value("innerRadius") == 0, "The exclusion zone accepted a negative radius");
        alignment.edit("radius", 64, "");
        alignment.edit("innerRadius", 50, "");
        h.assertTrue(alignment.value("innerRadius") == 31, "The exclusion radius exceeded its upper limit");
        alignment.edit("radius", 5, "");
        h.assertTrue(alignment.value("innerRadius") == 4, "Reducing the outer radius did not clamp the inner radius");
        alignment.edit("innerRadius", 31, "");
        alignment = VirtualModule.load(alignment.save());
        h.assertTrue(alignment.value("innerRadius") == 4 && alignment.value("radius") == 5,
                "Saved Target Alignment lost its clamped detection ring");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_edges")
    public static void AlignmentIncludesBothRadiusEdgesAndRejectsTheHole(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var alignment = alignment(heart, 0);
        var mark = alignment.anchors().getFirst();
        heart.tryActivate(TestActors.creative(h.getLevel()));
        h.assertTrue(HeartModules.triggered(alignment, heart), "Fixture alignment was not powered");
        var center = mark.world(heart, false);
        var inside = namedCow(h, "Inside hole", center.add(0, 0, 1.25));
        var target = namedCow(h, "On radial edge", center.add(0, 0, 3));
        var outside = namedCow(h, "Beyond exterior edge", center.add(0, 0, 9));
        try {
            var events = heart.modules().events();
            var navigation = events.navigation();
            double innerDistance = SableBodyProbe.toWorld(h.getLevel(), target.getBoundingBox().getCenter())
                    .distanceToSqr(mark.world(heart, false));
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(target.getName().getString()),
                    "Alignment missed the inclusive inner boundary: selected=" + navigation.name(alignment.id())
                            + ", boundaryDistanceSquared=" + innerDistance + ", innerRadius=" + alignment.value("innerRadius"));
            h.assertTrue(navigation.left(alignment.id()) + navigation.right(alignment.id()) > 0,
                    "Inner boundary target published no turn: left=" + navigation.left(alignment.id())
                            + ", right=" + navigation.right(alignment.id()) + ", boundaryDistanceSquared=" + innerDistance);
            placeAtCenter(target, mark.world(heart, false).add(0, 0, 8));
            var nearest = alignment(heart, 1);
            events.tick(heart);
            double outerDistance = SableBodyProbe.toWorld(h.getLevel(), target.getBoundingBox().getCenter())
                    .distanceToSqr(mark.world(heart, false));
            h.assertTrue(navigation.name(alignment.id()).equals(target.getName().getString())
                            && navigation.name(nearest.id()).equals(target.getName().getString()),
                    "Alignment missed the inclusive outer boundary: locked=" + navigation.name(alignment.id())
                            + ", nearest=" + navigation.name(nearest.id()) + ", boundaryDistanceSquared=" + outerDistance);
            placeAtCenter(target, mark.world(heart, false).add(0, 0, 8.25));
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty()
                            && navigation.left(alignment.id()) == 0 && navigation.right(alignment.id()) == 0
                            && navigation.name(nearest.id()).isEmpty(),
                    "Alignment retained a target or turn beyond the outer boundary");
            h.succeed();
        } finally {
            inside.discard();
            target.discard();
            outside.discard();
        }
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_lock", timeoutTicks = 24)
    public static void NearestSwitchesButLockSurvivesUntilItsTargetEntersTheHole(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var locked = alignment(heart, 0);
        var nearest = alignment(heart, 1);
        var mark = locked.anchors().getFirst();
        var center = mark.world(heart, false);
        var first = namedCow(h, "Original lock", center.add(0, 0, 5));
        var next = namedCow(h, "Closer in ring", center.add(0, 0, -6));
        var events = heart.modules().events();
        var navigation = events.navigation();
        try {
            heart.tryActivate(TestActors.creative(h.getLevel()));
            events.tick(heart);
            h.assertTrue(navigation.name(locked.id()).equals(first.getName().getString())
                            && navigation.name(nearest.id()).equals(first.getName().getString()),
                    "Both selections must begin with the same closest target in the ring");
            placeAtCenter(next, center.add(0, 0, -3.5));
            h.runAfterDelay(7, () -> {
                try {
                    events.tick(heart);
                    h.assertTrue(navigation.name(locked.id()).equals(first.getName().getString())
                                    && navigation.name(nearest.id()).equals(next.getName().getString()),
                            "Nearest did not reselect, or Locked abandoned an eligible target");
                    placeAtCenter(first, mark.world(heart, false).add(0, 0, 1.25));
                    events.tick(heart);
                    h.assertTrue(navigation.name(locked.id()).equals(next.getName().getString())
                                    && navigation.left(locked.id()) > 0 && navigation.right(locked.id()) == 0,
                            "Entering the inner radius did not revoke the lock and switch the turn output");
                    h.succeed();
                } finally {
                    first.discard();
                    next.discard();
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            first.discard();
            next.discard();
            throw failure;
        }
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_sources")
    public static void AlignmentRejectsSensorInsideTheHoleButKeepsWandOverride(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        sensor.edit("lineOfSight", 1, "");
        var alignment = alignment(heart, 0);
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        var center = alignment.anchors().getFirst().world(heart, false);
        var inside = namedCow(h, "Sensor lock", center.add(0, 0, 2));
        var other = namedCow(h, "Independent candidate", center.add(0, 0, 6));
        try {
            heart.tryActivate(TestActors.creative(h.getLevel()));
            var events = heart.modules().events();
            var navigation = events.navigation();
            var source = events.sensorAim(heart, sensor.id());
            h.assertTrue(source != null && source.id().equals(inside.getUUID()), "Sensor did not select the closer target");
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(),
                    "Sensor-linked alignment passed the inner limit or fell back to an independent target");
            placeAtCenter(inside, center.add(0, 0, 4));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(inside.getName().getString()),
                    "Sensor-linked alignment did not reacquire when the source entered the detection ring");
            placeAtCenter(inside, center.add(0, 0, 2));
            heart.modules().commandTarget().entity(inside, h.getLevel().getGameTime() + 20, CommandTarget.TARGET_ALIGNMENT);
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(inside.getName().getString()),
                    "The local exclusion radius suppressed the explicit Command Wand order");
            heart.modules().commandTarget().clear();
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(), "Ending the wand order left the hole target selected");
            h.succeed();
        } finally {
            inside.discard();
            other.discard();
            heart.modules().commandTarget().clear();
        }
    }

    @GameTest(template = "combat", batch = "sensor_alignment_priority", timeoutTicks = 24)
    public static void SensorAndAlignmentPriorityOnlyTrackEligibleListedMobs(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        sensor.edit("radius", 8, "");
        var alignment = alignment(heart, 0);
        alignment.edit("innerRadius", 0, "");
        for (var module : List.of(sensor, alignment)) {
            var old = module.save();
            old.getCompound("Settings").remove("priorityOnly");
            h.assertTrue(VirtualModule.load(old).value("priorityOnly") == 0,
                    "Legacy " + module.type() + " enabled priority-only tracking");
        }
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = alignment.anchors().getFirst().world(heart, false);
        var cow = namedCow(h, "Close candidate", center.add(0, 0, 3));
        var pig = EntityType.PIG.create(h.getLevel());
        pig.setCustomName(Component.literal("Far preferred candidate"));
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(center.add(0, -pig.getBbHeight() / 2, 6));
        h.getLevel().addFreshEntity(pig);
        var rules = heart.relations();
        var events = heart.modules().events();
        var navigation = events.navigation();
        try {
            rules.prioritizeMob("minecraft:pig");
            events.tick(heart);
            var first = events.sensorAim(heart, sensor.id());
            h.assertTrue(first != null && first.id().equals(pig.getUUID())
                            && navigation.name(alignment.id()).equals(pig.getName().getString()),
                    "Direct tracking ranked the closer unlisted mob ahead of the eligible preferred mob");
            for (var module : List.of(sensor, alignment))
                h.assertTrue(module.edit("priorityOnly", 1, "")
                                && VirtualModule.load(module.save()).value("priorityOnly") == 1,
                        "Priority-only setting did not round-trip for " + module.type());
            rules.removePriorityMob("minecraft:pig");
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(events.sensorAim(heart, sensor.id()) == null && navigation.name(alignment.id()).isEmpty(),
                    "Empty priority-only list retained a locked target or fell back to a nearby mob");

            rules.prioritizeMob("minecraft:cow");
            heart.modules().changed();
            h.runAfterDelay(6, () -> {
                try {
                    events.tick(heart);
                    var second = events.sensorAim(heart, sensor.id());
                    h.assertTrue(second != null && second.id().equals(cow.getUUID())
                                    && navigation.name(alignment.id()).equals(cow.getName().getString()),
                            "Adding an eligible type did not restore the sensor or the locked alignment");
                    rules.excludeMob("minecraft:cow");
                    events.tick(heart);
                    h.assertTrue(events.sensorAim(heart, sensor.id()) == null && navigation.name(alignment.id()).isEmpty(),
                            "A preferred mob kept a direct alignment lock or cached sensor selection after whitelisting");
                    h.succeed();
                } finally {
                    cow.discard();
                    pig.discard();
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            cow.discard();
            pig.discard();
            throw failure;
        }
    }

    @GameTest(template = "combat", batch = "alignment_priority_sensor_link")
    public static void PriorityOnlyAlignmentFiltersItsSensorSourceButKeepsWandOverride(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        sensor.edit("radius", 8, "");
        var alignment = alignment(heart, 0);
        alignment.edit("priorityOnly", 1, "");
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = alignment.anchors().getFirst().world(heart, false);
        var cow = namedCow(h, "Linked candidate", center.add(0, 0, 5));
        var events = heart.modules().events();
        var navigation = events.navigation();
        var command = heart.modules().commandTarget();
        try {
            var source = events.sensorAim(heart, sensor.id());
            h.assertTrue(source != null && source.id().equals(cow.getUUID()),
                    "Unfiltered source sensor had no ordinary target");
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(),
                    "Alignment's own priority-only rule was ignored for a sensor source");
            heart.relations().prioritizeMob("minecraft:cow");
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(cow.getName().getString()),
                    "Alignment did not follow its preferred sensor target");
            heart.relations().removePriorityMob("minecraft:cow");
            command.entity(cow, h.getLevel().getGameTime() + 20, CommandTarget.TARGET_ALIGNMENT);
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(cow.getName().getString()),
                    "The priority-only rule suppressed the explicit Command Wand order");
            command.clear();
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(),
                    "Ending the wand order left an unlisted sensor target selected");
            h.succeed();
        } finally {
            cow.discard();
            command.clear();
        }
    }

    @GameTest(template = "combat", batch = "alignment_world_point")
    public static void FixedWorldPointUsesMarkedAxesAndLoadedLineOfSight(GameTestHelper h) {
        var level = h.getLevel();
        var heart = fixture(h, SableLife.HEART.get());
        var module = alignment(heart, 0);
        h.assertTrue(module.edit("facingSource", 2, ""), "World-point source was rejected");
        h.assertTrue(new VirtualModule("navigation").value("lineOfSight") == 0, "Alignment no longer defaults to LOS On");
        module.edit("lineOfSight", 0, "");
        module.edit("priorityOnly", 1, "");
        module.edit("radius", 1, "");
        enableAlignmentChannels(heart, module);
        var anchor = module.anchors().getFirst();
        var center = anchor.world(heart, false);
        var point = center.add(8, 4, -4);
        var dimension = level.dimension().location().toString();
        h.assertTrue(HeartModules.status(module, heart).equals("unmarked"), "Missing point was marked ready");
        module.arenaCenter(point, dimension);
        var wall = BlockPos.containing(center.lerp(point, .5));
        var oldWall = level.getBlockState(wall);
        var cow = namedCow(h, "Wand target", center.add(-3, -2, 4));
        var command = heart.modules().commandTarget();
        var events = heart.modules().events();
        var navigation = events.navigation();
        try {
            heart.tryActivate(TestActors.creative(level));
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            command.entity(cow, level.getGameTime() + 20, CommandTarget.TARGET_ALIGNMENT);
            events.tick(heart);
            h.assertTrue(navigation.name(module.id()).equals(cow.getName().getString()), "Wand did not override the point");
            assertAlignmentChannels(h, heart, module, Set.of(1, 3, 5));

            module.arenaCenter(point, "minecraft:the_nether");
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(1, 3, 5));
            command.clear();
            events.tick(heart);
            h.assertTrue(HeartModules.status(module, heart).equals("unloaded"), "Wrong-dimension point was marked ready");
            assertAlignmentChannels(h, heart, module, Set.of());

            module.arenaCenter(point, dimension);
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of());
            module.edit("lineOfSight", 1, "");
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            var far = center.add(1000000, 0, 0);
            var farBlock = BlockPos.containing(far);
            h.assertTrue(!level.hasChunkAt(farBlock), "Distant test chunk was unexpectedly loaded");
            module.arenaCenter(far, dimension);
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(4));
            module.edit("lineOfSight", 0, "");
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of());
            h.assertTrue(!level.hasChunkAt(farBlock), "Fixed world aiming loaded its target chunk");
            h.succeed();
        } finally {
            level.setBlockAndUpdate(wall, oldWall);
            cow.discard();
            command.clear();
        }
    }

    @GameTest(template = "combat", batch = "alignment_world_point_move")
    public static void MoveSetPowersFixedAlignmentWithoutChangingItsPoint(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var module = alignment(heart, 0);
        var center = module.anchors().getFirst().world(heart, false);
        h.assertTrue(module.edit("facingSource", 2, ""), "World-point source was rejected");
        module.arenaCenter(center.add(8, 4, -4), h.getLevel().dimension().location().toString());
        enableAlignmentChannels(heart, module);
        var sensor = sensor(heart, Direction.SOUTH);
        var controller = heart.modules().add("move_set");
        controller.edit("facingSource", 1, "");
        controller.facingSensor(sensor.id());
        var moves = controller.moveSet();
        h.assertTrue(moves.edit("add", 0, "", heart.modules())
                        && moves.edit("action_add", 0, "0|" + module.id(), heart.modules())
                        && moves.get(0).config().edit("inheritMoveTarget", 1, ""),
                "Could not attach alignment with target inheritance to the Move Set");
        var cow = namedCow(h, "Move target", center.add(0, 0, 4));
        try {
            heart.tryActivate(TestActors.creative(h.getLevel()));
            heart.modules().tick(heart);
            h.assertTrue(cow.getUUID().equals(heart.modules().moveTarget(module.id())),
                    "The Move Set did not dispatch its inherited target");
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            controller.edit("enabled", 0, "");
            heart.modules().changed();
            heart.modules().tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of());
            h.succeed();
        } finally {
            cow.discard();
        }
    }

    private static void enableAlignmentChannels(HeartBlockEntity heart, VirtualModule module) {
        for (int i = 0; i < TargetNavigation.DIRECTIONS.size(); i++) {
            var channel = heart.wireless().channel(heart.wireless().add());
            channel.set(0, 1);
            channel.set(6, 3);
            module.edit("navigation" + TargetNavigation.DIRECTIONS.get(i) + "Channel", i + 1, "");
        }
    }

    private static void assertAlignmentChannels(GameTestHelper h, HeartBlockEntity heart, VirtualModule module,
                                                 Set<Integer> expectedChannels) {
        var anchor = module.anchors().getFirst();
        var pos = anchor.position(anchor.body(heart));
        var front = TargetNavigation.front(module);
        var faces = List.of(front.getCounterClockWise(), front.getClockWise(), Direction.UP, Direction.DOWN,
                front, front.getOpposite());
        for (int i = 0; i < faces.size(); i++) {
            int power = heart.wireless().output(i);
            h.assertTrue((power > 0) == expectedChannels.contains(i),
                    "Unexpected alignment channel " + i + ": " + power + ", expected active channels " + expectedChannels);
            h.assertTrue(h.getLevel().getSignal(pos, faces.get(i).getOpposite()) == power,
                    "Direction signal differs from its wireless channel: " + faces.get(i));
        }
    }

    private static VirtualModule alignment(HeartBlockEntity heart, int lockMode) {
        var module = heart.modules().add("navigation");
        module.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos(), Direction.EAST)));
        module.edit("trigger", 0, "");
        module.edit("target", 1, "");
        module.edit("lineOfSight", 1, "");
        module.edit("radius", 8, "");
        module.edit("innerRadius", 3, "");
        module.edit("targetLock", lockMode, "");
        return module;
    }

    private static Cow namedCow(GameTestHelper h, String name, Vec3 center) {
        var cow = EntityType.COW.create(h.getLevel());
        cow.setCustomName(Component.literal(name));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        placeAtCenter(cow, center);
        h.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static void placeAtCenter(Cow cow, Vec3 center) {
        cow.setPos(center.add(0, -cow.getBbHeight() / 2, 0));
    }

    private static HeartBlockEntity fixture(GameTestHelper h, Block block) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(3, 40, 3));
        level.setBlockAndUpdate(origin, block.defaultBlockState());
        level.setBlockAndUpdate(origin.north(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, origin.north()),
                new BoundingBox3i(origin.getX(), origin.getY(), origin.getZ() - 1, origin.getX(), origin.getY(), origin.getZ()));
        var heart = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        LoadedCoreIndex.observe(heart);
        return heart;
    }
}
