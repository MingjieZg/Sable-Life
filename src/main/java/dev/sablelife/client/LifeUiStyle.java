package dev.sablelife.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Client-only preference: never changes world configuration or GUI input coordinates. */
public final class LifeUiStyle {
    private static int density = loadDensity();
    public static int density() { return density; }
    public static float scale() { return density == 0 ? 1f : density == 1 ? .85f : density == 2 ? .75f : .5f; }
    private static java.nio.file.Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/sablelife/ui-density.txt"); }
    private static int loadDensity() {
        try { return Math.clamp(Integer.parseInt(java.nio.file.Files.readString(file()).trim()), 0, 3); }
        catch (java.io.IOException | NumberFormatException ignored) { return 1; }
    }
    public static void cycle() {
        cycle(1);
    }
    public static void cycle(int direction) {
        density = Math.floorMod(density + direction, 4);
        try { java.nio.file.Files.createDirectories(file().getParent()); java.nio.file.Files.writeString(file(), Integer.toString(density)); }
        catch (java.io.IOException failure) { com.mojang.logging.LogUtils.getLogger().warn("Could not save UI density", failure); }
    }
    public static Button button(Component label, int x, int y, int width, int height, Runnable action) { return new StyledButton(label, x, y, width, height, action); }
    static Button verticalArrowButton(int x, int y, int width, int height, boolean up, Runnable action) {
        return iconButton(up ? ButtonIcon.UP : ButtonIcon.DOWN, x, y, width, height, action);
    }
    static Button dragHandleButton(int x, int y, int width, int height) {
        return iconButton(ButtonIcon.GRIP, x, y, width, height, () -> {});
    }
    private static Button iconButton(ButtonIcon icon, int x, int y, int width, int height, Runnable action) {
        var button = new StyledButton(Component.literal(icon.label), x, y, width, height, action);
        button.icon = icon;
        return button;
    }
    public static void reverse(Button button, Runnable action) { if (button instanceof StyledButton styled) styled.reverse = action; }
    static void selectedTab(Button button,boolean selected) {
        if(button instanceof StyledButton styled) styled.selectedTab=selected;
    }
    public static void bookmark(Button button, int color) { if (button instanceof StyledButton styled) styled.bookmark = color; }
    public static void fill(Button button,int color){if(button instanceof StyledButton styled)styled.fill=color;}

    static void drawButtonLabel(GuiGraphics graphics, Component message, int x, int y, int width, int height, int color) {
        // LoadingOverlay may render the previous screen after its font atlas was disposed.
        if (Minecraft.getInstance().getOverlay() instanceof net.minecraft.client.gui.screens.LoadingOverlay) return;
        var font = Minecraft.getInstance().font;
        var label = message.getVisualOrderText();
        var bounds = ButtonLabelBounds.measure(font, label);
        float scale = Math.min(scale(), Math.max(1, width - 6f) / Math.max(1, bounds.right() - bounds.left()));
        scale = Math.min(scale, Math.max(1, height - 2f) / (bounds.bottom() - bounds.top()));
        float labelX = x + width / 2f - (bounds.left() + bounds.right()) * scale / 2f;
        float labelY = y + height / 2f - (bounds.top() + bounds.bottom()) * scale / 2f;
        graphics.pose().pushPose();
        graphics.pose().translate(labelX, labelY, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, label, 0, 0, color, false);
        graphics.pose().popPose();
    }

    static void drawPageNumber(GuiGraphics graphics, net.minecraft.client.gui.Font font, Component label,
                               Button previous, Button next, int left, int top) {
        int gap = next.getX() - previous.getX() - previous.getWidth();
        int width = Math.max(1,font.width(label));
        float scale = Math.min(scale(),Math.max(1,gap-4)/(float)width);
        float centerX = next.getX() - gap/2f - left;
        float centerY = previous.getY() + previous.getHeight()/2f - top;
        graphics.pose().pushPose();
        graphics.pose().translate(centerX-width*scale/2f,centerY-font.lineHeight*scale/2f,0);
        graphics.pose().scale(scale,scale,1);
        graphics.drawString(font,label,0,0,0xD9C4ED,false);
        graphics.pose().popPose();
    }

    private enum ButtonIcon {
        UP("↑", 7), DOWN("↓", 7), GRIP("≡", 5);

        private static final int WIDTH = 5;
        private final String label;
        private final int height;

        ButtonIcon(String label, int height) {
            this.label = label;
            this.height = height;
        }

        void render(GuiGraphics g, float centerX, float centerY, int color) {
            g.pose().pushPose();
            g.pose().translate(centerX - WIDTH / 2f, centerY - height / 2f, 0);
            if (this == GRIP) {
                for (int y = 0; y < height; y += 2) g.fill(0, y, WIDTH, y + 1, color);
            } else {
                int innerHead = this == UP ? 1 : height - 2;
                int outerHead = this == UP ? 2 : height - 3;
                g.fill(2, 0, 3, height, color);
                g.fill(1, innerHead, WIDTH - 1, innerHead + 1, color);
                g.fill(0, outerHead, WIDTH, outerHead + 1, color);
            }
            g.pose().popPose();
        }
    }

    private static final class StyledButton extends Button {
        private Runnable reverse;
        private int bookmark;
        private boolean selectedTab;
        private int fill;
        private ButtonIcon icon;
        StyledButton(Component label, int x, int y, int width, int height, Runnable action) { super(x, y, width, height, label, b -> action.run(), DEFAULT_NARRATION); }
        @Override public boolean mouseClicked(double x, double y, int button) {
            if (button == 1 && reverse != null && active && visible && isMouseOver(x, y)) {
                playDownSound(Minecraft.getInstance().getSoundManager()); reverse.run(); return true;
            }
            return super.mouseClicked(x, y, button);
        }
        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            g.fill(x, y, x + getWidth(), y + getHeight(), active && (selectedTab || isHoveredOrFocused()) ? 0xFFD2BADF : 0xFF16141C);
            g.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1, active ? (fill==0?0xFF625968:fill) : 0xFF34313B);
            int inset = bookmark == 0 ? 0 : 7;
            if (bookmark != 0) {
                // An inset bookmark keeps the original hover/focus outline visible.
                int tint = active ? bookmark : 0xFF000000 | ((bookmark & 0xFEFEFE) >> 1);
                g.fill(x + 2, y + 2, x + 6, y + getHeight() - 2, tint);
                g.fill(x + 2, y + 2, x + 3, y + getHeight() - 3, active ? 0x55FFFFFF : 0x22FFFFFF);
            }
            if (icon != null) {
                icon.render(g, x + getWidth() / 2f, y + getHeight() / 2f,
                        active ? 0xFFEEE4F5 : 0xFF827C89);
                return;
            }
            drawButtonLabel(g, getMessage(), x + inset, y, getWidth() - inset, getHeight(),
                    active ? 0xEEE4F5 : 0x827C89);
        }
    }
}
