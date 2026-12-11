package dev.sablelife.mixin;

import dev.sablelife.client.ButtonLabelBounds;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(targets = "net.minecraft.client.gui.font.providers.UnihexProvider$Glyph")
public abstract class UnihexGlyphInkMixin implements ButtonLabelBounds.GlyphInk {
    @Shadow @Final private UnihexProvider.LineData contents;
    @Shadow @Final private int left;
    @Shadow @Final private int right;

    @Unique private ButtonLabelBounds sablelife$ink;

    @Override
    public ButtonLabelBounds sablelife$inkBounds() {
        if (sablelife$ink != null) return sablelife$ink;
        int start = Math.max(0, left), end = Math.min(31, right);
        // Matches the column range used when the provider uploads the glyph.
        int columns = start <= end ? (-1 >>> start) & (-1 << (31 - end)) : 0;
        int first = 16, last = -1;
        int inkColumns = 0;
        for (int y = 0; y < 16; y++) {
            int row = contents.line(y) & columns;
            if (row == 0) continue;
            inkColumns |= row;
            first = Math.min(first, y);
            last = y;
        }
        return sablelife$ink = inkColumns == 0 ? ButtonLabelBounds.EMPTY
                : new ButtonLabelBounds((Integer.numberOfLeadingZeros(inkColumns) - left) / 2f, first / 2f,
                        (32 - Integer.numberOfTrailingZeros(inkColumns) - left) / 2f, (last + 1) / 2f);
    }
}
