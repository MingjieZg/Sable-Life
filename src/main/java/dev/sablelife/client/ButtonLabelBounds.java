package dev.sablelife.client;

import com.mojang.blaze3d.font.GlyphInfo;
import dev.sablelife.mixin.ButtonFontAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;

/** Extents of the painted glyphs, relative to Font.drawString's origin. */
public record ButtonLabelBounds(float left, float top, float right, float bottom) {
    public static final ButtonLabelBounds EMPTY = new ButtonLabelBounds(
            Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY);

    public interface GlyphInk {
        ButtonLabelBounds sablelife$inkBounds();
    }

    static ButtonLabelBounds measure(Font font, FormattedCharSequence text) {
        var fonts = (ButtonFontAccess) font;
        var extent = new Extent();
        text.accept((index, style, codePoint) -> {
            var glyph = fonts.sablelife$fontSet(style.getFont()).getGlyphInfo(codePoint, false);
            float advance = glyph.getAdvance(style.isBold());
            if (!style.isObfuscated() && glyph instanceof GlyphInk ink) {
                var bounds = ink.sablelife$inkBounds();
                if (bounds != EMPTY) {
                    float left = bounds.left;
                    float right = bounds.right + (style.isBold() ? glyph.getBoldOffset() : 0);
                    if (style.isItalic()) {
                        left += 1f - 0.25f * bounds.bottom;
                        right += 1f - 0.25f * bounds.top;
                    }
                    extent.include(left, bounds.top, right, bounds.bottom);
                }
            } else if (!(glyph instanceof GlyphInfo.SpaceGlyphInfo) && !Character.isWhitespace(codePoint)) {
                extent.include(0, 0, advance, font.lineHeight);
            }
            // Font.StringRenderOutput draws these two effects at fixed vertical offsets.
            if (style.isUnderlined()) extent.include(-1, 8, advance, 9);
            if (style.isStrikethrough()) extent.include(-1, 3.5f, advance, 4.5f);
            extent.penX += advance;
            return true;
        });
        return extent.top < extent.bottom
                ? new ButtonLabelBounds(extent.left, extent.top, extent.right, extent.bottom)
                : new ButtonLabelBounds(0, 0, extent.penX, font.lineHeight);
    }

    private static final class Extent {
        float penX;
        float left = Float.POSITIVE_INFINITY;
        float top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;

        void include(float left, float top, float right, float bottom) {
            this.left = Math.min(this.left, penX + left);
            this.top = Math.min(this.top, top);
            this.right = Math.max(this.right, penX + right);
            this.bottom = Math.max(this.bottom, bottom);
        }
    }
}
