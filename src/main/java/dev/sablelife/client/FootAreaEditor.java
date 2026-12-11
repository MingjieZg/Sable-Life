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

/** Autosaves valid changes to a foot area and waits for the server before leaving to preview or re-mark. */
final class FootAreaEditor extends Screen {
    private static final int PADDING = 10, GAP = 5, PANEL_HEIGHT = 218, SIZE_Y = 147;
    private static final int ACTIONS_Y = SIZE_Y + 29;
    private static final int SAVE_DELAY = 6, SAVE_TIMEOUT = 60;
    private static final List<String> AXES = List.of("X", "Y", "Z");

    private final FootProtectionScreen parent;
    private final int number;
    private FootProtectionScreen.Area saved, pending;
    private EditBox name;
    private List<EditBox> sizes = List.of();
    private Button preview, remark, partMode, fullProtectionMode;
    private boolean wholePart, fullProtection, editable, syncing;
    private int x, y, panelWidth, awaitingTicks, saveDelay = -1;
    private Runnable afterSave;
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
        name.setResponder(ignored -> draftChanged());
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
            box.setResponder(ignored -> draftChanged());
            boxes.add(box);
        }
        sizes = List.copyOf(boxes);

        int split = (inner - GAP) / 2;
        remark = addRenderableWidget(LifeUiStyle.button(Component.empty(), x + PADDING, y + ACTIONS_Y, split, 18,
                () -> afterSaving(() -> parent.send(ManualFootProtection.MARK, saved.id().toString()))));
        preview = addRenderableWidget(LifeUiStyle.button(Component.translatable("core.sablelife.preview"),
                x + PADDING + split + GAP, y + ACTIONS_Y, inner - split - GAP, 18,
                () -> afterSaving(() -> parent.send(ManualFootProtection.PREVIEW, 1, saved.id().toString()))));
        editable = parent.menu().snapshot().getBoolean("LiveControls");
        updateModeLabels();
        refresh();
    }

    private EditBox input(int left, int top, int width, int maximum, Component label) {
        var box = addRenderableWidget(new EditBox(font, left, top, width, 18, label));
        box.setMaxLength(maximum);
        return box;
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private void draftChanged() {
        if (syncing) return;
        saveDelay = SAVE_DELAY;
        error = validDimensions() ? null : tr("size_help");
        refresh();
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
                savedOrEditedSize(0, saved.sizeX()), savedOrEditedSize(1, saved.sizeY()),
                savedOrEditedSize(2, saved.sizeZ()), wholePart, fullProtection);
    }

    private double savedOrEditedSize(int axis, double previous) {
        double value = size(sizes.get(axis));
        return validSize(value) ? value : previous;
    }

    private static boolean validSize(double value) {
        return value >= ManualFootProtection.MIN_SIDE && value <= ManualFootProtection.MAX_SIDE;
    }

    private boolean validDimensions() {
        return wholePart || sizes.stream().allMatch(box -> validSize(size(box)));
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
        if (!partMode.active || !validDimensions()) return;
        wholePart = !wholePart;
        if (!wholePart) fullProtection = false;
        updateModeLabels();
        draftChanged();
    }

    private void toggleFullProtection() {
        if (!fullProtectionMode.active) return;
        fullProtection = !fullProtection;
        updateModeLabels();
        draftChanged();
    }

    private void afterSaving(Runnable action) {
        if (afterSave != null) return;
        afterSave = action;
        saveChanges();
        refresh();
    }

    private void saveChanges() {
        if (pending != null) return;
        saveDelay = -1;
        if (!editable || saved.equals(draft())) {
            var action = afterSave;
            afterSave = null;
            if (action != null) action.run();
            return;
        }
        pending = draft();
        awaitingTicks = 0;
        int mode = pending.fullProtection() ? 2 : pending.wholePart() ? 1 : 0;
        parent.send(ManualFootProtection.SAVE_MODE, mode, pending.id() + "|"
                + number(pending.sizeX()) + "|" + number(pending.sizeY()) + "|" + number(pending.sizeZ()) + "|" + pending.name());
    }

    private void refresh() {
        boolean canChange = editable && afterSave == null;
        name.active = canChange;
        name.setEditable(canChange);
        partMode.active = canChange;
        fullProtectionMode.active = canChange && wholePart;
        if (!fullProtectionMode.active && getFocused() == fullProtectionMode) setFocused(null);
        boolean editSizes = canChange && !wholePart;
        for (var box : sizes) {
            box.active = editSizes;
            box.setEditable(editSizes);
            box.setTextColor(validSize(size(box)) ? 0xE0E0E0 : 0xFF7777);
            if (!editSizes && getFocused() == box) setFocused(null);
        }
        boolean dimensionsReady = validDimensions();
        preview.active = afterSave == null && dimensionsReady;
        remark.active = canChange && dimensionsReady;
    }

    /** Pick up changes from another editor without replacing fields this editor is working on. */
    private void syncUntouchedFields(FootProtectionScreen.Area current) {
        if (current.equals(saved)) return;
        syncing = true;
        try {
            if (!saved.name().equals(current.name()) && name.getValue().strip().equals(saved.name()))
                name.setValue(current.name());
            syncSize(0, saved.sizeX(), current.sizeX());
            syncSize(1, saved.sizeY(), current.sizeY());
            syncSize(2, saved.sizeZ(), current.sizeZ());
            if (wholePart == saved.wholePart() && fullProtection == saved.fullProtection()) {
                wholePart = current.wholePart();
                fullProtection = current.fullProtection();
                updateModeLabels();
            }
        } finally {
            syncing = false;
        }
    }

    private void syncSize(int index, double previous, double current) {
        var box = sizes.get(index);
        if (previous != current && size(box) == previous) box.setValue(number(current));
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.menu()) {
            minecraft.setScreen(null);
            return;
        }
        var snapshot = parent.menu().snapshot();
        var current = parent.area(saved.id(), snapshot);
        if (current == null) {
            minecraft.setScreen(parent);
            return;
        }
        editable = snapshot.getBoolean("LiveControls");
        if (pending == null) {
            syncUntouchedFields(current);
        } else if (pending.equals(current)) {
            pending = null;
        } else if (++awaitingTicks > SAVE_TIMEOUT) {
            pending = null;
            afterSave = null;
            saveDelay = -1;
            error = tr("save_failed");
        }
        saved = current;
        if (saveDelay > 0) saveDelay--;
        if (afterSave != null || saveDelay == 0) saveChanges();
        refresh();
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == 257 || key == 335) && getFocused() instanceof EditBox) {
            saveChanges();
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
    @Override public void onClose() { afterSaving(() -> minecraft.setScreen(parent)); }
}
