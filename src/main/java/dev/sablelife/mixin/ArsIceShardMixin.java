package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sablelife.combat.ArsAreaContacts;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.hollingsworth.arsnouveau.common.entity.IceShardEntity", remap = false)
public abstract class ArsIceShardMixin {
    @WrapOperation(method="callOnBrokenAfterFall(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/core/BlockPos;)V",require=0,at=@At(value="INVOKE",
            target="Lnet/minecraft/server/level/ServerLevel;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<LivingEntity> sablelife$contacts(ServerLevel level, Class<LivingEntity> type, AABB bounds,
                                                  Operation<List<LivingEntity>> original) {
        var hits = original.call(level,type,bounds);
        var source = (Entity)(Object)this;
        return ArsAreaContacts.include(source,bounds,type,hits);
    }
}
