package dev.sablelife.mixin;

import dev.sablelife.combat.BodyCombat;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.compat.weapons.ScorchedGunsBeamMeleeContracts;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "top.ribs.scguns.common.BeamHandlerCommon$BeamMiningManager", remap = false)
public abstract class ScorchedGunsBeamTraceMixin {
    @ModifyVariable(method = ScorchedGunsBeamMeleeContracts.BEAM_TRACE, at = @At("STORE"), ordinal = 0)
    private static BlockHitResult sablelife$worldBeamEndpoint(BlockHitResult hit, Level level) {
        if (!(level instanceof ServerLevel) || hit.getType() != HitResult.Type.BLOCK) return hit;
        var point = hit.getLocation();
        var worldPoint = SableBodyProbe.toWorld(level, point);
        if (worldPoint.equals(point) || BodyCombat.findDamageHeart(level, hit.getBlockPos()) == null) return hit;
        // SG2 uses location for entity occlusion and glass continuation, and BlockPos for mining.
        return new BlockHitResult(worldPoint, hit.getDirection(), hit.getBlockPos(), hit.isInside());
    }
}
