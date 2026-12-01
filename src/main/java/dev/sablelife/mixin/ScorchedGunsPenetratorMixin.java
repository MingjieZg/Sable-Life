package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.weapons.ScorchedGunsPenetratorDamage;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "top.ribs.scguns.blockentity.PenetratorBlockEntity", remap = false)
public abstract class ScorchedGunsPenetratorMixin {
    @Unique private ScorchedGunsPenetratorDamage sablelife$detonation;

    @WrapMethod(method = "explode(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V")
    private void sablelife$oneDetonation(Level level, BlockPos position, BlockState state, Operation<Void> original) {
        if (!(level instanceof ServerLevel) || sablelife$detonation != null) {
            original.call(level, position, state);
            return;
        }
        sablelife$detonation = new ScorchedGunsPenetratorDamage();
        try {
            original.call(level, position, state);
        } finally {
            sablelife$detonation = null;
        }
    }

    @WrapOperation(method = "applyDamageToEntities(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;", remap = true))
    private List<Entity> sablelife$captureNativeArea(Level level, Entity except, AABB area,
            Operation<List<Entity>> original, @Share("sablelife$penetratorArea") LocalRef<AABB> captured) {
        if (except == null) captured.set(area);
        return original.call(level, except, area);
    }

    @WrapOperation(method = "applyDamageToEntities(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/damagesource/DamageSources;explosion(Lnet/minecraft/world/level/Explosion;)Lnet/minecraft/world/damagesource/DamageSource;", remap = true))
    private DamageSource sablelife$useNativeBlastSource(DamageSources sources, Explosion explosion,
            Operation<DamageSource> original, Level level, BlockPos position,
            @Share("sablelife$penetratorArea") LocalRef<AABB> captured) {
        var source = original.call(sources, explosion);
        var area = captured.get();
        if (explosion == null && area != null && level instanceof ServerLevel server) {
            var detonation = sablelife$detonation;
            if (detonation == null) detonation = new ScorchedGunsPenetratorDamage();
            detonation.apply(server, area, source);
        }
        return source;
    }

    @WrapOperation(method = "applyDamageToEntities(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean sablelife$oneReceiverBlast(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        if (target instanceof EntityHitbox && sablelife$detonation != null) source = sablelife$detonation.source(source);
        return original.call(target, source, damage);
    }
}
