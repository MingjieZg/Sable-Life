package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.ArsAreaContacts;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.hollingsworth.arsnouveau.common.entity.LightningEntity", remap = false)
public abstract class ArsLightningMixin {
    @WrapOperation(method="tick()V",require=0,at=@At(value="INVOKE",
            target="Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List<Entity> sablelife$bolt(Level level, Entity except, AABB bounds, Predicate<? super Entity> filter,
                                         Operation<List<Entity>> original) {
        var hits = original.call(level,except,bounds,filter);
        return ArsAreaContacts.include((Entity)(Object)this,bounds,Entity.class,hits);
    }

    @WrapOperation(method="getDamage(Lnet/minecraft/world/entity/Entity;)F",require=0,at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/Entity;isInWaterOrRain()Z"))
    private boolean sablelife$wet(Entity entity, Operation<Boolean> original) {
        return original.call(entity) || ArsAreaContacts.wetReceiver(entity);
    }
}
