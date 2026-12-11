package dev.sablelife.client;

import dev.sablelife.heart.ManualFootProtection;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static dev.sablelife.client.FootProtectionScreen.tr;

/** Edits one saved foot area as a single server-side update. */
final class FootAreaEditor extends Screen {
    private static final int PADDING = 10, GAP = 5, PANEL_HEIGHT = 218, SIZE_Y = 147;
    private static final int ACTIONS_Y = SIZE_Y + 29;
    private static final List<String> AXES = List.of("X", "Y", "Z");

    private final FootProtectionScreen parent;
    private final int number;
    private FootProtectionScreen.Area saved, pending;
    private EditBox name;
    private List<EditBox> sizes = List.of();
    private Button save, remark, partMode, fullProtectionMode;
    private boolean wholePart, fullProtection;
    private int x, y, panelWidth, awaitingTicks;
    private Component error;

    FootAreaEditor(FootProtectionScreen parent, FootProtectionScreen.Area area, int number) {
        super(tr("edit_title"));
        this.parent = parent;
        this.saved = area;
        this.wholePart = area.wholePart();
        this.fullProtection = area.fullProtection();
        this.number = number;
    }

    @Override protected void init() {
        String draftName = name == null ? saved.name() : name.getValue();
        var draftSizes = sizes.isEmpty() ? List.of(number(saved.sizeX()), number(saved.sizeY()), number(saved.sizeZ()))
                : sizes.stream().map(EditBox::getValue).toList();
        panelWidth = Math.min(304, width - 20);
        x = (width - panelWidth) / 2;
        y = (height - PANEL_HEIGHT) / 2;
        int inner = panelWidth - 2 * PADDING;
        var back = Component.translatable("dashboard.sablelife.back");
        addRenderableWidget(LifeUiStyle.button(back, x + panelWidth - PADDING - 68, y + 8, 68, 17, this::onClose));

        name = input(x + PADDING, y + 44, inner, ManualFootProtection.NAME_LIMIT, tr("name"));
        name.setHint(tr("entry", number));
        name.setFilter(value -> value.codePoints().noneMatch(Character::isISOControl));
        name.setValue(draftName);
        name.setResponder(ignored -> draftChanged(name));
        partMode = addRenderableWidget(LifeUiStyle.button(Component.empty(), x + PADDING, y + 70, inner, 18, this::togglePartMode));
        partMode.setTooltip(Tooltip.create(tr("whole_part_help")));
        fullProtectionMode = addRenderableWidget(LifeUiStyle.button(Component.empty(), x + PADDING, y + 92, inner, 18,
                this::toggleFullProtection));
        fullProtectionMode.setTooltip(Tooltip.create(tr("full_protection_help")));
        var boxes = new ArrayList<EditBox>(AXES.size());
        for (int index = 0; index < AXES.size(); index++) {
            int left = (inner + GAP) * index / AXES.size();
            int right = (inner + GAP) * (index + 1) / AXES.size() - GAP;
            var box = input(x + PADDING + left, y + SIZE_Y, right - left, 12, tr("axis", AXES.get(index)));
            box.setFilter(value -> value.matches("[0-9]{0,2}(\\.[0-9]{0,9})?"));
            box.setValue(draftSizes.get(index));
            box.setTooltip(Tooltip.create(tr("size_help")));
            box.setResponder(ignored -> draftChanged(box));
            boxes.add(box);
        }
        sizes = List.copyOf(boxes);

        int split = (inner - GAP) / 2;
        remark = addRenderableWidget(LifeUiStyle.button(Component.empty(), x + PADDING, y + ACTIONS_Y, split, 18,
                () -> parent.send(ManualFootProtection.MARK, saved.id().toString())));
        save = addRenderableWidget(LifeUiStyle.button(tr("save"), x + PADDING + split + GAP, y + ACTIONS_Y,
                inner - split - GAP, 18, this::save));
        updateModeLabels();
        refresh(parent.menu().snapshot().getBoolean("LiveControls"));
    }

    private EditBox input(int left, int top, int width, int maximum, Component label) {
        var box = addRenderableWidget(new EditBox(font, left, top, width, 18, label));
        box.setMaxLength(maximum);
        return box;
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private void draftChanged(EditBox input) {
        input.setTextColor(0xE0E0E0);
        error = null;
        refresh(parent.menu().snapshot().getBoolean("LiveControls"));
    }

    private static double size(EditBox box) {
        try {
            return Double.parseDouble(box.getValue());
        } catch (NumberFormatException invalid) {
            return Double.NaN;
        }
    }

    private FootProtectionScreen.Area draft() {
        return new FootProtectionScreen.Area(saved.id(), name.getValue().strip(),
                size(sizes.get(0)), size(sizes.get(1)), size(sizes.get(2)), wholePart, fullProtection);
    }

    private void updateModeLabels() {
        var state = Component.translatable("core.sablelife." + (wholePart ? "on" : "off"));
        partMode.setMessage(tr("whole_part", state));
        var fullState = Component.translatable("core.sablelife." + (fullProtection ? "on" : "off"));
        fullProtectionMode.setMessage(tr("full_protection", fullState));
        remark.setMessage(tr(wholePart ? "remark_part" : "remark"));
        remark.setTooltip(Tooltip.create(tr(wholePart ? "remark_part_help" : "remark_help")));
    }

    private void togglePartMode() {
        if (!partMode.active || (!wholePart && !validateSizes())) return;
        wholePart = !wholePart;
        if (!wholePart) fullProtection = false;
        error = null;
        updateModeLabels();
        refresh(parent.menu().snapshot().getBoolean("LiveControls"));
    }

    private void toggleFullProtection() {
        if (!fullProtectionMode.active) return;
        fullProtection = !fullProtection;
        error = null;
        updateModeLabels();
        refresh(parent.menu().snapshot().getBoolean("LiveControls"));
    }

    private boolean validateSizes() {
        boolean valid = true;
        for (var box : sizes) {
            double value = size(box);
            boolean inRange = value >= ManualFootProtection.MIN_SIDE && value <= ManualFootProtection.MAX_SIDE;
            box.setTextColor(inRange ? 0xE0E0E0 : 0xFF7777);
            valid &= inRange;
        }
        if (!valid) error = tr("size_help");
        return valid;
    }

    private void save() {
        if (!save.active || !validateSizes()) return;
        pending = draft();
        awaitingTicks = 0;
        int mode = pending.fullProtection() ? 2 : pending.wholePart() ? 1 : 0;
        parent.send(ManualFootProtection.SAVE_MODE, mode, pending.id() + "|"
                + number(pending.sizeX()) + "|" + number(pending.sizeY()) + "|" + number(pending.sizeZ()) + "|" + pending.name());
        refresh(true);
    }

    private void refresh(boolean editable) {
        boolean canChange = editable && pending == null;
        name.active = canChange;
        name.setEditable(canChange);
        partMode.active = canChange;
        fullProtectionMode.active = canChange && wholePart;
        if (!fullProtectionMode.active && getFocused() == fullProtectionMode) setFocused(null);
        boolean editSizes = canChange && !wholePart;
        for (var box : sizes) {
            box.active = editSizes;
            box.setEditable(editSizes);
            if (!editSizes && getFocused() == box) setFocused(null);
        }
        boolean dirty = !saved.equals(draft());
        save.active = canChange && dirty;
        remark.active = canChange && !dirty;
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.menu()) {
            minecraft.setScreen(null);
            return;
        }
        var snapshot = parent.menu().snapshot();
        var current = parent.area(saved.id(), snapshot);
        if (current == null) {
            onClose();
            return;
        }
        if (pending != null && pending.equals(current)) {
            onClose();
            return;
        }
        if (pending != null && ++awaitingTicks > 60) {
            pending = null;
            error = tr("save_failed");
        }
        saved = current;
        refresh(snapshot.getBoolean("LiveControls"));
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == 257 || key == 335) && save.active) {
            save();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical != 0) {
            for (var box : sizes) {
                if (!box.active || !box.isMouseOver(mouseX, mouseY)) continue;
                try {
                    var value = new BigDecimal(box.getValue()).add(BigDecimal.valueOf(vertical > 0 ? 1 : -1));
                    box.setValue(value.max(BigDecimal.valueOf(ManualFootProtection.MIN_SIDE))
                            .min(BigDecimal.valueOf(ManualFootProtection.MAX_SIDE))
                            .stripTrailingZeros().toPlainString());
                } catch (NumberFormatException ignored) {}
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.renderBackground(graphics, mouseX, mouseY, partial);
        FootProtectionScreen.drawPanel(graphics, x, y, panelWidth, PANEL_HEIGHT);
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 98),
                x + PADDING, y + 13, 0xFFE6D8EA, false);
        graphics.drawString(font, tr("name"), x + PADDING, y + 32, 0xFFE6D8EA, false);
        int dimensionsColor = wholePart ? 0xFF827C89 : 0xFFE6D8EA;
        graphics.drawString(font, tr("size"), x + PADDING, y + SIZE_Y - 27, dimensionsColor, false);
        for (int index = 0; index < AXES.size(); index++) {
            var box = sizes.get(index);
            graphics.drawCenteredString(font, AXES.get(index), box.getX() + box.getWidth() / 2, y + SIZE_Y - 12, dimensionsColor);
        }
        if (error != null) {
            graphics.drawString(font, font.plainSubstrByWidth(error.getString(), panelWidth - 2 * PADDING),
                    x + PADDING, y + ACTIONS_Y + 24, 0xFF9696, false);
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
