package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.ArsAreaContacts;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(net.minecraft.world.entity.projectile.FireworkRocketEntity.class)
public abstract class ArsRocketMixin {
    @WrapOperation(method="dealExplosionDamage()V",require=0,at=@At(value="INVOKE",
            target="Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<LivingEntity> sablelife$contacts(Level level, Class<LivingEntity> type, AABB bounds,
                                                  Operation<List<LivingEntity>> original) {
        var hits = original.call(level,type,bounds);
        var source = (Entity)(Object)this;
        if (!ArsAreaContacts.rocket(source)) return hits;
        return ArsAreaContacts.include(source,bounds,type,hits);
    }
}
