package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolService;
import dev.rew1nd.sableschematicapi.survival.BlueprintPlacementPlan;
import dev.sablelife.compat.photomancy.PocketBlueprintScale;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlueprintToolService.class, remap = false)
public abstract class PocketBlueprintToolMixin {
    @WrapOperation(method = "loadBytes", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/BlueprintPlacementPlan;forLookTarget(Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;Lnet/minecraft/world/phys/Vec3;D)Ldev/rew1nd/sableschematicapi/survival/BlueprintPlacementPlan;"), require = 0)
    private static BlueprintPlacementPlan sablelife$align(SableBlueprint blueprint, Vec3 target, double lift,
                                                          Operation<BlueprintPlacementPlan> original) {
        return PocketBlueprintScale.alignTool(blueprint, target, lift, original.call(blueprint, target, lift));
    }
}
