package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleCombat;
import dev.sablelife.module.ModuleSummonedWeapon;
import dev.sablelife.module.VirtualModule;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("sablelife_summon_tests")
@PrefixGameTestTemplate(false)
public final class SummonedSphereBlastGameTests {
    @GameTest(template = "combat", batch = "summoned_sphere_muzzle", timeoutTicks = 40)
    public static void SphereChargesAtTheOriginalSummonMuzzle(GameTestHelper helper) {
        var core = pinnedCore(helper);
        var source = sphereTemplate(core);
        var weapon = weapon(core, source, 3, 30);
        core.tryActivate(TestActors.creative(helper.getLevel()));
        core.modules().tick(core);

        var chargedCenter = center(helper, core, source, weapon);
        var originalTarget = cow(helper, chargedCenter);
        weapon.edit("displayY", 6, "");
        var shiftedFrame = ModuleSummonedWeapon.frame(weapon, ModuleSummonedWeapon.position(core, weapon),
                ModuleCombat.direction(core, weapon));
        var movedTarget = cow(helper, shiftedFrame.muzzle().add(shiftedFrame.direction().scale(source.value("sphereDistance"))));

        helper.runAfterDelay(4, () -> {
            var movedCenter = center(helper, core, source, weapon);
            helper.assertTrue(movedCenter.distanceTo(chargedCenter) > 4, "The test weapon did not move during charge");
            helper.assertTrue(movedCenter.distanceTo(movedTarget.getBoundingBox().getCenter()) < .5,
                    "The moved target did not occupy the shifted sphere center");
            helper.assertTrue(fullHealth(originalTarget), "Sphere blast hit before its charge finished");
        });
        helper.runAfterDelay(14, () -> {
            try {
                helper.assertTrue(originalTarget.getHealth() == originalTarget.getMaxHealth() - 3 && fullHealth(movedTarget),
                        "Pending sphere moved with the emitter, failed to fire, or dealt duplicate damage");
                helper.assertTrue(!source.enabled() && source.anchors().isEmpty() && source.value("startDistance") == 32,
                        "Summon modified the disabled, unmarked sphere template");
                helper.succeed();
            } finally {
                originalTarget.discard();
                movedTarget.discard();
                core.forceDeath();
            }
        });
    }

    @GameTest(template = "combat", batch = "summoned_sphere_expiry", timeoutTicks = 40)
    public static void ExpiringOneWeaponCancelsOnlyItsPendingSphere(GameTestHelper helper) {
        var core = pinnedCore(helper);
        var source = sphereTemplate(core);
        var shortLived = weapon(core, source, 3, 5);
        var longLived = weapon(core, source, 9, 30);
        core.tryActivate(TestActors.creative(helper.getLevel()));
        core.modules().tick(core);

        var canceledTarget = cow(helper, center(helper, core, source, shortLived));
        var remainingTarget = cow(helper, center(helper, core, source, longLived));
        helper.runAfterDelay(14, () -> {
            try {
                helper.assertTrue(core.modules().summonedWeapons.frames(shortLived.id()).isEmpty(),
                        "Short-lived summon did not expire during charge");
                helper.assertTrue(fullHealth(canceledTarget) && remainingTarget.getHealth() == remainingTarget.getMaxHealth() - 3,
                        "Expiry released a canceled blast or interfered with the other weapon's charge");
                helper.succeed();
            } finally {
                canceledTarget.discard();
                remainingTarget.discard();
                core.forceDeath();
            }
        });
    }

    private static HeartBlockEntity pinnedCore(GameTestHelper helper) {
        var core = SlashGuardGameTests.core(helper);
        var pin = core.modules().add("hover_anchor");
        pin.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
        pin.edit("hoverRotation", 1, "");
        return core;
    }

    private static VirtualModule sphereTemplate(HeartBlockEntity core) {
        var source = core.modules().add("sphere_blast");
        source.edit("enabled", 0, "");
        source.edit("startDistance", 32, "");
        source.edit("sphereDistance", 3, "");
        source.edit("blastRadius", 1, "");
        source.edit("chargeTime", 9, "");
        source.edit("interval", 100, "");
        source.edit("damage", 3, "");
        return source;
    }

    private static VirtualModule weapon(HeartBlockEntity core, VirtualModule source, double distance, int duration) {
        var weapon = core.modules().add("summoned_weapon");
        weapon.summonAttack(source.id());
        weapon.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
        weapon.edit("startDistance", distance, "");
        weapon.edit("summonMuzzleZ", 1, "");
        weapon.edit("summonDuration", duration, "");
        weapon.edit("target", 1, "");
        return weapon;
    }

    private static Vec3 center(GameTestHelper helper, HeartBlockEntity core, VirtualModule template, VirtualModule weapon) {
        ModuleSummonedWeapon.Frame frame = core.modules().summonedWeapons.frame(weapon.id());
        helper.assertTrue(frame != null, "Sphere template did not create a weapon frame");
        return frame.muzzle().add(frame.direction().scale(template.value("sphereDistance")));
    }

    private static Cow cow(GameTestHelper helper, Vec3 center) {
        var cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Could not create sphere blast target");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(center.subtract(0, cow.getBbHeight() / 2, 0));
        helper.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static boolean fullHealth(Cow cow) {
        return cow.getHealth() == cow.getMaxHealth();
    }
}
