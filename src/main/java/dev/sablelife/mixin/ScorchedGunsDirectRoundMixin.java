package dev.sablelife.mixin;

import dev.sablelife.compat.weapons.ScorchedGunsHits;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "top.ribs.scguns.entity.projectile.BasicBulletProjectileEntity",
        "top.ribs.scguns.entity.projectile.HardenedBulletProjectileEntity",
        "top.ribs.scguns.entity.projectile.BuckshotProjectileEntity",
        "top.ribs.scguns.entity.projectile.HogRoundProjectileEntity",
        "top.ribs.scguns.entity.projectile.FlechetteProjectileEntity",
        "top.ribs.scguns.entity.projectile.NeedleProjectileEntity",
        "top.ribs.scguns.entity.projectile.FrogDartProjectileEntity",
        "top.ribs.scguns.entity.projectile.ShulkshotProjectileEntity",
        "top.ribs.scguns.entity.projectile.SyringeProjectileEntity",
        "top.ribs.scguns.entity.projectile.BlazeRodProjectileEntity"
}, remap = false)
public abstract class ScorchedGunsDirectRoundMixin implements ScorchedGunsHits.DirectRound {}
