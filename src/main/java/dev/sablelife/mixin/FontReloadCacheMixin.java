package dev.sablelife.mixin;

import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.gui.font.FontSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FontManager.class)
abstract class FontReloadCacheMixin {
    @Shadow private volatile FontSet lastFontSetCache;

    @Inject(method = "apply", at = @At("RETURN"))
    private void sablelife$invalidateClosedFont(CallbackInfo ci) {
        // Font lookups during apply can repopulate the cache before the old sets
        // are removed. Drop that reference once all replacement sets are installed.
        lastFontSetCache = null;
    }
}
