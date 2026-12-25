package dev.sablelife.mixin;

import dev.sablelife.combat.EntityHitbox;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A receiver already follows the current Sable pose. Rewinding it by entity velocity can miss the entire box. */
@Pseudo
@Mixin(targets = "com.tacz.guns.util.HitboxHelper", remap = false)
public abstract class TaczReceiverBoundsMixin {
    @Inject(method = "getFixedBoundingBox(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/AABB;",
            at = @At("HEAD"), cancellable = true)
    private static void sablelife$currentBounds(Entity target, Entity shooter, CallbackInfoReturnable<AABB> result) {
        if (target instanceof EntityHitbox) result.setReturnValue(target.getBoundingBox());
    }
}
