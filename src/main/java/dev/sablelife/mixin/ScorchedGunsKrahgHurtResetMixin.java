package dev.sablelife.mixin;

import dev.sablelife.compat.weapons.ScorchedGunsHits;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "top.ribs.scguns.entity.projectile.KrahgRoundProjectileEntity", remap = false)
public abstract class ScorchedGunsKrahgHurtResetMixin implements ScorchedGunsHits.NativeHurtReset {}
