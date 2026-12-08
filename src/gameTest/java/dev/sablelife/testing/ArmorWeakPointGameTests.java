package dev.sablelife.testing;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ArmorRules.HitType;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.ModuleArmor;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

@GameTestHolder("sablelife_defense_tests")
@PrefixGameTestTemplate(false)
public final class ArmorWeakPointGameTests {
    private static final int MARKED_PART = 0;
    private static final int WHOLE_BODY = 1;
    private static final int WEAK_POINT_FACE = 2;

    @GameTest(template = "combat", batch = "weak_point_face_native", timeoutTicks = 80)
    public static void NativeArrowsAndAimedMeleeDistinguishFaceBlockAndCircle(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        armor(heart, fixture.mark(), MARKED_PART, -50);
        var weakPoint = armor(heart, fixture.mark(), WEAK_POINT_FACE, 100);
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
        var weakPoint = armor(fixture.heart(), fixture.mark(), WEAK_POINT_FACE, 100);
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

    @GameTest(template = "combat", batch = "weak_point_face_fallback", timeoutTicks = 80)
    public static void WeakPointsUseOwnPriorityWithoutGuessingFromCoarseHit(GameTestHelper h) {
        var fixture = fixture(h);
        var heart = fixture.heart();
        var mark = fixture.mark();
        armor(heart, mark, MARKED_PART, -50);
        armor(heart, mark, WHOLE_BODY, -25);
        var first = armor(heart, mark, WEAK_POINT_FACE, 100);
        var second = armor(heart, mark, WEAK_POINT_FACE, 50);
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
        var weakPoint = armor(heart, target, WEAK_POINT_FACE, 100);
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
        var weakPoint = armor(heart, fixture.mark(), WEAK_POINT_FACE, 100);
        region(h, weakPoint);
        var anchor = weakPoint.anchors().getFirst();

        var saved = VirtualModule.load(weakPoint.save());
        checkRegion(h, saved);
        h.assertTrue(saved.anchors().equals(weakPoint.anchors()), "Module save lost original mark or face");
        var preset = ModulePreset.create(weakPoint.save());
        checkRegion(h, preset);
        h.assertTrue(preset.anchors().isEmpty() && preset.armorRules().rows().getFirst().channel() == 0,
                "Preset copied a foreign plot or wireless binding");

        var blueprint = PhotomancyRespawnBridge.capture(heart, ModuleArena.corePosition(heart));
        h.assertTrue(blueprint != null, "Native blueprint capture failed");
        var decoded = SableBlueprint.loadWithDiagnostics(blueprint);
        h.assertTrue(decoded.diagnostics().isEmpty(), "Native blueprint decode failed: " + decoded.diagnostics());
        var placed = SableBlueprintPlacer.place(h.getLevel(), decoded.blueprint(), ModuleArena.corePosition(heart).add(14, 0, 0));
        h.assertTrue(placed.placedSubLevels() == 1 && placed.diagnostics().isEmpty(), "Native blueprint placement failed: " + placed.diagnostics());
        var body = (ServerSubLevel) SubLevelContainer.getContainer(h.getLevel()).getSubLevel(placed.subLevelUuidMap().values().iterator().next());
        var newHeart = (HeartBlockEntity) h.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
        var newWeakPoint = newHeart.modules().all().stream().filter(m -> m.value("armorScope") == WEAK_POINT_FACE).findFirst().orElseThrow();
        checkRegion(h, newWeakPoint);
        var mapped = newWeakPoint.anchors().getFirst();
        h.assertTrue(mapped.bodyId().equals(body.getUniqueId()) && !mapped.bodyId().equals(anchor.bodyId())
                        && mapped.offset().equals(anchor.offset()) && mapped.face() == anchor.face(),
                "New blueprint kept a foreign mark or lost its local face");
        var newFixture = new Fixture(body, newHeart);
        activate(h, newFixture);
        h.runAfterDelay(4, () -> {
            expectArrow(h, newFixture, newFixture.mark(), Direction.NORTH, .25, .15, 12, "Mapped blueprint region");
            expectArrow(h, newFixture, newFixture.mark(), Direction.SOUTH, .25, .15, 3, "Mapped blueprint opposite face");
            h.succeed();
        });
    }

    private static Fixture fixture(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 18, 4));
        var mark = pos.above();
        var end = mark.east();
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(mark, Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(end, Blocks.IRON_BLOCK.defaultBlockState());
        var body = (ServerSubLevel) SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, mark, end),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), end.getX(), end.getY(), end.getZ()));
        var heart = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        heart.configure(1000, 60);
        return new Fixture(body, heart);
    }

    private static VirtualModule armor(HeartBlockEntity heart, BlockPos block, int scope, double modifier) {
        var module = heart.modules().add("armor");
        if (!module.edit("armorScope", scope, "")) throw new IllegalStateException("Invalid fixture armor scope " + scope);
        module.anchors(List.of(ModuleAnchor.create(heart, block, Direction.NORTH)));
        ArmorTestSupport.set(heart, module, modifier);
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
        float before = fixture.heart().health().current();
        arrow.tick();
        arrow.discard();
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
        var aim = fixture.body().logicalPose().transformPosition(point(fixture.mark(), face, u, v));
        var eye = aim.add(normal(fixture, face).scale(2));
        Vec3 look = aim.subtract(eye);
        var player = TestActors.creative(level);
        player.setGameMode(GameType.SURVIVAL);
        player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1000);
        player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        player.setXRot((float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
        player.setOnGround(true);
        float before = fixture.heart().health().current();
        player.gameMode.handleBlockBreakAction(fixture.mark(), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                face, level.getMaxBuildHeight(), 0);
        checkDamage(h, fixture.heart(), before, damage, description);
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
