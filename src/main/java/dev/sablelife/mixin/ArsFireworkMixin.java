package dev.sablelife.mixin;

import dev.sablelife.combat.ArsAreaContacts;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "com.hollingsworth.arsnouveau.common.spell.effect.EffectFirework", remap = false)
public abstract class ArsFireworkMixin {
    @ModifyArg(method={"spawnFireworkOnBlock","spawnFireworkOnEntity"},require=0,at=@At(value="INVOKE",
            target="Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private Entity sablelife$mark(Entity rocket) {
        return ArsAreaContacts.track(rocket);
    }
}
