package dev.sablelife.testing;

import com.google.gson.JsonParser;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.ownership.LoadedCoreIndex;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

@GameTestHolder("sablelife_scorched_guns_tests")
@PrefixGameTestTemplate(false)
public final class ScorchedGunsGameTests {
    // Select this namespace with one supported Scorched Guns port and its required dependencies installed.
    private static final String ROOT = "top.ribs.scguns.";
    private static final String TEMPLATE = "sablelife_scorched_guns_tests:combat";
    private static final float HEALTH = 1000;
    private static final String PISTOL = "umax_pistol";
    private static final String BUCKSHOT = "venturi";

    private record Fixture(HeartBlockEntity core, ServerPlayer owner) {}
    private enum Blast {
        ROCKET("rocket_rifle", "RocketEntity"), PLASMA("plasgun", "PlasmaProjectileEntity"),
        HE("blooper", "HeGrenadeRoundEntity"), MICROJET("gyrojet_pistol", "MicroJetEntity");
        final String gun, type;
        Blast(String gun, String type) { this.gun = gun; this.type = type; }
    }
    private record Shot(ServerPlayer shooter, List<Entity> rounds, Method damage) {
        float raw(Entity round) {
            return (float) invoke(damage, round);
        }
    }

    @GameTestGenerator
    public static List<TestFunction> nativeCases() {
        if (!ModList.get().isLoaded("scguns")) return Boolean.getBoolean("sablelife.scgunsVerifyAbsent")
                ? List.of(scenario("absent", ScorchedGunsGameTests::verifyAbsent)) : List.of();
        var cases = List.of(
                scenario("stock_catalog", ScorchedGunsGameTests::stockCatalog),
                scenario("body", h -> hit(h, 0, false, false)),
                scenario("receiver", h -> hit(h, 1, false, true)),
                scenario("overlap", h -> hit(h, 2, false, true)),
                scenario("hybrid_body", h -> hit(h, 2, true, false)),
                scenario("hybrid_receiver", h -> hit(h, 2, true, true)),
                scenario("terrain", ScorchedGunsGameTests::terrain),
                scenario("cancelled", ScorchedGunsGameTests::cancelled),
                scenario("body_pellets", h -> pellets(h, false)),
                scenario("receiver_pellets", h -> pellets(h, true)),
                direct("hardened", "gale", "HardenedBulletProjectileEntity"),
                direct("compact_advanced", "defender_pistol", "ProjectileEntity"),
                direct("standard_copper", "makeshift_rifle", "ProjectileEntity"),
                direct("shotgun_shell", "combat_shotgun", "ProjectileEntity"),
                direct("advanced", "cogloader", "AdvancedRoundProjectileEntity"),
                direct("gibbs", "locust", "GibbsRoundProjectileEntity"),
                direct("beowulf", "osgood_50", "BeowulfProjectileEntity"),
                direct("ramrod", "auvtomag", "RamrodProjectileEntity"),
                direct("hog", "freyr", "HogRoundProjectileEntity"),
                direct("shulkshot", "carapice", "ShulkshotProjectileEntity"),
                direct("syringe", "crusader", "SyringeProjectileEntity"),
                direct("osborne", "big_bore", "OsborneSlugProjectileEntity"),
                direct("krahg", "howler", "KrahgRoundProjectileEntity"),
                direct("bearpack", "brawler", "BearPackShellProjectileEntity"),
                direct("fire_round", "inquisitor", "FireRoundEntity"),
                direct("sculk_cell", "echoes_2", "SculkCellEntity"),
                direct("blaze_rod", "nervepinch", "BlazeRodProjectileEntity"),
                direct("needle", "nailer", roundVariant("NeedleProjectileEntity")),
                direct("flechette", "scratches", roundVariant("FlechetteProjectileEntity", "BuckshotProjectileEntity")),
                direct("frog_dart", "hyperbaria", roundVariant("FrogDartProjectileEntity")),
                scenario("turret_body", h -> arrowAttack(h, "basic_turret", 7.25f, false)),
                scenario("turret_receiver", h -> arrowAttack(h, "basic_turret", 7.25f, true)),
                scenario("npc_body", h -> arrowAttack(h, "brass_bolt", 8, false)),
                scenario("npc_receiver", h -> arrowAttack(h, "brass_bolt", 8, true)),
                scenario("niami_arrow", h -> arrowAttack(h, null, 0, false)),
                scenario("rocket_body", h -> blast(h, Blast.ROCKET, 0, false)),
                scenario("rocket_receiver", h -> blast(h, Blast.ROCKET, 2, false)),
                scenario("rocket_hybrid", h -> blast(h, Blast.ROCKET, 2, true)),
                scenario("plasma_body", h -> blast(h, Blast.PLASMA, 0, false)),
                scenario("plasma_receiver", h -> blast(h, Blast.PLASMA, 2, false)),
                scenario("plasma_hybrid", h -> blast(h, Blast.PLASMA, 2, true)),
                scenario("he_body", h -> blast(h, Blast.HE, 0, false)),
                scenario("he_hybrid", h -> blast(h, Blast.HE, 2, true)),
                scenario("microjet_body", h -> blast(h, Blast.MICROJET, 0, false)),
                scenario("microjet_hybrid", h -> blast(h, Blast.MICROJET, 2, true)),
                scenario("shotball_body", h -> shotball(h, false)),
                scenario("shotball_overlap", h -> shotball(h, true)),
                scenario("thrown_shotball", ScorchedGunsGameTests::thrownShotball),
                scenario("lightning_body", h -> hit(h, 0, false, false, "teslock_rifle", "LightningProjectileEntity")),
                scenario("lightning_receiver", h -> hit(h, 2, false, true, "teslock_rifle", "LightningProjectileEntity")),
                scenario("shatter_ray_body", h -> shatter(h, false, false)),
                scenario("shatter_ray_receiver", h -> shatter(h, true, false)),
                scenario("shatter_visual", h -> shatter(h, false, true)),
                scenario("beam_body", h -> rayAttack(h, "shard_culler", 160, false)),
                scenario("beam_receiver", h -> rayAttack(h, "shard_culler", 160, true)),
                scenario("beam_semi_body", h -> rayAttack(h, "laser_musket", 610, false)),
                scenario("beam_semi_receiver", h -> rayAttack(h, "laser_musket", 610, true)),
                scenario("melee_body", h -> rayAttack(h, "brawler", 0, false)),
                scenario("melee_receiver", h -> rayAttack(h, "brawler", 0, true)));
        String requested = System.getProperty("sablelife.scgunsTestCases", "");
        if (requested.isBlank()) return cases;
        var names = Arrays.asList(requested.split(","));
        return cases.stream().filter(test -> names.contains(test.testName().substring("scguns_native_".length()))).toList();
    }

    private static TestFunction scenario(String name, Consumer<GameTestHelper> run) {
        return new TestFunction("scguns_native_" + name, "scguns_native_" + name, TEMPLATE,
                name.startsWith("beam_") ? 1400 : 110, 0, true, run);
    }

    private static TestFunction direct(String name, String weapon, String type) {
        return scenario(name, h -> hit(h, 0, false, false, weapon, type));
    }

    private static String roundVariant(String type) {
        return roundVariant(type, "ProjectileEntity");
    }

    private static String roundVariant(String elmo, String sadeast) {
        String version = ModList.get().getModContainerById("scguns").orElseThrow().getModInfo().getVersion().toString();
        return version.contains("+") ? elmo : sadeast;
    }

    private static void verifyAbsent(GameTestHelper h) {
        var fixture = fixture(h, 0, false, false);
        try {
            h.assertTrue(fixture.core().damageAt(fixture.core().getBlockPos(), 7, fixture.owner()),
                    "Ordinary Sable Life damage failed without SG2");
            assertLoss(h, fixture.core(), 7);
            h.succeed();
        } finally {
            fixture.core().resetForCreative(fixture.owner());
        }
    }

    private static void rayAttack(GameTestHelper h, String weapon, long cooldownMs, boolean receivers) {
        var fixture = fixture(h, receivers ? 2 : 0, false, receivers);
        boolean beam = cooldownMs > 0;
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            Vec3 target = targeting(core, receivers);
            var attacker = armedPlayer(h, weapon, target.add(0, 0, beam ? -3 : -1.75));
            if (beam) {
                // One port opens the beam on the first request but waits for its native damage interval.
                shootNative(attacker, 0);
                core.modules().damageBoxes.flush(core);
                assertCredit(h, core, attacker, HEALTH - core.health().current());
                long retryAt = Util.getMillis() + cooldownMs;
                h.startSequence().thenWaitUntil(() -> h.assertTrue(Util.getMillis() >= retryAt,
                                "Waiting for the stock wall-clock firearm cooldown"))
                        .thenExecute(() -> finishRayAttack(h, fixture, attacker, weapon, true, receivers));
            } else finishRayAttack(h, fixture, attacker, weapon, false, receivers);
        });
    }

    private static void finishRayAttack(GameTestHelper h, Fixture fixture, ServerPlayer attacker, String weapon,
                                        boolean beam, boolean receivers) {
        var core = fixture.core();
        try {
            float healthBefore = core.health().current();
            double creditBefore = core.recentDamage(attacker.getUUID(), h.getLevel().getGameTime());
            core.modules().damageBoxes.tick(core);
            setShooterPosition(attacker, targeting(core, receivers).add(0, 0, beam ? -3 : -1.75));
            if (beam) shootNative(attacker, 0);
            else invoke(method(type("client.handler.MeleeAttackHandler"), "performMeleeAttack", ServerPlayer.class), null, attacker);
            core.modules().damageBoxes.flush(core);
            float lost = healthBefore - core.health().current();
            h.assertTrue(lost > 0, "Native " + (beam ? "beam" : "melee") + " caused no " + (receivers ? "receiver" : "body") + " damage");
            assertCredit(h, core, attacker, creditBefore + lost);
            System.out.println("SCGUNS_RAY_ATTACK weapon=" + weapon + " receiver=" + receivers + " lastLoss=" + lost
                    + " totalLoss=" + (HEALTH - core.health().current()));
            h.succeed();
        } finally {
            if (beam) invoke(method(type("common.network.ServerPlayHandler"), "handleStopBeam", ServerPlayer.class), null, attacker);
            core.resetForCreative(fixture.owner());
        }
    }

    private static void arrowAttack(GameTestHelper h, String nativeId, float nativeDamage, boolean receivers) {
        var fixture = fixture(h, receivers ? 2 : 0, false, receivers);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            Vec3 target = receivers ? core.modules().damageBoxes.entities().getFirst().getBoundingBox().getCenter() : bodyCenter(core);
            Vec3 origin = target.add(0, 0, -3);
            AbstractArrow arrow;
            if (nativeId == null) {
                var shot = shoot(h, "niami", origin);
                h.assertTrue(shot.rounds().size() == 1 && shot.rounds().getFirst() instanceof AbstractArrow,
                        "Stock Niami did not fire its native arrow");
                arrow = (AbstractArrow)shot.rounds().getFirst();
            } else {
                var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("scguns", nativeId));
                var spawned = type.create(h.getLevel());
                h.assertTrue(spawned instanceof AbstractArrow, "Stock SG2 arrow unavailable: " + nativeId);
                arrow = (AbstractArrow)spawned;
                arrow.setBaseDamage(7.25);
                arrow.setPos(origin);
                h.assertTrue(h.getLevel().addFreshEntity(arrow), "Could not add stock SG2 arrow to the actual level");
            }
            try {
                arrow.setCritArrow(false);
                arrow.setNoGravity(true);
                float expected = nativeId == null ? Mth.ceil(6 * arrow.getBaseDamage()) : nativeDamage;
                float accepted = fireAt(h, core, List.of(arrow), target, receivers, expected);
                assertLoss(h, core, accepted);
                if (nativeId != null) h.assertTrue(Math.abs(expected - accepted) < .02f, "Native arrow profile used the vanilla velocity multiplier");
                h.succeed();
            } finally {
                arrow.discard();
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static void blast(GameTestHelper h, Blast kind, int receivers, boolean hybrid) {
        boolean elevated = receivers > 0 && !hybrid;
        var fixture = fixture(h, receivers, hybrid, elevated);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            Vec3 target = targeting(core, elevated);
            Vec3 center = target.add(0, 0, -.6);
            var shot = shoot(h, kind.gun, target.add(0, 0, -4));
            try {
                var round = shot.rounds().getFirst();
                assertRound(h, round, kind.type);
                round.setPos(center);
                float raw = shot.raw(round);
                if (kind == Blast.ROCKET) {
                    invoke(method(type("entity.projectile.ProjectileEntity"), "createRocketExplosion",
                            Entity.class, float.class, float.class, boolean.class), null, round, 4F, 16F, false);
                } else invoke(method(round.getClass(), "onExpired"), round);
                core.modules().damageBoxes.flush(core);
                float lost = HEALTH - core.health().current();
                if (kind == Blast.ROCKET) assertLoss(h, core, 16);
                else if (kind == Blast.HE) assertLoss(h, core, raw);
                else h.assertTrue(lost > 0 && lost <= Math.max(raw, 7) + .02f,
                        "Native " + kind + " blast was lost or overcharged: " + lost);
                System.out.println("SCGUNS_BLAST type=" + kind + " receivers=" + receivers
                        + " hybrid=" + hybrid + " coreLoss=" + lost);
                h.succeed();
            } finally {
                shot.rounds().forEach(Entity::discard);
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static void shatter(GameTestHelper h, boolean receivers, boolean visualOnly) {
        var fixture = fixture(h, receivers ? 2 : 0, false, receivers);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            var target = targeting(core, receivers);
            var shot = shoot(h, "homemaker", target.add(0, 0, -3));
            var round = shot.rounds().getFirst();
            try {
                assertRound(h, round, "ShatterRoundProjectileEntity");
                if (visualOnly) {
                    invoke(privateMethod(round.getClass(), "createCentralExplosion", Vec3.class), round, target.add(0, 0, -.7));
                } else {
                    invoke(privateMethod(round.getClass(), "traceShrapnelRay", Vec3.class, Vec3.class, float.class, int.class),
                            round, target.add(0, 0, -3), target.add(0, 0, 3), 5F, 0);
                }
                core.modules().damageBoxes.flush(core);
                float lost = HEALTH - core.health().current();
                if (visualOnly) assertLoss(h, core, 0);
                else h.assertTrue(lost > 0 && lost <= 5.02F, "Native Shatter shrapnel was lost or overcharged: " + lost);
                h.succeed();
            } finally {
                shot.rounds().forEach(Entity::discard);
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static void shotball(GameTestHelper h, boolean receivers) {
        var fixture = fixture(h, receivers ? 2 : 0, false, receivers);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            Vec3 target = receivers ? core.modules().damageBoxes.entities().getFirst().getBoundingBox().getCenter() : bodyCenter(core);
            var shot = shoot(h, "hullbreaker", target.add(0, 0, -3));
            var round = shot.rounds().getFirst();
            assertRound(h, round, "ShotballProjectileEntity");
            float first = fireAt(h, core, List.of(round), target, receivers, shotballDamage(shot, round));
            assertLoss(h, core, first);
            h.assertTrue(first > 0 && !round.isRemoved(), "First native Shotball impact did not leave a bouncing round");
            round.setPos(target.add(0, 0, -8));
            round.setDeltaMovement(Vec3.ZERO);
            h.runAfterDelay(4, () -> {
                try {
                    core.modules().damageBoxes.tick(core);
                    Vec3 current = receivers ? core.modules().damageBoxes.entities().getFirst().getBoundingBox().getCenter() : bodyCenter(core);
                    round.setPos(current.add(0, 0, -3));
                    float next = fireAt(h, core, List.of(round), current, receivers, shotballDamage(shot, round));
                    h.assertTrue(next > 0, "Second native Shotball bounce lost its damage");
                    assertLoss(h, core, first + next);
                    assertCredit(h, core, shot, first + next);
                    h.succeed();
                } finally {
                    shot.rounds().forEach(Entity::discard);
                    core.resetForCreative(fixture.owner());
                }
            });
        });
    }

    private static float shotballDamage(Shot shot, Entity round) {
        return shot.raw(round) * nativeFloat(round, "currentDamageMultiplier");
    }

    private static void thrownShotball(GameTestHelper h) {
        var fixture = fixture(h, 0, false, false);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            var target = bodyCenter(core);
            var shooter = TestActors.creative(h.getLevel());
            var nativeType = type("entity.throwable.ThrowableShotballEntity");
            Entity round = null;
            try {
                round = (Entity) nativeType.getConstructor(Level.class, LivingEntity.class).newInstance(h.getLevel(), shooter);
                var damage = method(nativeType, "getCurrentDamage");
                float expected = ((Number) invoke(damage, round)).floatValue();
                h.assertTrue(Float.isFinite(expected) && expected > 0, "Native thrown Shotball has non-positive damage");
                round.setPos(target.add(0, 0, -3));
                h.assertTrue(h.getLevel().addFreshEntity(round), "Could not spawn stock thrown Shotball");
                fly(round, target);
                core.modules().damageBoxes.flush(core);
                assertLoss(h, core, expected);
                h.assertTrue(!round.isRemoved(), "Native thrown Shotball did not survive its bounce");
                h.succeed();
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not create the native thrown Shotball", failure);
            } finally {
                if (round != null) round.discard();
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static float nativeFloat(Entity round, String name) {
        try {
            var field = round.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return ((Number) field.get(round)).floatValue();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not read native projectile fixture field " + name, failure);
        }
    }

    private static void stockCatalog(GameTestHelper h) {
        var resources = h.getLevel().getServer().getResourceManager().listResources("guns",
                key -> key.getNamespace().equals("scguns") && key.getPath().endsWith(".json"));
        var modes = new TreeMap<String, Integer>();
        var ammo = new TreeMap<String, Integer>();
        var gunType = type("item.GunItem");
        for (var entry : resources.entrySet()) {
            var path = entry.getKey().getPath();
            var item = ResourceLocation.fromNamespaceAndPath("scguns", path.substring("guns/".length(), path.length() - 5));
            h.assertTrue(gunType.isInstance(BuiltInRegistries.ITEM.get(item)), "Stock SG2 gun profile lacks a registered GunItem: " + item);
            try (var reader = entry.getValue().openAsReader()) {
                var profile = JsonParser.parseReader(reader).getAsJsonObject();
                modes.merge(profile.getAsJsonObject("general").get("fireMode").getAsString(), 1, Integer::sum);
                ammo.merge(profile.getAsJsonObject("projectile").get("item").getAsString(), 1, Integer::sum);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
        h.assertTrue(resources.size() >= 141 && modes.size() >= 6 && ammo.size() >= 34,
                "Unexpectedly incomplete stock SG2 catalog: " + resources.size() + " profiles, " + modes + ", " + ammo);
        System.out.println("SCGUNS_STOCK_CATALOG profiles=" + resources.size() + " fireModes=" + modes + " ammunition=" + ammo);
        h.succeed();
    }

    private static Fixture fixture(GameTestHelper h, int receivers, boolean hybrid, boolean elevated) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 32, 4));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        h.assertTrue(core != null && core.configure(HEALTH, 60), "Could not configure native SG2 test core");
        for (int i = 0; i < receivers; i++) {
            var module = core.modules().add("entity_hitbox");
            module.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
            module.edit("hitboxDamageMode", hybrid ? 1 : 0, "");
            module.edit("hitboxOffsetY", elevated ? 4 : 0, "");
            module.edit("hitboxOffsetZ", elevated ? 0 : .25, "");
        }
        var owner = TestActors.creative(level);
        core.tryActivate(owner);
        core.relations().targetDamagePriority(true);
        h.assertTrue(core.operational(), "Core did not activate in SG2 test");
        LoadedCoreIndex.observe(core);
        var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
        pipeline.teleport(body, new Vector3d(body.logicalPose().position()).add(.4, .2, 0), new Quaterniond().rotateY(.3));
        return new Fixture(core, owner);
    }

    private static void hit(GameTestHelper h, int receivers, boolean hybrid, boolean elevated) {
        hit(h, receivers, hybrid, elevated, PISTOL, "BasicBulletProjectileEntity");
    }

    private static void hit(GameTestHelper h, int receivers, boolean hybrid, boolean elevated, String weapon, String projectileType) {
        var fixture = fixture(h, receivers, hybrid, elevated);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            var boxes = core.modules().damageBoxes.entities();
            h.assertTrue(boxes.size() == receivers, "Receiver fixture lost a hitbox");
            if (receivers == 2) h.assertTrue(boxes.getFirst().getBoundingBox().intersects(boxes.getLast().getBoundingBox()),
                    "Receiver fixture failed to overlap its hitboxes");
            Vec3 target = elevated ? boxes.getFirst().getBoundingBox().getCenter() : bodyCenter(core);
            var shot = shoot(h, weapon, target.add(0, 0, -3));
            try {
                if (weapon.equals(PISTOL) || weapon.equals("gale"))
                    h.assertTrue(shot.rounds().size() == 1, "Expected exactly one native projectile for " + weapon);
                var round = shot.rounds().getFirst();
                assertRound(h, round, projectileType);
                float raw = projectileType.equals("LightningProjectileEntity") ? nativeFloat(round, "currentDamage") : shot.raw(round);
                h.assertTrue(Float.isFinite(raw) && (weapon.equals("crusader") ? raw == 0 : raw > 0),
                        "Configured SG2 round has unexpected damage: " + weapon + " = " + raw);
                float expected = fireAt(h, core, List.of(round), target, elevated, raw);
                assertLoss(h, core, expected);
                assertCredit(h, core, shot, expected);
                if (weapon.equals(PISTOL)) h.assertTrue(round.isRemoved(), "Pistol round continued past its impact");
                h.succeed();
            } finally {
                shot.rounds().forEach(Entity::discard);
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static void terrain(GameTestHelper h) {
        var fixture = fixture(h, 2, true, false);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            Vec3 target = bodyCenter(core);
            var wall = BlockPos.containing(target.add(0, 0, -1.7));
            h.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var shot = shoot(h, PISTOL, target.add(0, 0, -3));
            try {
                var round = shot.rounds().getFirst();
                fly(round, target);
                core.modules().damageBoxes.flush(core);
                h.assertTrue(round.isRemoved(), "Native bullet did not stop at terrain");
                assertLoss(h, core, 0);
                assertCredit(h, core, shot, 0);
                h.succeed();
            } finally {
                shot.rounds().forEach(Entity::discard);
                h.getLevel().removeBlock(wall, false);
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static void cancelled(GameTestHelper h) {
        var fixture = fixture(h, 0, false, false);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            var target = bodyCenter(core);
            var shot = shoot(h, PISTOL, target.add(0, 0, -3));
            var round = shot.rounds().getFirst();
            Class<? extends Event> hit = type("event.GunProjectileHitEvent").asSubclass(Event.class);
            var source = method(hit, "getProjectile");
            int[] seen = {0};
            Consumer<Event> cancel = event -> {
                if (invoke(source, event) == round) {
                    seen[0]++;
                    ((ICancellableEvent) event).setCanceled(true);
                }
            };
            Runnable unregister = addHitListener(hit, cancel);
            try {
                fly(round, target);
                core.modules().damageBoxes.flush(core);
                h.assertTrue(seen[0] > 0, "SG2 never posted its native impact event");
                assertLoss(h, core, 0);
                assertCredit(h, core, shot, 0);
                h.succeed();
            } finally {
                unregister.run();
                shot.rounds().forEach(Entity::discard);
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static <E extends Event> Runnable addHitListener(Class<E> type, Consumer<Event> callback) {
        Consumer<E> listener = callback::accept;
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, type, listener);
        return () -> NeoForge.EVENT_BUS.unregister(listener);
    }

    private static void pellets(GameTestHelper h, boolean receivers) {
        var fixture = fixture(h, receivers ? 2 : 0, false, receivers);
        h.runAfterDelay(3, () -> {
            var core = fixture.core();
            core.modules().damageBoxes.tick(core);
            var target = receivers ? core.modules().damageBoxes.entities().getFirst().getBoundingBox().getCenter() : bodyCenter(core);
            var shot = shoot(h, BUCKSHOT, target.add(0, 0, -3));
            try {
                h.assertTrue(shot.rounds().size() >= 2, "Venturi did not spawn two native rounds");
                var first = shot.rounds().get(0);
                var second = shot.rounds().get(1);
                assertRound(h, first, "BuckshotProjectileEntity");
                assertRound(h, second, "BuckshotProjectileEntity");
                float combined = shot.raw(first) + shot.raw(second);
                h.assertTrue(Float.isFinite(combined) && combined > 0, "Configured SG2 pellets have no positive damage");
                float expected = fireAt(h, core, List.of(first, second), target, receivers, combined);
                assertLoss(h, core, expected);
                assertCredit(h, core, shot, expected);
                h.assertTrue(first.isRemoved() && second.isRemoved(), "Both native projectiles did not stop");
                System.out.println("SCGUNS_PELLETS receiver=" + receivers + " coreLoss=" + (HEALTH - core.health().current())
                        + " combinedNative=" + expected);
                h.succeed();
            } finally {
                shot.rounds().forEach(Entity::discard);
                core.resetForCreative(fixture.owner());
            }
        });
    }

    private static Vec3 bodyCenter(HeartBlockEntity core) {
        return SableBodyProbe.toWorld(core.getLevel(), core.getBlockPos().getCenter());
    }

    private static Vec3 targeting(HeartBlockEntity core, boolean elevated) {
        return elevated ? core.modules().damageBoxes.entities().getFirst().getBoundingBox().getCenter() : bodyCenter(core);
    }

    private static Shot shoot(GameTestHelper h, String weapon, Vec3 origin) {
        var shooter = armedPlayer(h, weapon, origin);
        Class<?> projectile = type("entity.projectile.ProjectileEntity");
        Method owner = method(projectile, "getShooter");
        var rounds = new ArrayList<Entity>();
        Consumer<EntityJoinLevelEvent> capture = event -> {
            var entity = event.getEntity();
            if (event.getLevel() != h.getLevel() || event.isCanceled()) return;
            if (projectile.isInstance(entity) && invoke(owner, entity) == shooter
                    || entity instanceof AbstractArrow arrow && arrow.getOwner() == shooter) {
                h.assertTrue(entity.position().distanceToSqr(origin) < 16, "Native round spawned far from the shooter: " + entity.position());
                rounds.add(entity);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, capture);
        try {
            // One tested port ticks the round immediately inside its server fire handler. Aim that step away.
            shootNative(shooter, 180);
        } finally {
            NeoForge.EVENT_BUS.unregister(capture);
        }
        h.assertTrue(!rounds.isEmpty(), "Native SG2 server fire handler spawned no projectiles for " + weapon);
        for (var round : rounds) {
            h.assertTrue(round.level() == h.getLevel() && !round.isRemoved(), "Native round was not alive in its world");
            // Retain the registered gun/ammo, shooter, and native impact logic. Remove spread from the fixture.
            round.setPos(origin);
        }
        return new Shot(shooter, rounds, method(projectile, "getDamage"));
    }

    private static ServerPlayer armedPlayer(GameTestHelper h, String weapon, Vec3 origin) {
        var shooter = TestActors.creative(h.getLevel());
        setShooterPosition(shooter, origin);
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("scguns", weapon));
        h.assertTrue(type("item.GunItem").isInstance(item), "Native SG2 gun not registered: " + weapon);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        return shooter;
    }

    private static void setShooterPosition(ServerPlayer shooter, Vec3 origin) {
        shooter.setPos(origin.add(0, -shooter.getEyeHeight(), 0));
        // SG2 spawns a native round at the interpolation midpoint between current and previous shooter coordinates.
        shooter.setOldPosAndRot();
    }

    private static void shootNative(ServerPlayer shooter, float yaw) {
        Class<?> packet = type("network.message.C2SMessageShoot");
        try {
            Object message = packet.getConstructor(float.class, float.class).newInstance(yaw, 0F);
            invoke(method(type("common.network.ServerPlayHandler"), "handleShoot", packet, ServerPlayer.class), null, message, shooter);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not invoke native SG2 shoot packet handler", failure);
        }
    }

    private static void assertRound(GameTestHelper h, Entity round, String expected) {
        h.assertTrue(round.getClass().getSimpleName().equals(expected),
                "Unexpected native projectile: expected " + expected + ", got " + round.getClass().getName());
    }

    private static void fly(Entity round, Vec3 target) {
        round.setDeltaMovement(target.subtract(round.position()).normalize().scale(6));
        round.tick();
    }

    private static float fireAt(GameTestHelper h, HeartBlockEntity core, List<Entity> rounds, Vec3 target,
                                boolean receiverOnly, float bodyDamage) {
        var incoming = new HashMap<UUID, Float>();
        Consumer<LivingIncomingDamageEvent> observe = event -> {
            if (event.getEntity() instanceof dev.sablelife.combat.EntityHitbox box && box.core() == core
                    && rounds.contains(event.getSource().getDirectEntity())) {
                incoming.putIfAbsent(event.getSource().getDirectEntity().getUUID(), event.getAmount());
            }
        };
        if (receiverOnly) NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, observe);
        try {
            rounds.forEach(round -> fly(round, target));
            core.modules().damageBoxes.flush(core);
        } finally {
            if (receiverOnly) NeoForge.EVENT_BUS.unregister(observe);
        }
        if (!receiverOnly) return bodyDamage;
        h.assertTrue(incoming.size() == rounds.size(), "Not every native round reached a receiver: " + incoming.size());
        return (float) incoming.values().stream().mapToDouble(Float::doubleValue).sum();
    }

    private static void assertLoss(GameTestHelper h, HeartBlockEntity core, float expected) {
        float actual = HEALTH - core.health().current();
        h.assertTrue(Math.abs(actual - expected) < .02f, "SG2 impact HP loss expected " + expected + ", got " + actual);
    }

    private static void assertCredit(GameTestHelper h, HeartBlockEntity core, Shot shot, float expected) {
        assertCredit(h, core, shot.shooter(), expected);
    }

    private static void assertCredit(GameTestHelper h, HeartBlockEntity core, ServerPlayer shooter, double expected) {
        double actual = core.recentDamage(shooter.getUUID(), h.getLevel().getGameTime());
        h.assertTrue(Math.abs(actual - expected) < .02, "SG2 shooter credit expected " + expected + ", got " + actual);
    }

    private static Class<?> type(String name) {
        try {
            return Class.forName(ROOT + name);
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("Unsupported SG2 test runtime: " + name, failure);
        }
    }

    private static Method method(Class<?> type, String name, Class<?>... arguments) {
        try {
            return type.getMethod(name, arguments);
        } catch (NoSuchMethodException failure) {
            throw new IllegalStateException("Unsupported SG2 test runtime: " + name, failure);
        }
    }

    private static Method privateMethod(Class<?> type, String name, Class<?>... arguments) {
        try {
            var found = type.getDeclaredMethod(name, arguments);
            found.setAccessible(true);
            return found;
        } catch (NoSuchMethodException failure) {
            throw new IllegalStateException("Unsupported SG2 test runtime: " + name, failure);
        }
    }

    private static Object invoke(Method operation, Object receiver, Object... arguments) {
        try {
            return operation.invoke(receiver, arguments);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Native SG2 action failed: " + operation, failure);
        }
    }
}
