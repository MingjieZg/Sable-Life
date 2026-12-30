package dev.sablelife.mixin;

import dev.sablelife.attack.ModuleArrow;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AbstractArrow.class)
abstract class ModuleArrowClip {
    // Keep vanilla arrow flight, including piercing and embedding, on the same ray as our wide hitbox.
    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"), index = 0)
    private ClipContext sablelife$filterModuleArrow(ClipContext ray) {
        return (Object) this instanceof ModuleArrow arrow ? arrow.filterLauncher(ray) : ray;
    }
}
