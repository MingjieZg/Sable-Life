package dev.sablelife.client;

import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.HeartSettingsMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class CoreOverrideScreen extends Screen {
    private static final int PADDING = 8;
    private static final int HEIGHT = 20;
    private static final int STRIDE = 24;
    private static final int BACK_WIDTH = 56;
    private static final int INPUT_WIDTH = 46;
    private static final int APPLY_WIDTH = 26;
    private static final int GAP = 6;
    private static final int FIRST_TIMING = PADDING + STRIDE * 2 + 2;
    private static final int SELECTED_FILL = 0xFF4D6355;

    private final HeartSettingsScreen parent;
    private final HeartSettingsMenu menu;
    private final BiConsumer<String, Integer> edit;
    private final List<Timing> timings = new ArrayList<>(3);
    private Button enable;
    private int left, top, panelWidth, panelHeight;

    CoreOverrideScreen(HeartSettingsScreen parent, BiConsumer<String, Integer> edit) {
        super(tr("override_title"));
        this.parent = parent;
        menu = parent.getMenu();
        this.edit = edit;
    }

    private static Component tr(String key) {
        return Component.translatable("core.sablelife." + key);
    }

    @Override protected void init() {
        panelWidth = Math.min(290, width - 24);
        left = (width - panelWidth) / 2;
        top = (height - FIRST_TIMING - 3 * STRIDE - PADDING) / 2;
        int right = left + panelWidth - PADDING;
        button(Component.translatable("dashboard.sablelife.back"), right - BACK_WIDTH, top + PADDING,
                BACK_WIDTH, this::onClose);
        enable = button(Component.empty(), left + PADDING, top + PADDING + STRIDE, panelWidth - 2 * PADDING, this::toggle);
        enable.setTooltip(Tooltip.create(tr("override_help")));
        timings.clear();
        addTiming(CoreOverrideSettings.CHARGE, CoreOverrideSettings.DEFAULTS.chargeSeconds());
        addTiming(CoreOverrideSettings.DURATION, CoreOverrideSettings.DEFAULTS.durationSeconds());
        addTiming(CoreOverrideSettings.COOLDOWN, CoreOverrideSettings.DEFAULTS.cooldownSeconds());
        sync();
    }

    private Button button(Component text, int x, int y, int width, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(text, x, y, width, HEIGHT, action));
    }

    private void addTiming(String key, int fallback) {
        int y = top + FIRST_TIMING + timings.size() * STRIDE;
        int applyX = left + panelWidth - PADDING - APPLY_WIDTH;
        var input = addRenderableWidget(new EditBox(font, applyX - GAP - INPUT_WIDTH, y, INPUT_WIDTH, HEIGHT, tr(key)));
        input.setMaxLength(3);
        input.setFilter(value -> value.matches("[0-9]{0,3}"));
        input.setTooltip(Tooltip.create(tr(key + "_help")));
        var apply = button(Component.literal("✓"), applyX, y, APPLY_WIDTH, () -> apply(key, input));
        timings.add(new Timing(key, fallback, input, apply));
    }

    private boolean canEdit(CompoundTag snapshot) {
        return minecraft.player != null && minecraft.player.containerMenu == menu
                && snapshot.getBoolean("Ready") && snapshot.getBoolean("OverrideEditable");
    }

    private void toggle() {
        var snapshot = menu.snapshot();
        if (canEdit(snapshot)) edit.accept(CoreOverrideSettings.ENABLED, snapshot.getBoolean(CoreOverrideSettings.ENABLED) ? 0 : 1);
    }

    private static int typed(EditBox input) {
        return input.getValue().isEmpty() ? 0 : Integer.parseInt(input.getValue());
    }

    private void apply(String key, EditBox input) {
        var snapshot = menu.snapshot();
        if (!canEdit(snapshot) || !snapshot.getBoolean(CoreOverrideSettings.ENABLED)) return;
        int value = typed(input);
        if (!CoreOverrideSettings.validSeconds(value)) {
            input.setTextColor(0xFF7777);
            setFocused(input);
            return;
        }
        input.setTextColor(0xE0E0E0);
        edit.accept(key, value);
        setFocused(null);
    }

    private void sync() {
        var snapshot = menu.snapshot();
        boolean editable = canEdit(snapshot);
        boolean enabled = snapshot.getBoolean(CoreOverrideSettings.ENABLED);
        enable.active = editable;
        enable.setMessage(Component.literal(enabled ? "☑ " : "☐ ").append(tr("override_allow")));
        LifeUiStyle.fill(enable, enabled ? SELECTED_FILL : 0);
        panelHeight = enabled ? FIRST_TIMING + timings.size() * STRIDE + PADDING : FIRST_TIMING;

        for (var row : timings) {
            row.input.visible = row.apply.visible = enabled;
            row.input.active = row.apply.active = enabled && editable;
            row.input.setEditable(row.input.active);
            if (!row.input.active && (getFocused() == row.input || getFocused() == row.apply)) setFocused(null);
            if (!row.input.isFocused()) {
                row.input.setValue(Integer.toString(row.seconds(snapshot)));
                row.input.setTextColor(0xE0E0E0);
            }
        }
    }

    @Override public void tick() {
        sync();
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical != 0) {
            var snapshot = menu.snapshot();
            if (canEdit(snapshot) && snapshot.getBoolean(CoreOverrideSettings.ENABLED)) for (var row : timings) {
                if (!row.input.isMouseOver(mouseX, mouseY)) continue;
                int current = row.input.isFocused() ? typed(row.input) : row.seconds(snapshot);
                if (!CoreOverrideSettings.validSeconds(current)) current = row.seconds(snapshot);
                int next = Math.clamp(current + (vertical > 0 ? 1 : -1), CoreOverrideSettings.MIN_SECONDS, CoreOverrideSettings.MAX_SECONDS);
                row.input.setValue(Integer.toString(next));
                row.input.setTextColor(0xE0E0E0);
                setFocused(row.input);
                if (next != current) edit.accept(row.key, next);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override public boolean keyPressed(int key, int scancode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) for (var row : timings) {
            if (!row.input.active || getFocused() != row.input) continue;
            apply(row.key, row.input);
            return true;
        }
        return super.keyPressed(key, scancode, modifiers);
    }

    @Override public void onClose() {
        if (minecraft.player != null && minecraft.player.containerMenu == menu) minecraft.setScreen(parent);
        else super.onClose();
    }

    @Override public boolean isPauseScreen() {
        return false;
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left - 2, top - 2, left + panelWidth + 2, top + panelHeight + 2, 0xFF9B614E);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xFF242632);
        drawLabel(graphics, title, top + PADDING, panelWidth - 3 * PADDING - BACK_WIDTH);
        for (var row : timings) if (row.input.visible)
            drawLabel(graphics, tr(row.key), row.input.getY(), row.input.getX() - left - PADDING - GAP);
    }

    private void drawLabel(GuiGraphics graphics, Component text, int y, int availableWidth) {
        float scale = Math.min(LifeUiStyle.scale(), availableWidth / (float)Math.max(1, font.width(text)));
        graphics.pose().pushPose();
        graphics.pose().translate(left + PADDING, y + (HEIGHT - (font.lineHeight - 1) * scale) / 2f, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, 0xFFD9C4ED, false);
        graphics.pose().popPose();
    }

    private record Timing(String key, int fallback, EditBox input, Button apply) {
        int seconds(CompoundTag snapshot) {
            int seconds = snapshot.getInt(key);
            return CoreOverrideSettings.validSeconds(seconds) ? seconds : fallback;
        }
    }
}
