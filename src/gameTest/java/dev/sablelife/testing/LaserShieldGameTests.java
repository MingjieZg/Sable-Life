package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleCombat;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModuleLaser;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

@GameTestHolder("sablelife_blast_tests")
@PrefixGameTestTemplate(false)
public final class LaserShieldGameTests {
    private static final String OPTION = ModuleFields.LASER_BLOCKABLE;
    private static final float DAMAGE = 6;

    @GameTest(template = "combat", batch = "laser_shield_configuration")
    public static void ShieldOptionIsOffForNewAndLegacyLasers(GameTestHelper h) {
        var laser = new VirtualModule("laser");
        h.assertTrue(laser.value(OPTION) == 0, "The new laser default changed");
        h.assertTrue(laser.edit(OPTION, 1, "") && VirtualModule.load(laser.save()).value(OPTION) == 1,
                "Enabled blocking did not survive a save");
        var legacy = laser.save();
        legacy.getCompound("Settings").remove(OPTION);
        h.assertTrue(VirtualModule.load(legacy).value(OPTION) == 0, "Legacy lasers became shield-blockable");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "laser_shield_stops_beam")
    public static void FrontalShieldProtectsRearTargetAndTerrain(GameTestHelper h) throws ReflectiveOperationException {
        var core = SlashGuardGameTests.core(h);
        var laser = configure(core);
        var timer = shieldTimer();
        laser.edit("laserBreakBlocks", 1, "");
        core.tryActivate(TestActors.creative(h.getLevel()));
        try {
            verifyFixedBeam(h, core, laser, timer, true, true, true);
            verifyFixedBeam(h, core, laser, timer, true, false, true);
            verifyFixedBeam(h, core, laser, timer, true, true, false);
            verifyFixedBeam(h, core, laser, timer, false, true, true);
            h.succeed();
        } finally {
            laser.edit("enabled", 0, "");
        }
    }

    @GameTest(template = "combat", batch = "laser_shield_thickness")
    public static void ThickerBeamCanReachAnOffAxisShield(GameTestHelper h) throws ReflectiveOperationException {
        var core = SlashGuardGameTests.core(h);
        var laser = configure(core);
        laser.edit(OPTION, 1, "");
        var start = ModuleCombat.nozzle(core, laser);
        var guard = guard(h, start.add(.55, -.75, 3), start, true, true, shieldTimer());
        var rear = pig(h, start.add(0, -.45, 6));
        core.tryActivate(TestActors.creative(h.getLevel()));
        var runtime = new ModuleLaser();
        try {
            laser.edit("beamWidth", .1, "");
            runtime.tick(core);
            h.assertTrue(guard.shield().getDamageValue() == 0 && rear.getHealth() < rear.getMaxHealth(),
                    "The thin beam hit the off-axis shield or missed the rear target");
            runtime.clear();
            rear.invulnerableTime = 0;
            rear.setHealth(rear.getMaxHealth());
            rear.setPos(start.add(0, -.45, 6));
            laser.edit("beamWidth", 1.2, "");
            runtime.tick(core);
            h.assertTrue(guard.shield().getDamageValue() > 0 && guard.player().getHealth() == 20
                            && rear.getHealth() == rear.getMaxHealth(), "The thick beam passed the off-axis shield");
            h.succeed();
        } finally {
            runtime.clear();
            laser.edit("enabled", 0, "");
            dispose(h, guard, rear);
        }
    }

    @GameTest(template = "combat", batch = "laser_shield_each_beam")
    public static void AShieldStopsOnlyItsOwnTrackingBeam(GameTestHelper h) throws ReflectiveOperationException {
        var core = SlashGuardGameTests.core(h);
        var laser = configure(core);
        laser.edit(OPTION, 1, "");
        laser.edit("laserAim", 1, "");
        laser.edit("target", 1, "");
        laser.edit("targetMultiple", 1, "");
        var start = ModuleCombat.nozzle(core, laser);
        var guard = guard(h, start.add(0, -.75, 3), start, true, true, shieldTimer());
        var covered = pig(h, start.add(0, -.45, 7));
        var clear = pig(h, start.add(4, -.45, 6));
        h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(start.add(0, 0, 4))).isAir(),
                "Fixture has a world block on the shielded lane");
        core.tryActivate(TestActors.creative(h.getLevel()));
        var runtime = new ModuleLaser();
        try {
            runtime.tick(core);
            h.assertTrue(runtime.beamCount(laser.id()) == 2 && guard.shield().getDamageValue() == 0
                            && guard.player().getHealth() == 20 && covered.getHealth() == covered.getMaxHealth()
                            && clear.getHealth() < clear.getMaxHealth(),
                    "A mobs-only beam bypassed or wore the shield, or the separate beam stopped");
            h.succeed();
        } finally {
            runtime.clear();
            laser.edit("enabled", 0, "");
            dispose(h, guard, covered, clear);
        }
    }

    @GameTest(template = "combat", batch = "laser_shield_hit_cadence", timeoutTicks = 35)
    public static void ShieldWearUsesHitIntervalsAndNotEveryBeamTick(GameTestHelper h) throws ReflectiveOperationException {
        h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(3, 39, 3)), Blocks.OBSIDIAN.defaultBlockState());
        var core = SlashGuardGameTests.core(h);
        var laser = configure(core);
        laser.edit(OPTION, 1, "");
        laser.edit("beamHits", 2, "");
        laser.edit("hitInterval", 6, "");
        var start = ModuleCombat.nozzle(core, laser);
        var guard = guard(h, start.add(0, -.75, 3), start, true, true, shieldTimer());
        h.testInfo.addListener(new GameTestListener() {
            private void close() {
                laser.edit("enabled", 0, "");
                dispose(h, guard);
            }

            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testAddedForRerun(GameTestInfo original, GameTestInfo retry, GameTestRunner runner) { close(); }
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        });
        long[] firstHit = {-1};
        int[] firstWear = {0};
        core.tryActivate(TestActors.creative(h.getLevel()));
        h.onEachTick(() -> {
            var now = h.getLevel().getGameTime();
            int wear = guard.shield().getDamageValue();
            if (firstHit[0] < 0) {
                if (wear == 0) return;
                firstHit[0] = now;
                firstWear[0] = wear;
            }
            long sinceFirst = now - firstHit[0];
            int expected = sinceFirst < 6 ? firstWear[0] : firstWear[0] * 2;
            h.assertTrue(wear == expected && guard.player().getHealth() == 20 && guard.player().isBlocking(),
                    "Shield wear or blocking did not follow the two configured hit intervals");
            if (sinceFirst >= 8) h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "laser_shield_override", timeoutTicks = 45)
    public static void OverrideAllyBlocksUntilExpiryWithoutShieldWear(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        level.setBlockAndUpdate(h.absolutePos(new BlockPos(3, 39, 3)), Blocks.OBSIDIAN.defaultBlockState());
        var core = SlashGuardGameTests.core(h);
        var author = TestActors.creative(level);
        h.assertTrue(core.editCore(author, "overrideEnabled", 1, "")
                && core.editCore(author, "overrideDuration", 1, "")
                && core.editCore(author, "overrideCooldown", 2, ""), "Could not enable the fixture core's Override");
        var laser = configure(core);
        laser.edit(OPTION, 1, "");
        laser.edit("beamHits", 8, "");
        int hitInterval = 6;
        laser.edit("hitInterval", hitInterval, "");
        var start = ModuleCombat.nozzle(core, laser);
        var guard = guard(h, start.add(0, -.75, 3), start, true, true, shieldTimer());
        var front = pig(h, start.add(0, -.45, 1.5));
        var rear = pig(h, start.add(0, -.45, 6));
        var captor = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "LaserCaptor"));
        captor.setGameMode(GameType.SURVIVAL);
        captor.setPos(start.add(4, -.75, 3));
        var factions = FactionRegistry.get(level.getServer());
        var faction = factions.create(captor, "Laser Guard " + captor.getUUID().toString().substring(0, 8));
        h.testInfo.addListener(new GameTestListener() {
            private boolean closed;

            private void close() {
                if (closed) return;
                closed = true;
                laser.edit("enabled", 0, "");
                dispose(h, guard, front, rear);
                if (faction != null) factions.delete(captor, faction);
            }

            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testAddedForRerun(GameTestInfo original, GameTestInfo retry, GameTestRunner runner) { close(); }
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        });
        h.assertTrue(faction != null && factions.joinPlayer(guard.player(), faction), "Could not register the captor's shielded ally");
        core.tryActivate(author);
        h.assertTrue(core.operational() && CoreOverride.tryActivate(core, captor), "Native Override did not start");
        var lease = CoreOverride.active(core);
        h.assertTrue(lease != null && faction.equals(lease.faction()) && CoreRelations.overrideProtects(core, guard.player())
                && !lease.player().equals(guard.player().getUUID()), "Shield holder did not receive temporary faction protection");
        long[] firstPulse = {-1};
        h.onEachTick(() -> {
            long now = level.getGameTime();
            int wear = guard.shield().getDamageValue();
            if (firstPulse[0] < 0 && front.getHealth() < front.getMaxHealth()) firstPulse[0] = now;
            h.assertTrue(guard.player().isBlocking() && guard.player().getHealth() == 20
                    && rear.getHealth() == rear.getMaxHealth(), "The fixed beam passed the raised shield");
            if (now < lease.expiresAt()) {
                h.assertTrue(wear == 0, "The fixed beam wore a temporary ally's shield while Override was active");
                return;
            }
            h.assertTrue(firstPulse[0] >= 0 && firstPulse[0] < lease.expiresAt(), "The beam never damaged a target in front of the shield during Override");
            h.assertTrue(!CoreRelations.overrideProtects(core, guard.player())
                    && CoreOverride.status(core, captor).state() == CoreOverride.State.COOLDOWN,
                    "Natural Override expiry did not end ally protection and start cooldown");
            h.assertTrue(now <= lease.expiresAt() + hitInterval, "Shield wear did not resume on the sustained beam's next hit");
            if (wear > 0) {
                h.assertTrue((now - firstPulse[0]) % hitInterval == 0, "Shield wear resumed outside the original firing cadence");
                h.succeed();
            }
        });
    }

    private static VirtualModule configure(HeartBlockEntity core) {
        var laser = core.modules().add("laser");
        laser.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.SOUTH)));
        laser.edit("trigger", 0, "");
        laser.edit("target", 2, "");
        laser.edit("laserAim", 0, "");
        laser.edit("laserVisualStyle", 1, "");
        laser.edit("beamLength", 12, "");
        laser.edit("beamWidth", .15, "");
        laser.edit("damage", DAMAGE, "");
        laser.edit("chargeTime", 0, "");
        laser.edit("beamHits", 1, "");
        laser.edit("interval", 1000, "");
        return laser;
    }

    private static void verifyFixedBeam(GameTestHelper h, HeartBlockEntity core, VirtualModule laser, Field timer,
                                        boolean enabled, boolean front, boolean raised) throws IllegalAccessException {
        var level = h.getLevel();
        var start = ModuleCombat.nozzle(core, laser);
        var guard = guard(h, start.add(0, -.75, 3), start, front, raised, timer);
        var rear = pig(h, start.add(0, -.45, 6));
        var wall = BlockPos.containing(start.add(0, 0, 8));
        var runtime = new ModuleLaser();
        try {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            laser.edit(OPTION, enabled ? 1 : 0, "");
            runtime.tick(core);
            boolean blocks = enabled && front && raised;
            String detail = "enabled=" + enabled + ", front=" + front + ", raised=" + raised;
            h.assertTrue(guard.player().getHealth() == (blocks ? 20 : 20 - DAMAGE)
                            && (guard.shield().getDamageValue() > 0) == blocks,
                    "Incorrect shield wear or holder damage for " + detail);
            h.assertTrue((rear.getHealth() == rear.getMaxHealth()) == blocks,
                    "Incorrect rear target protection for " + detail);
            h.assertTrue(level.getBlockState(wall).is(blocks ? Blocks.STONE : Blocks.AIR),
                    "Incorrect terrain cutting behind the shield for " + detail);
        } finally {
            runtime.clear();
            dispose(h, guard, rear);
            level.removeBlock(wall, false);
        }
    }

    private static Guard guard(GameTestHelper h, Vec3 pos, Vec3 source, boolean front, boolean raised, Field timer)
            throws IllegalAccessException {
        var defender = new SlashGuardGameTests.Defender(h.getLevel());
        defender.setNoGravity(true);
        defender.setPos(pos);
        var toward = source.subtract(pos);
        float yaw = (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
        defender.setYRot(front ? yaw : yaw + 180);
        defender.setYHeadRot(defender.getYRot());
        var shield = new ItemStack(Items.SHIELD);
        defender.setItemInHand(InteractionHand.OFF_HAND, shield);
        if (raised) {
            defender.startUsingItem(InteractionHand.OFF_HAND);
            timer.setInt(defender, shield.getUseDuration(defender) - 6);
        }
        h.assertTrue(defender.isBlocking() == raised, "Native shield state did not match the fixture");
        h.getLevel().addNewPlayer(defender);
        return new Guard(defender, shield);
    }

    private static Pig pig(GameTestHelper h, Vec3 pos) {
        var pig = EntityType.PIG.create(h.getLevel());
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(pos);
        h.assertTrue(h.getLevel().addFreshEntity(pig), "Could not register rear target");
        return pig;
    }

    private static Field shieldTimer() throws ReflectiveOperationException {
        var timer = LivingEntity.class.getDeclaredField("useItemRemaining");
        timer.setAccessible(true);
        return timer;
    }

    private static void dispose(GameTestHelper h, Guard guard, Pig... pigs) {
        for (var pig : pigs) pig.discard();
        h.getLevel().removePlayerImmediately(guard.player(), Entity.RemovalReason.DISCARDED);
    }

    private record Guard(SlashGuardGameTests.Defender player, ItemStack shield) {}
}
