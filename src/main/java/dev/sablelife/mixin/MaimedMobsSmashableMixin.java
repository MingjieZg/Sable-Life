package dev.sablelife.mixin;

import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.maimedmobs.MaimedMobsMixinPlugin;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = MaimedMobsMixinPlugin.TARGET, remap = false)
public abstract class MaimedMobsSmashableMixin {
    @Inject(method = MaimedMobsMixinPlugin.METHOD + MaimedMobsMixinPlugin.DESCRIPTOR, at = @At("HEAD"), cancellable = true)
    private static void sablelife$excludeVirtualReceivers(LivingEntity target, CallbackInfoReturnable<Boolean> result) {
        // This check also runs before Maimed Mobs' direct health and death changes.
        if (target instanceof EntityHitbox) result.setReturnValue(false);
    }
}
