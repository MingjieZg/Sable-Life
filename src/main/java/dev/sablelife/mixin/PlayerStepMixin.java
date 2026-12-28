package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sablelife.module.SoundEventsBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Entity.class)
public abstract class PlayerStepMixin {
    @WrapMethod(method = "walkingStepSound")
    private void sablelife$walkingStep(BlockPos pos, BlockState state, Operation<Void> original) {
        if ((Object)this instanceof ServerPlayer player && player.isShiftKeyDown()) {
            SoundEventsBridge.withSneakingStep(player, () -> original.call(pos, state));
        } else {
            original.call(pos, state);
        }
    }
}
