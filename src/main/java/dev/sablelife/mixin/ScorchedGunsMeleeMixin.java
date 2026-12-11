package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.compat.weapons.ScorchedGunsBeamMelee;
import dev.sablelife.compat.weapons.ScorchedGunsBeamMeleeContracts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "top.ribs.scguns.client.handler.MeleeAttackHandler", remap = false)
public abstract class ScorchedGunsMeleeMixin {
    // Native cooldown and targeting already chose the block fallback over any entity.
    @WrapOperation(method = ScorchedGunsBeamMeleeContracts.MELEE_ATTACK,
            at = @At(value = "INVOKE", target = ScorchedGunsBeamMeleeContracts.MELEE_TRACE))
    private static HitResult sablelife$hitBody(Player wielder, ItemStack weapon, Operation<HitResult> original) {
        HitResult hit = original.call(wielder, weapon);
        if (wielder instanceof ServerPlayer shooter) ScorchedGunsBeamMelee.meleeBody(shooter, weapon, hit);
        return hit;
    }
}
