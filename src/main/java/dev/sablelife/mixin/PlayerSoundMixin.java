package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sablelife.module.SoundEventsBridge;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Player.class)
public abstract class PlayerSoundMixin {
    @WrapMethod(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V")
    private void sablelife$playerSound(SoundEvent sound, float volume, float pitch, Operation<Void> original) {
        SoundEventsBridge.withPlayerSound((Player)(Object)this, sound, () -> original.call(sound, volume, pitch));
    }
}
