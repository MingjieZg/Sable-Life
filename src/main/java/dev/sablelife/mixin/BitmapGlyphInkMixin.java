package dev.sablelife.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sablelife.client.ButtonLabelBounds;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.font.providers.BitmapProvider$Glyph")
public abstract class BitmapGlyphInkMixin implements ButtonLabelBounds.GlyphInk {
    @Shadow @Final private NativeImage image;
    @Shadow @Final private int offsetX;
    @Shadow @Final private int offsetY;
    @Shadow @Final private int width;
    @Shadow @Final private int height;
    @Shadow @Final private int ascent;
    @Shadow @Final private float scale;

    @Unique private ButtonLabelBounds sablelife$ink;

    // Resource reload can close the provider's native image while a screen still holds the glyph.
    // Only read pixels during construction, before the provider publishes it.
    @Inject(method = "<init>", at = @At("RETURN"))
    private void sablelife$measureInk(CallbackInfo ci) {
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                // The text shader discards pixels below 0.1 alpha.
                if ((image.getLuminanceOrAlpha(offsetX + x, offsetY + y) & 255) < 26) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = y;
            }
        }
        float origin = 7 - ascent;
        sablelife$ink = bottom < top ? ButtonLabelBounds.EMPTY
                : new ButtonLabelBounds(left * scale, origin + top * scale,
                        (right + 1) * scale, origin + (bottom + 1) * scale);
    }

    @Override
    public ButtonLabelBounds sablelife$inkBounds() {
        return sablelife$ink;
    }
}
