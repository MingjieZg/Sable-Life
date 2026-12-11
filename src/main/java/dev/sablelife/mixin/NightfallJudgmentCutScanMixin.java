package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.compat.nightfall.NightfallJudgmentCut;
import java.util.List;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Pseudo
@Mixin(targets = "com.hm.efn.animations.types.ScanAttackAnimation", remap = false)
public abstract class NightfallJudgmentCutScanMixin {
    @Inject(method = "begin", at = @At("TAIL"))
    private void sablelife$beginCut(LivingEntityPatch<?> patch, CallbackInfo callback) {
        NightfallJudgmentCut.begin(this, patch);
    }

    @Inject(method = "end", at = @At("HEAD"))
    private void sablelife$endCut(LivingEntityPatch<?> patch, AssetAccessor<? extends DynamicAnimation> next,
                                 boolean finished, CallbackInfo callback) {
        NightfallJudgmentCut.end(this, patch);
    }

    @WrapOperation(method = "ScanTarget", at = @At(value = "INVOKE", target = "Lyesman/epicfight/api/animation/types/AttackAnimation$Phase;getCollidingEntities(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/api/animation/types/AttackAnimation;FFF)Ljava/util/List;"))
    private List<Entity> sablelife$recordCut(AttackAnimation.Phase phase, LivingEntityPatch<?> patch,
                                             AttackAnimation animation, float from, float to, float speed,
                                             Operation<List<Entity>> original) {
        return NightfallJudgmentCut.scan(patch, animation, () -> original.call(phase, patch, animation, from, to, speed));
    }
}
