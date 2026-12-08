package dev.sablelife.testing;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.combat.BodyCombat;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ArmorRules.HitType;
import dev.sablelife.module.ArmorWeakPoint;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.ModuleArmor;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder("sablelife_defense_tests")
@PrefixGameTestTemplate(false)
public final class ArmorWeakPointGameTests {
    private static final int MARKED_PART = 0;
    private static final int WHOLE_BODY = 1;
    private static final int WEAK_POINT_FACE = 2;

    @GameTest(template = "combat", batch = "weak_point_block_default_native", timeoutTicks = 100)
    public static void DefaultWholeBlockCanBeShrunkWithoutAnExtraMark(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        var mark = fixture.mark();
        armor(heart, mark, MARKED_PART, -100);
        var weakPoint = heart.modules().add("armor");
        h.assertTrue(weakPoint.edit("armorScope", WEAK_POINT_FACE, "")
                        && weakPoint.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.BLOCK,
                "A new Weak Point did not default to the whole marked block");
        ArmorTestSupport.set(heart, weakPoint, 100);
        var author = TestActors.creative(h.getLevel());

        h.runAfterDelay(4, () -> {
            aimAt(author, fixture, mark, Direction.NORTH, 0, 0);
            var menu = new HeartDashboardMenu(1, author.getInventory(), heart);
            startMark(h, menu, author, heart, weakPoint);
            try {
                clickFace(h, author, fixture, mark, Direction.NORTH);
                h.assertTrue(!MarkingSessions.isMarking(author) && weakPoint.anchors().equals(List.of(
                                ModuleAnchor.create(heart, mark, Direction.NORTH))), "Whole block did not complete with one precise mark");
            } finally {
                MarkingSessions.cancel(author);
            }
            var originalMarks = weakPoint.anchors();
            var reloaded = VirtualModule.load(weakPoint.save());
            var preset = ModulePreset.create(weakPoint.save());
            h.assertTrue(reloaded.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.BLOCK && reloaded.anchors().equals(originalMarks)
                            && preset.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.BLOCK && preset.anchors().isEmpty(),
                    "New whole-block authoring did not survive world or preset serialization");
            activate(h, fixture);

            h.runAfterDelay(4, () -> {
                for (var face : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.UP))
                    expectArrow(h, fixture, mark, face, 0, 0, 12, "Whole-block weak point on exposed side " + face);
                expectMelee(h, fixture, Direction.SOUTH, 0, 0, 20, "Rear melee hit overrode ordinary part immunity");
                expectArrow(h, fixture, mark.east(), Direction.NORTH, 0, 0, 0, "Neighboring block remained immune");
                float before = heart.health().current();
                h.assertTrue(!heart.damageAt(mark, 20) && heart.health().current() == before,
                        "Coarse damage without physical contact triggered the whole-block weak point");

                h.assertTrue(heart.resetForCreative(author), "Could not release core to edit the Weak Point");
                aimAt(author, fixture, mark, Direction.NORTH, 0, 0);
                var reopened = new HeartDashboardMenu(1, author.getInventory(), heart);
                var shrink = new ModuleNetworking.Action(1, heart.modules().revision(), weakPoint.id(), "edit",
                        ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, "");
                h.assertTrue(dashboardAction(reopened, author, shrink) && weakPoint.anchors().equals(originalMarks),
                        "Shrinking the whole block required an extra mark or lost the originally selected face");
                activate(h, fixture);

                h.runAfterDelay(4, () -> {
                    expectMelee(h, fixture, Direction.NORTH, 0, 0, 20, "Saved front face after shrinking");
                    expectArrow(h, fixture, mark, Direction.SOUTH, 0, 0, 0, "Rear face restored ordinary immunity");
                    expectMelee(h, fixture, Direction.SOUTH, 0, 0, 0, "Rear melee restored ordinary immunity");
                    region(h, weakPoint);
                    expectArrow(h, fixture, mark, Direction.NORTH, .25, .15, 12, "Shrunk face reaches its optional circle center");
                    expectArrow(h, fixture, mark, Direction.NORTH, 0, 0, 0, "Shrunk face excludes part of the marked surface");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "weak_point_face_native", timeoutTicks = 80)
    public static void NativeArrowsAndAimedMeleeDistinguishFaceBlockAndCircle(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        armor(heart, fixture.mark(), MARKED_PART, -50);
        var weakPoint = singleFaceArmor(heart, fixture.mark(), 100);
        var rule = weakPoint.armorRules().rows().getFirst();
        h.assertTrue(rule.edit("meleeOverride", 1) && rule.edit("meleeModifier", 50), "Cannot set melee override");
        activate(h, fixture);

        h.runAfterDelay(4, () -> {
            expectArrow(h, fixture, fixture.mark(), Direction.NORTH, 0, 0, 12, "Full selected face");
            expectArrow(h, fixture, fixture.mark(), Direction.SOUTH, 0, 0, 3, "Opposite face of same block");
            expectArrow(h, fixture, fixture.mark().east(), Direction.NORTH, 0, 0, 3, "Adjacent face on same limb");
            expectMelee(h, fixture, Direction.NORTH, 0, 0, 15, "Full selected face and melee override");
            expectMelee(h, fixture, Direction.SOUTH, 0, 0, 5, "Opposite melee face");

            region(h, weakPoint);
            expectArrow(h, fixture, fixture.mark(), Direction.NORTH, .25, .15, 12, "Offset circle center");
            expectArrow(h, fixture, fixture.mark(), Direction.NORTH, .35, .15, 12, "Inside circle boundary");
            expectArrow(h, fixture, fixture.mark(), Direction.NORTH, .35, .25, 3, "Diagonal outside circle");
            expectArrow(h, fixture, fixture.mark(), Direction.NORTH, -.25, .15, 3, "Opposite side on selected face");
            expectMelee(h, fixture, Direction.NORTH, .25, .15, 15, "Melee was aimed at exact offset");
            expectMelee(h, fixture, Direction.NORTH, 0, 0, 5, "Melee aimed away from offset still dealt base part damage");

            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "weak_point_face_rotated", timeoutTicks = 100)
    public static void NativeGeometryTracksBodyTranslationAndRotation(GameTestHelper h) {
        var fixture = fixture(h);
        var weakPoint = singleFaceArmor(fixture.heart(), fixture.mark(), 100);
        region(h, weakPoint);
        activate(h, fixture);

        h.runAfterDelay(4, () -> {
            var initial = fixture.body().logicalPose();
            var turned = new Quaterniond().rotationXYZ(.35, Math.PI / 2, -.27);
            RigidBodyHandle.of(fixture.body()).teleport(new Vector3d(initial.position()).add(4, 1, 0), turned);
            h.runAfterDelay(4, () -> {
                var transformedNorth = fixture.body().logicalPose().transformNormal(new Vec3(0, 0, -1));
                h.assertTrue(Math.abs(transformedNorth.x) > .8, "Fixture failed to rotate its local NORTH face");
                expectArrow(h, fixture, fixture.mark(), Direction.NORTH, .25, .15, 12, "Rotated offset circle");
                expectArrow(h, fixture, fixture.mark(), Direction.NORTH, 0, 0, 6, "Rotated face edge outside circle");
                expectArrow(h, fixture, fixture.mark(), Direction.SOUTH, .25, .15, 6, "Rotated opposite face");
                expectMelee(h, fixture, Direction.NORTH, .25, .15, 20, "Rotated, pitched melee contact");
                expectMelee(h, fixture, Direction.NORTH, 0, 0, 10, "Rotated, pitched melee miss");
                h.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "weak_point_rectangle_native", timeoutTicks = 120)
    public static void RectangleUsesTwoNativeMarksAndFollowsTheRotatedBody(GameTestHelper h) {
        var fixture = rectangleFixture(h);
        var heart = fixture.heart();
        var lower = fixture.mark();
        var upper = lower.east(2).above();
        armor(heart, lower, MARKED_PART, -50);
        var weakPoint = singleFaceArmor(heart, lower, 100);
        region(h, weakPoint);
        var savedSingle = weakPoint.anchors();
        var author = TestActors.creative(h.getLevel());

        h.runAfterDelay(4, () -> {
            aimAt(author, fixture, lower, Direction.NORTH, 0, 0);
            var menu = new HeartDashboardMenu(1, author.getInventory(), heart);
            var shape = new ModuleNetworking.Action(1, heart.modules().revision(), weakPoint.id(), "edit",
                    ArmorWeakPoint.SHAPE, ArmorWeakPoint.RECTANGLE, "");
            h.assertTrue(dashboardAction(menu, author, shape) && weakPoint.anchors().isEmpty(),
                    "Dashboard rejected rectangle or reused the one-face mark as a corner");
            startMark(h, menu, author, heart, weakPoint);
            try {
                clickFace(h, author, fixture, upper, Direction.NORTH);
                h.assertTrue(MarkingSessions.isMarking(author) && weakPoint.anchors().isEmpty(),
                        "First corner was committed before a second one was marked");
                clickFace(h, author, fixture, lower, Direction.SOUTH);
                h.assertTrue(MarkingSessions.isMarking(author) && weakPoint.anchors().isEmpty(),
                        "Opposite face completed a rectangle");
                clickFace(h, author, fixture, lower.north(4), Direction.NORTH);
                h.assertTrue(MarkingSessions.isMarking(author) && weakPoint.anchors().isEmpty(),
                        "Different parallel depth completed a rectangle");
                clickFace(h, author, fixture, lower, Direction.NORTH);
                h.assertTrue(!MarkingSessions.isMarking(author) && weakPoint.anchors().equals(List.of(
                                ModuleAnchor.create(heart, upper, Direction.NORTH), ModuleAnchor.create(heart, lower, Direction.NORTH))),
                        "Two native coplanar corner clicks did not commit in reverse order");
            } finally {
                MarkingSessions.cancel(author);
            }

            var savedRectangle = weakPoint.anchors();
            checkRectangleLimits(h, savedRectangle.getLast());
            startMark(h, menu, author, heart, weakPoint);
            try {
                clickFace(h, author, fixture, upper, Direction.NORTH);
                clickFace(h, author, fixture, lower, Direction.SOUTH);
                h.assertTrue(MarkingSessions.isMarking(author) && weakPoint.anchors().equals(savedRectangle),
                        "An invalid re-mark erased the working rectangle");
            } finally {
                MarkingSessions.cancel(author);
            }
            h.assertTrue(weakPoint.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, "")
                            && weakPoint.anchors().equals(savedSingle) && weakPoint.value("armorFaceRadius") == .125
                            && weakPoint.value("armorFaceOffsetU") == .25 && weakPoint.value("armorFaceOffsetV") == .15
                            && weakPoint.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.RECTANGLE, "")
                            && weakPoint.anchors().equals(savedRectangle),
                    "Switching shapes changed the other shape's marks or circular settings");

            activate(h, fixture);
            h.runAfterDelay(4, () -> {
                expectRectangleDamage(h, fixture);
                var initial = fixture.body().logicalPose();
                var turned = new Quaterniond().rotationXYZ(.35, Math.PI / 2, -.27);
                RigidBodyHandle.of(fixture.body()).teleport(new Vector3d(initial.position()).add(4, 1, 0), turned);
                h.runAfterDelay(4, () -> {
                    var transformedNorth = normal(fixture, Direction.NORTH);
                    h.assertTrue(Math.abs(transformedNorth.x) > .8, "Fixture did not swing the original face into a new world direction");
                    expectRectangleDamage(h, fixture);
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "combat", batch = "weak_point_rectangle_blueprint", timeoutTicks = 100)
    public static void BlueprintRemapsBothIndependentShapeMarksAndPreservesOldSingleScope(GameTestHelper h) {
        var fixture = rectangleFixture(h);
        var heart = fixture.heart();
        var lower = fixture.mark();
        armor(heart, lower, MARKED_PART, -50);
        var weakPoint = singleFaceArmor(heart, lower, 100);
        var singleAnchor = ModuleAnchor.create(heart, lower.east(3).above(), Direction.SOUTH);
        weakPoint.anchors(List.of(singleAnchor));
        region(h, weakPoint);
        var oldSave = weakPoint.save();
        oldSave.getCompound("Settings").remove(ArmorWeakPoint.SHAPE);
        var singleFromOld = VirtualModule.load(oldSave);
        var presetFromOld = ModulePreset.create(oldSave);
        h.assertTrue(singleFromOld.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.SINGLE
                        && presetFromOld.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.SINGLE && presetFromOld.anchors().isEmpty()
                        && singleFromOld.anchors().equals(List.of(singleAnchor)),
                "Missing shape field from an old save did not inherit the precise one-face marking");

        h.assertTrue(weakPoint.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.RECTANGLE, ""), "Cannot set rectangle shape");
        var rectangle = List.of(ModuleAnchor.create(heart, lower.east(2).above(), Direction.NORTH),
                ModuleAnchor.create(heart, lower, Direction.NORTH));
        weakPoint.anchors(rectangle);
        var saved = VirtualModule.load(weakPoint.save());
        h.assertTrue(saved.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.RECTANGLE && saved.anchors().equals(rectangle)
                        && saved.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, "")
                        && saved.anchors().equals(List.of(singleAnchor)) && saved.value("armorFaceRadius") == .125,
                "Module NBT lost one shape's independent marking or circular settings");

        var preset = ModulePreset.create(weakPoint.save());
        h.assertTrue(preset.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.RECTANGLE && preset.anchors().isEmpty()
                        && preset.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, "") && preset.anchors().isEmpty(),
                "Preset either lost its shape or retained an anchor from a foreign plot");

        var placed = captureAndPlace(h, fixture);
        var mapped = placed.heart().modules().all().stream().filter(m -> m.value("armorScope") == WEAK_POINT_FACE).findFirst().orElseThrow();
        assertRemappedAnchors(h, fixture, rectangle, placed, mapped.anchors());
        h.assertTrue(mapped.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.RECTANGLE
                        && mapped.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, ""), "Placed rectangle lost configured shape");
        assertRemappedAnchors(h, fixture, List.of(singleAnchor), placed, mapped.anchors());
        h.assertTrue(mapped.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.RECTANGLE, ""), "Restored single could not switch back to rectangle");
        h.assertTrue(weakPoint.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, ""), "Could not return source to single mark");
        h.getLevel().setBlockAndUpdate(lower, Blocks.GOLD_BLOCK.defaultBlockState());
        h.assertTrue(HeartModules.status(weakPoint, heart).equals("valid") && weakPoint.anchors().equals(List.of(singleAnchor))
                        && weakPoint.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.RECTANGLE, "")
                        && HeartModules.status(weakPoint, heart).equals("destroyed"),
                "Replacing an inactive corner either contaminated the single mark or let the destroyed rectangle remain valid");
        activate(h, placed);
        h.runAfterDelay(4, () -> {
            expectRectangleDamage(h, placed);
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "weak_point_face_fallback", timeoutTicks = 80)
    public static void WeakPointsUseOwnPriorityWithoutGuessingFromCoarseHit(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        var mark = fixture.mark();
        armor(heart, mark, MARKED_PART, -50);
        armor(heart, mark, WHOLE_BODY, -25);
        var first = singleFaceArmor(heart, mark, 100);
        var second = singleFaceArmor(heart, mark, 50);
        activate(h, fixture);

        var front = new BlockHitResult(point(mark, Direction.NORTH, 0, 0), Direction.NORTH, mark, false);
        var back = new BlockHitResult(point(mark, Direction.SOUTH, 0, 0), Direction.SOUTH, mark, false);
        h.assertTrue(ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, front) == 30,
                "Precise modifier neither overrode broader protection nor selected lowest matching face modifier");
        h.assertTrue(ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, back) == 10,
                "Nonmatching face failed to use legacy overlap priority");
        h.assertTrue(ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE) == 10
                        && ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, null) == 10,
                "A block-only API inferred a weak point");
        h.assertTrue(ModuleArmor.damage(heart, mark.east(), 20, HitType.PROJECTILE, front) == 10,
                "Unrelated contact applied to a different block");
        var inside = new BlockHitResult(front.getLocation(), Direction.NORTH, mark, true);
        var outOfBounds = new BlockHitResult(front.getLocation().add(20, 20, 20), Direction.NORTH, mark, false);
        h.assertTrue(ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, inside) == 10
                        && ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, outOfBounds) == 10,
                "Untrusted surface geometry bypassed broader rules");
        float before = heart.health().current();
        h.assertTrue(heart.damageAt(mark, 20) && heart.health().current() == before - 10,
                "Coarse core damage lost legacy part armor");

        second.edit("enabled", 0, "");
        h.assertTrue(ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, front) == 40,
                "Disabled overlapping face still took precedence");
        first.edit("enabled", 0, "");
        h.assertTrue(ModuleArmor.damage(heart, mark, 20, HitType.PROJECTILE, front) == 10,
                "Disabled face did not restore broader armor");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "weak_point_face_hybrid", timeoutTicks = 80)
    public static void HybridUsesRealSurfaceOnceAndReceiverOnlyHitStaysCoarse(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        var target = fixture.mark();
        armor(heart, target, MARKED_PART, -50);
        var weakPoint = singleFaceArmor(heart, target, 100);
        region(h, weakPoint);
        var receiver = heart.modules().add("entity_hitbox");
        receiver.anchors(List.of(ModuleAnchor.create(heart, target, Direction.NORTH)));
        receiver.edit("hitboxDamageMode", 1, "");
        receiver.edit("hitboxOffsetX", 4, "");
        activate(h, fixture);

        h.runAfterDelay(4, () -> {
            var hitbox = heart.modules().damageBoxes.entities().getFirst();
            var arrow = arrowAt(h, fixture, target, Direction.NORTH, .25, .15);
            float before = heart.health().current();
            hitbox.hurt(h.getLevel().damageSources().arrow(arrow, null), 20);
            arrow.tick();
            heart.modules().damageBoxes.flush(heart);
            checkDamage(h, heart, before, 12, "Hybrid precise block contact should win once over its earlier queued alias");
            arrow.discard();

            var receiverOnly = new Arrow(EntityType.ARROW, h.getLevel());
            before = heart.health().current();
            hitbox.hurt(h.getLevel().damageSources().arrow(receiverOnly, null), 44);
            heart.modules().damageBoxes.flush(heart);
            checkDamage(h, heart, before, 22, "Receiver anchored to weak block cannot provide a contacted face");
            receiverOnly.discard();

            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "weak_point_face_persistence", timeoutTicks = 120)
    public static void OldScopesAndNewRegionSurviveNativeSerialization(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        checkLegacyScope(h, armor(heart, fixture.mark(), MARKED_PART, -50), MARKED_PART);
        checkLegacyScope(h, armor(heart, fixture.mark(), WHOLE_BODY, -25), WHOLE_BODY);
        var weakPoint = singleFaceArmor(heart, fixture.mark(), 100);
        region(h, weakPoint);
        var anchor = weakPoint.anchors().getFirst();

        var saved = VirtualModule.load(weakPoint.save());
        checkRegion(h, saved);
        h.assertTrue(saved.anchors().equals(weakPoint.anchors()), "Module save lost original mark or face");
        var preset = ModulePreset.create(weakPoint.save());
        checkRegion(h, preset);
        h.assertTrue(preset.anchors().isEmpty() && preset.armorRules().rows().getFirst().channel() == 0,
                "Preset copied a foreign plot or wireless binding");

        var newFixture = captureAndPlace(h, fixture);
        var newWeakPoint = newFixture.heart().modules().all().stream().filter(m -> m.value("armorScope") == WEAK_POINT_FACE).findFirst().orElseThrow();
        checkRegion(h, newWeakPoint);
        var mapped = newWeakPoint.anchors().getFirst();
        h.assertTrue(mapped.bodyId().equals(newFixture.body().getUniqueId()) && !mapped.bodyId().equals(anchor.bodyId())
                        && mapped.offset().equals(anchor.offset()) && mapped.face() == anchor.face(),
                "New blueprint kept a foreign mark or lost its local face");
        activate(h, newFixture);
        h.runAfterDelay(4, () -> {
            expectArrow(h, newFixture, newFixture.mark(), Direction.NORTH, .25, .15, 12, "Mapped blueprint region");
            expectArrow(h, newFixture, newFixture.mark(), Direction.SOUTH, .25, .15, 3, "Mapped blueprint opposite face");
            h.succeed();
        });
    }

    private static Fixture fixture(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(4, 18, 4));
        var mark = pos.above();
        var end = mark.east();
        return assemble(h.getLevel(), pos, List.of(mark, end), pos, end);
    }

    private static Fixture rectangleFixture(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(4, 28, 4));
        var wall = new ArrayList<BlockPos>();
        for (int x = 0; x <= 3; x++)
            for (int y = 1; y <= 2; y++) wall.add(pos.offset(x, y, 0));
        // Support a parallel face at the same tangent coordinates while leaving a clear approach to both faces.
        var depthBlock = pos.above().north(4);
        wall.add(depthBlock);
        for (int depth = 1; depth <= 4; depth++) wall.add(pos.north(depth));
        return assemble(h.getLevel(), pos, wall, pos.north(4), pos.offset(3, 2, 0));
    }

    private static Fixture assemble(ServerLevel level, BlockPos pos, List<BlockPos> iron, BlockPos min, BlockPos max) {
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        iron.forEach(block -> level.setBlockAndUpdate(block, Blocks.IRON_BLOCK.defaultBlockState()));
        var blocks = new ArrayList<BlockPos>(iron.size() + 1);
        blocks.add(pos);
        blocks.addAll(iron);
        var body = (ServerSubLevel) SubLevelAssemblyHelper.assembleBlocks(level, pos, blocks,
                new BoundingBox3i(min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ()));
        var heart = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        heart.configure(1000, 60);
        return new Fixture(body, heart);
    }

    private static Fixture captureAndPlace(GameTestHelper h, Fixture fixture) {
        var heart = fixture.heart();
        var center = ModuleArena.corePosition(heart);
        var blueprint = PhotomancyRespawnBridge.capture(heart, center);
        h.assertTrue(blueprint != null, "Native blueprint capture failed");
        var decoded = SableBlueprint.loadWithDiagnostics(blueprint);
        h.assertTrue(decoded.diagnostics().isEmpty(), "Native blueprint decode failed: " + decoded.diagnostics());
        var placed = SableBlueprintPlacer.place(h.getLevel(), decoded.blueprint(), center.add(14, 0, 0));
        h.assertTrue(placed.placedSubLevels() == 1 && placed.diagnostics().isEmpty(), "Native blueprint placement failed: " + placed.diagnostics());
        var body = (ServerSubLevel) SubLevelContainer.getContainer(h.getLevel()).getSubLevel(placed.subLevelUuidMap().values().iterator().next());
        var newHeart = body.getPlot().getLoadedChunks().stream()
                .flatMap(chunk -> chunk.getChunk().getBlockEntities().values().stream())
                .filter(HeartBlockEntity.class::isInstance).map(HeartBlockEntity.class::cast).findFirst().orElseThrow();
        return new Fixture(body, newHeart);
    }

    private static void assertRemappedAnchors(GameTestHelper h, Fixture source, List<ModuleAnchor> from,
                                              Fixture placed, List<ModuleAnchor> mapped) {
        h.assertTrue(from.size() == mapped.size(), "Blueprint placement changed the size of the shape's mark set");
        for (int i = 0; i < from.size(); i++) {
            var oldAnchor = from.get(i);
            var newAnchor = mapped.get(i);
            var fromHeart = oldAnchor.position(source.body()).subtract(source.heart().getBlockPos());
            var toHeart = newAnchor.position(placed.body()).subtract(placed.heart().getBlockPos());
            h.assertTrue(newAnchor.bodyId().equals(placed.body().getUniqueId()) && !newAnchor.bodyId().equals(oldAnchor.bodyId())
                            && toHeart.equals(fromHeart) && newAnchor.face() == oldAnchor.face(),
                    "Blueprint did not remap the original local face and offset: " + oldAnchor);
        }
    }

    private static void expectRectangleDamage(GameTestHelper h, Fixture fixture) {
        var lower = fixture.mark();
        for (int x = 0; x < 3; x++)
            for (int y = 0; y < 2; y++)
                expectArrow(h, fixture, lower.offset(x, y, 0), Direction.NORTH, -.37, .41, 12,
                        "Inclusive 3×2 rectangle at column " + x + ", row " + y);
        expectArrow(h, fixture, lower.east(1).above(), Direction.SOUTH, 0, 0, 3, "Opposite face of an interior rectangle block");
        expectArrow(h, fixture, lower.east(3), Direction.NORTH, 0, 0, 3, "Adjacent coplanar block outside rectangle");
        expectArrow(h, fixture, lower.north(4), Direction.NORTH, 0, 0, 3, "Parallel face in the rectangle projection at a different depth");
    }

    private static void checkRectangleLimits(GameTestHelper h, ModuleAnchor corner) {
        var largest = new ModuleAnchor(corner.bodyId(), corner.offset().offset(31, 31, 0), corner.face());
        var tooWide = new ModuleAnchor(corner.bodyId(), corner.offset().east(32), corner.face());
        var foreign = new ModuleAnchor(UUID.randomUUID(), largest.offset(), largest.face());
        h.assertTrue(ArmorWeakPoint.validRectangle(corner, largest) && !ArmorWeakPoint.validRectangle(corner, tooWide)
                        && !ArmorWeakPoint.validRectangle(corner, foreign),
                "Inherited 32×32 rectangle bound or same-sublevel requirement changed");
    }

    private static void startMark(GameTestHelper h, HeartDashboardMenu menu, ServerPlayer author, HeartBlockEntity heart,
                                  VirtualModule module) {
        var action = ModuleNetworking.Action.mark(1, heart.modules().revision(), module.id(), false);
        h.assertTrue(dashboardAction(menu, author, action) && MarkingSessions.isMarking(author), "Dashboard could not start marking");
    }

    private static boolean dashboardAction(HeartDashboardMenu menu, ServerPlayer player, ModuleNetworking.Action action) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            return menu.action(player, decoded.revision(), decoded.module(), decoded.operation(), decoded.key(), decoded.value(), decoded.text());
        } finally {
            buffer.release();
        }
    }

    private static void clickFace(GameTestHelper h, ServerPlayer player, Fixture fixture, BlockPos block, Direction face) {
        aimAt(player, fixture, block, face, 0, 0);
        assertAimedFace(h, player, block, face);
        // An inconsistent packet side must never override the verified server ray.
        var contact = new BlockHitResult(point(block, face, 0, 0), face.getOpposite(), block, false);
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, contact);
    }

    private static void assertAimedFace(GameTestHelper h, ServerPlayer player, BlockPos block, Direction face) {
        var eye = player.getEyePosition();
        var ray = player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(player.blockInteractionRange() + 1)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        h.assertTrue(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(block) && ray.getDirection() == face,
                "Invalid aiming fixture ray: expected " + block + "/" + face + ", traced " + ray.getBlockPos() + "/" + ray.getDirection());
    }

    private static VirtualModule armor(HeartBlockEntity heart, BlockPos block, int scope, double modifier) {
        var module = heart.modules().add("armor");
        if (!module.edit("armorScope", scope, "")) throw new IllegalStateException("Invalid fixture armor scope " + scope);
        module.anchors(List.of(ModuleAnchor.create(heart, block, Direction.NORTH)));
        ArmorTestSupport.set(heart, module, modifier);
        return module;
    }

    private static VirtualModule singleFaceArmor(HeartBlockEntity heart, BlockPos block, double modifier) {
        var module = armor(heart, block, WEAK_POINT_FACE, modifier);
        if (!module.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, ""))
            throw new IllegalStateException("Could not configure a single face for the fixture");
        return module;
    }

    private static void region(GameTestHelper h, VirtualModule module) {
        h.assertTrue(module.edit("armorFaceRadius", .125, "") && module.edit("armorFaceOffsetU", .25, "")
                        && module.edit("armorFaceOffsetV", .15, ""), "Valid face region was rejected");
    }

    private static void checkRegion(GameTestHelper h, VirtualModule module) {
        h.assertTrue(module.value("armorScope") == WEAK_POINT_FACE && module.value("armorWholeBody") == 0
                        && module.value("armorFaceRadius") == .125 && module.value("armorFaceOffsetU") == .25
                        && module.value("armorFaceOffsetV") == .15
                        && module.armorRules().rows().getFirst().modifier() == 100,
                "Saved face scope, region, or existing rule changed");
    }

    private static void checkLegacyScope(GameTestHelper h, VirtualModule module, int mode) {
        var old = module.save();
        var settings = old.getCompound("Settings");
        for (var field : List.of("armorScope", "armorFaceRadius", "armorFaceOffsetU", "armorFaceOffsetV")) settings.remove(field);
        settings.putDouble("armorWholeBody", mode);
        var loaded = VirtualModule.load(old);
        var preset = ModulePreset.create(old);
        h.assertTrue(loaded.value("armorScope") == mode && loaded.value("armorWholeBody") == mode
                        && preset.value("armorScope") == mode && loaded.value("armorFaceRadius") == 0
                        && loaded.armorRules().rows().getFirst().modifier() == module.armorRules().rows().getFirst().modifier(),
                "Old armor scope or wireless rule semantics were changed: " + mode);
    }

    private static void activate(GameTestHelper h, Fixture fixture) {
        fixture.heart().tryActivate(TestActors.creative(h.getLevel()));
        h.assertTrue(fixture.heart().operational(), "Weak-point fixture did not activate");
    }

    private static Vec3 point(BlockPos block, Direction face, double u, double v) {
        double x = face == Direction.NORTH ? -u : u;
        return block.getCenter().add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5)).add(x, v, 0);
    }

    private static Vec3 normal(Fixture fixture, Direction face) {
        return fixture.body().logicalPose().transformNormal(Vec3.atLowerCornerOf(face.getNormal()));
    }

    private static void expectArrow(GameTestHelper h, Fixture fixture, BlockPos block, Direction face,
                                    double u, double v, float damage, String description) {
        var arrow = arrowAt(h, fixture, block, face, u, v);
        var ray = h.getLevel().clip(new ClipContext(arrow.position(), arrow.position().add(arrow.getDeltaMovement()),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow));
        if (damage == 0) {
            h.assertTrue(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(block) && ray.getDirection() == face
                            && BodyCombat.findDamageHeart(h.getLevel(), block) == fixture.heart(),
                    "Immunity probe did not contact the intended structure: " + description);
        }
        float before = fixture.heart().health().current();
        arrow.tick();
        arrow.discard();
        if (Math.abs(before - fixture.heart().health().current() - damage) >= .001) {
            var target = BodyCombat.findDamageHeart(h.getLevel(), block);
            description += "; expected contact " + block + "/" + face + ", ray " + ray.getType() + " " + ray.getBlockPos()
                    + "/" + ray.getDirection() + ", target state " + h.getLevel().getBlockState(block)
                    + ", probe returned fixture core " + (target == fixture.heart());
        }
        checkDamage(h, fixture.heart(), before, damage, description);
    }

    private static Arrow arrowAt(GameTestHelper h, Fixture fixture, BlockPos block, Direction face, double u, double v) {
        var surface = fixture.body().logicalPose().transformPosition(point(block, face, u, v));
        Vec3 outward = normal(fixture, face);
        var arrow = new Arrow(EntityType.ARROW, h.getLevel());
        arrow.setBaseDamage(2);
        arrow.setNoGravity(true);
        arrow.setPos(surface.add(outward.scale(1.4)));
        arrow.setDeltaMovement(outward.scale(-2.75));
        return arrow;
    }

    private static void expectMelee(GameTestHelper h, Fixture fixture, Direction face, double u, double v,
                                    float damage, String description) {
        ServerLevel level = h.getLevel();
        var player = TestActors.creative(level);
        player.setGameMode(GameType.SURVIVAL);
        player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1000);
        player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
        aimAt(player, fixture, fixture.mark(), face, u, v);
        player.setOnGround(true);
        if (damage == 0) assertAimedFace(h, player, fixture.mark(), face);
        float before = fixture.heart().health().current();
        player.gameMode.handleBlockBreakAction(fixture.mark(), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                face, level.getMaxBuildHeight(), 0);
        checkDamage(h, fixture.heart(), before, damage, description);
    }

    private static void aimAt(ServerPlayer player, Fixture fixture, BlockPos block, Direction face, double u, double v) {
        var aim = fixture.body().logicalPose().transformPosition(point(block, face, u, v));
        var eye = aim.add(normal(fixture, face).scale(2));
        Vec3 look = aim.subtract(eye);
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        player.setXRot((float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
    }

    private static void checkDamage(GameTestHelper h, HeartBlockEntity heart, float before, float damage,
                                    String description) {
        float dealt = before - heart.health().current();
        h.assertTrue(Math.abs(dealt - damage) < .001, description + " expected " + damage + ", received " + dealt);
    }

    private record Fixture(ServerSubLevel body, HeartBlockEntity heart) {
        BlockPos mark() {
            return heart.getBlockPos().above();
        }
    }
}
