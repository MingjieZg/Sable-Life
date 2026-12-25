package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sablelife.combat.ArsAreaContacts;
import dev.sablelife.compat.weapons.WeaponMixinContract;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.hollingsworth.arsnouveau.common.spell.effect.EffectLightning", remap = false)
public abstract class ArsBoltAimMixin {
    @ModifyExpressionValue(method=WeaponMixinContract.ARS_RESOLVE,require=0,at=@At(value="INVOKE",
            target="Lcom/hollingsworth/arsnouveau/common/spell/effect/EffectLightning;safelyGetHitPos(Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 sablelife$aim(Vec3 point, net.minecraft.world.phys.HitResult hit, Level level) {
        return ArsAreaContacts.world(level,point);
    }
}
