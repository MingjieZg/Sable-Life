package dev.sablelife.testing;

import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.ModuleTargets;
import dev.sablelife.module.VirtualModule;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("sablelife_quake_tests")
@PrefixGameTestTemplate(false)
public final class WeaponTargetDefaultsGameTests {
    @GameTest(template = "combat", batch = "weapon_target_defaults")
    public static void FreshWeaponsTargetAllWithoutChangingSavedFilters(GameTestHelper test) {
        var modules = new HeartModules();
        for (String type : List.of("quake", "ground_strike", "homing", "laser", "mortar", "pull",
                "arrow", "gun", "slash", "sphere_blast", "pulse", "sensor_mine", "surface_field",
                "summoned_weapon", "grab", "freeze")) {
            var module = modules.add(type);
            String key = switch (type) {
                case "grab" -> "grabTarget";
                case "freeze" -> "freezeTarget";
                default -> "target";
            };
            int all = key.equals("target") ? ModuleTargets.CHOICES.indexOf("all") : 2;
            test.assertTrue(module.value(key) == all && VirtualModule.load(module.save()).value(key) == all,
                    type + " did not default to all eligible target kinds");
            test.assertTrue(module.edit(key, 1, "") && VirtualModule.load(module.save()).value(key) == 1
                            && ModulePreset.create(module.save()).value(key) == 1,
                    type + " changed its explicitly saved mob filter");
        }
        for (String type : List.of("quake", "ground_strike", "homing", "laser", "mortar", "pull", "grab", "freeze")) {
            var legacy = modules.add(type).save();
            String key = switch (type) {
                case "grab" -> "grabTarget";
                case "freeze" -> "freezeTarget";
                default -> "target";
            };
            legacy.getCompound("Settings").remove(key);
            test.assertTrue(VirtualModule.load(legacy).value(key) == 0 && ModulePreset.create(legacy).value(key) == 0,
                    type + " lost the historical player-only fallback");
        }
        for (String type : List.of("sensor", "navigation", "auto_facing", "linear_movement", "mob_model", "altitude_control")) {
            var module = modules.add(type);
            test.assertTrue(module.value("target") == ModuleTargets.OWNER_CHOICES.indexOf("all"), type + " fresh target filter");
            var legacy = module.save();
            legacy.getCompound("Settings").remove("target");
            test.assertTrue(VirtualModule.load(legacy).value("target") == 0, type + " lost legacy player-only filter");
        }
        test.succeed();
    }
}
