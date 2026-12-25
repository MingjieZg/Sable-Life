package dev.sablelife.mixin;

import dev.sablelife.combat.ArsHarmBridge;
import dev.sablelife.compat.weapons.WeaponMixinContract;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.hollingsworth.arsnouveau.api.spell.AbstractEffect", remap = false)
public abstract class ArsHarmMixin {
    @Inject(method = WeaponMixinContract.ARS_RESOLVE, at = @At("HEAD"), cancellable = true, require = 0)
    private void sablelife$effect(HitResult hit, Level level, LivingEntity caster, @Coerce Object stats,
                                @Coerce Object context, @Coerce Object resolver, CallbackInfo ci) {
        if (ArsHarmBridge.resolve(this, hit, level, caster, stats, context, resolver)) ci.cancel();
    }
}
