package dev.sablelife.client;

import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.HeartSettingsMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import dev.sablelife.module.ModuleFields;
import java.util.function.BiConsumer;

final class TargetPriorityScreen extends Screen {
    private static final int PADDING = 8;
    private static final int GAP = 6;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BACK_WIDTH = 56;
    private static final int PRIORITY_COUNT = 4;
    private static final int TIMING_STRIDE = 24;
    private static final int APPLY_WIDTH = 26;
    private static final int RANGE_WIDTH = 28;
    private static final int INPUT_WIDTH = 44;
    private static final int MIN_SECONDS = 1;
    private static final int MAX_SECONDS = 30;
    private static final int DEFAULT_SECONDS = 3;
    private static final int SELECTED_FILL = 0xFF4D6355;
    private static final String PRIORITY_KEY = "targetPriority";
    private static final String DAMAGE_KEY = "targetDamagePriority";
    private static final String DURATION_KEY = "targetDamageDuration";
    private static final String COOLDOWN_KEY = "targetDamageCooldown";

    private final HeartSettingsScreen parent;
    private final HeartSettingsMenu menu;
    private final BiConsumer<String, Integer> edit;
    private static final String SORT_KEY = "targetSort";
    private static final ModuleFields.Field SORTS = ModuleFields.sensorPriorityField();
    private Button typeChoice, sortChoice;
    private final Component note = tr("target_damage_priority_note");
    private final Component range = Component.literal(MIN_SECONDS + "–" + MAX_SECONDS);
    private Button damagePriority, durationApply, cooldownApply;
    private EditBox duration, cooldown, random, randomMax;
    private Button randomApply;
    private int x, y, panelWidth, panelHeight, noteOffset, shortNoteOffset, noteHeight;

    TargetPriorityScreen(HeartSettingsScreen parent, BiConsumer<String, Integer> edit) {
        super(tr("target_priority_label"));
        this.parent = parent;
        this.menu = parent.getMenu();
        this.edit = edit;
    }

    private static Component tr(String key) {
        return Component.translatable("core.sablelife." + key);
    }

    static Component summary(CompoundTag snapshot) {
        Component priority = selectedPriority(snapshot) == 0 ? sortLabel(selectedSort(snapshot)) : choice(selectedPriority(snapshot));
        return snapshot.getBoolean(DAMAGE_KEY)
                ? Component.translatable("core.sablelife.target_priority_with_damage", priority) : priority;
    }

    private static Component choice(int index) {
        return tr("target_priority_" + index);
    }

    private static int selectedPriority(CompoundTag snapshot) {
        return Math.clamp(snapshot.getInt(PRIORITY_KEY), 0, PRIORITY_COUNT - 1);
    }

    private boolean canEdit(CompoundTag snapshot) {
        return minecraft != null && minecraft.player != null && minecraft.player.containerMenu == menu
                && snapshot.getBoolean("Ready") && snapshot.getBoolean("LiveControls");
    }

    @Override
    protected void init() {
        panelWidth = Math.min(308, width - 24);
        int contentWidth = panelWidth - PADDING * 2;
        int priorityTop = PADDING + BUTTON_HEIGHT + GAP;
        int damageOffset = priorityTop + 2 * (BUTTON_HEIGHT + GAP) + GAP;
        shortNoteOffset = damageOffset + BUTTON_HEIGHT + GAP;
        noteHeight = font.split(note, contentWidth).size() * font.lineHeight + PADDING;
        x = (width - panelWidth) / 2;
        // The header and checkbox stay put when the timing rows expand below them.
        y = Math.max(3, (height - shortNoteOffset - 3 * TIMING_STRIDE - noteHeight) / 2);

        button(Component.translatable("dashboard.sablelife.back"), x + panelWidth - PADDING - BACK_WIDTH,
                y + PADDING, BACK_WIDTH, this::onClose);
        int choiceWidth = contentWidth * 3 / 5;
        int choiceX = x + panelWidth - PADDING - choiceWidth;
        typeChoice = button(Component.empty(), choiceX, y + priorityTop, choiceWidth, () -> choose(true));
        sortChoice = button(Component.empty(), choiceX, y + priorityTop + BUTTON_HEIGHT + GAP, choiceWidth, () -> choose(false));
        typeChoice.setTooltip(Tooltip.create(tr("target_priority_help")));
        sortChoice.setTooltip(Tooltip.create(tr("target_priority_help")));
        damagePriority = button(Component.empty(), x + PADDING, y + damageOffset, contentWidth, this::toggleDamage);
        damagePriority.setTooltip(Tooltip.create(tr("target_damage_priority_help")));
        int applyX = x + panelWidth - PADDING - APPLY_WIDTH;
        int inputX = applyX - GAP - RANGE_WIDTH - INPUT_WIDTH;
        int randomY = y + damageOffset - 3;
        random = addRenderableWidget(new EditBox(font,applyX-2*(INPUT_WIDTH+GAP),randomY,INPUT_WIDTH,BUTTON_HEIGHT,tr("random_interval")));
        randomMax = addRenderableWidget(new EditBox(font,applyX-INPUT_WIDTH-GAP,randomY,INPUT_WIDTH,BUTTON_HEIGHT,tr("random_interval")));
        randomMax.setMaxLength(6);
        randomMax.setFilter(v -> v.matches("[0-9]*[.]?[0-9]{0,2}"));
        randomMax.setTooltip(Tooltip.create(Component.translatable("dashboard.sablelife.property_help.targetRandomTicks")));
        random.setMaxLength(6);
        random.setFilter(v -> v.matches("[0-9]*[.]?[0-9]{0,2}"));
        random.setTooltip(Tooltip.create(Component.translatable("dashboard.sablelife.property_help.targetRandomTicks")));
        randomApply = button(Component.literal("✓"),applyX,randomY,APPLY_WIDTH,this::applyRandom);
        int durationY = y + shortNoteOffset;
        int cooldownY = durationY + TIMING_STRIDE;
        duration = timingInput(inputX, durationY, "target_damage_duration");
        cooldown = timingInput(inputX, cooldownY, "target_damage_cooldown");
        durationApply = button(Component.literal("✓"), applyX, durationY, APPLY_WIDTH, () -> apply(duration, DURATION_KEY));
        cooldownApply = button(Component.literal("✓"), applyX, cooldownY, APPLY_WIDTH, () -> apply(cooldown, COOLDOWN_KEY));
        sync();
    }

    private Button button(Component label, int x, int y, int width, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(label, x, y, width, BUTTON_HEIGHT, action));
    }

    private EditBox timingInput(int x, int y, String label) {
        var input = addRenderableWidget(new EditBox(font, x, y, INPUT_WIDTH, BUTTON_HEIGHT, tr(label)));
        input.setMaxLength(2);
        input.setFilter(value -> value.matches("[0-9]{0,2}"));
        input.setTooltip(Tooltip.create(tr(label + "_help")));
        return input;
    }

    private static int selectedSort(CompoundTag snapshot) {
        return Math.clamp(snapshot.getInt(SORT_KEY), 1, CoreRelations.RANDOM_SORT);
    }

    private static Component sortLabel(int index) {
        return Component.translatable("dashboard.sablelife.choice_" + SORTS.choiceKey(index));
    }

    private void choose(boolean type) {
        var snapshot = menu.snapshot();
        if (!canEdit(snapshot)) return;
        VisualEffectPickerScreen.choose(this, tr(type ? "target_type_priority" : "target_sort"),
                type ? VisualEffectPickerScreen.range(PRIORITY_COUNT) : java.util.stream.IntStream.rangeClosed(1, CoreRelations.RANDOM_SORT).boxed().toList(),
                type ? selectedPriority(snapshot) : selectedSort(snapshot), 1,
                type ? TargetPriorityScreen::choice : TargetPriorityScreen::sortLabel,
                value -> {
                    if (canEdit(menu.snapshot())) edit.accept(type ? PRIORITY_KEY : SORT_KEY, value);
                });
    }

    private void toggleDamage() {
        var snapshot = menu.snapshot();
        if (canEdit(snapshot)) edit.accept(DAMAGE_KEY, snapshot.getBoolean(DAMAGE_KEY) ? 0 : 1);
    }

    private static int seconds(CompoundTag snapshot, String key) {
        return snapshot.contains(key) ? Math.clamp(snapshot.getInt(key), MIN_SECONDS, MAX_SECONDS) : DEFAULT_SECONDS;
    }

    private static int typedSeconds(EditBox input) {
        return input.getValue().isEmpty() ? 0 : Integer.parseInt(input.getValue());
    }

    private void apply(EditBox input, String key) {
        var snapshot = menu.snapshot();
        if (!canEdit(snapshot) || !snapshot.getBoolean(DAMAGE_KEY)) return;
        int value = typedSeconds(input);
        if (value < MIN_SECONDS || value > MAX_SECONDS) {
            input.setTextColor(0xFF7777);
            setFocused(input);
            return;
        }
        edit.accept(key, value);
        setFocused(null);
    }

    private void syncTiming(EditBox input, Button apply, int seconds, boolean visible, boolean editable) {
        input.visible = apply.visible = visible;
        input.active = apply.active = visible && editable;
        input.setEditable(input.active);
        if (!input.active && (getFocused() == input || getFocused() == apply)) setFocused(null);
        if (!input.isFocused()) {
            input.setValue(Integer.toString(seconds));
            input.setTextColor(0xE0E0E0);
        }
    }

    private void applyRandom() {
        if (!random.active || !canEdit(menu.snapshot())) return;
        int packed = RandomInterval.range(random.getValue(), randomMax.getValue());
        if (packed == 0) {
            var invalid = RandomInterval.ticks(random.getValue()) == 0 ? random : randomMax;
            invalid.setTextColor(0xFF7777);
            setFocused(invalid);
            return;
        }
        edit.accept(CoreRelations.RANDOM_RANGE, packed);
        setFocused(null);
    }

    private void sync() {
        var snapshot = menu.snapshot();
        boolean editable = canEdit(snapshot);
        typeChoice.active = sortChoice.active = editable;
        typeChoice.setMessage(choice(selectedPriority(snapshot)));
        sortChoice.setMessage(sortLabel(selectedSort(snapshot)));
        boolean show = selectedSort(snapshot) == CoreRelations.RANDOM_SORT;
        random.visible = randomMax.visible = randomApply.visible = show;
        random.active = randomMax.active = randomApply.active = show && editable;
        random.setEditable(random.active);
        randomMax.setEditable(random.active);
        if (!random.active && (random.isFocused() || randomMax.isFocused())) setFocused(null);
        if (!random.isFocused() && !randomMax.isFocused()) {
            int ticks = snapshot.getInt(CoreRelations.RANDOM_TICKS);
            if (ticks <= 0) ticks = CoreRelations.DEFAULT_RANDOM_TICKS;
            random.setValue(RandomInterval.seconds(ticks));
            randomMax.setValue(RandomInterval.seconds(Math.max(ticks, snapshot.getInt(CoreRelations.RANDOM_MAX))));
            randomMax.setTextColor(0xE0E0E0);
            random.setTextColor(0xE0E0E0);
        }
        int offset = show ? TIMING_STRIDE : 0;
        damagePriority.setY(y+shortNoteOffset-BUTTON_HEIGHT-GAP+offset);
        duration.setY(y+shortNoteOffset+offset);
        durationApply.setY(duration.getY());
        cooldown.setY(duration.getY()+TIMING_STRIDE);
        cooldownApply.setY(cooldown.getY());
        boolean enabled = snapshot.getBoolean(DAMAGE_KEY);
        damagePriority.active = editable;
        damagePriority.setMessage(Component.literal(enabled ? "☑ " : "☐ ").append(tr("target_damage_priority")));
        LifeUiStyle.fill(damagePriority, enabled ? SELECTED_FILL : 0);
        syncTiming(duration, durationApply, seconds(snapshot, DURATION_KEY), enabled, editable);
        syncTiming(cooldown, cooldownApply, seconds(snapshot, COOLDOWN_KEY), enabled, editable);
        noteOffset = shortNoteOffset + offset + (enabled ? 2 * TIMING_STRIDE : 0);
        panelHeight = noteOffset + noteHeight;
    }

    @Override
    public void tick() {
        sync();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        var bound = randomMax.isMouseOver(mouseX,mouseY) ? randomMax : random;
        if (vertical != 0 && bound.active && bound.isMouseOver(mouseX, mouseY) && canEdit(menu.snapshot())) {
            int current = RandomInterval.ticks(bound.getValue());
            int next = Math.clamp(current + (vertical > 0 ? 1 : -1),1,CoreRelations.MAX_RANDOM_TICKS);
            bound.setValue(RandomInterval.seconds(next));
            bound.setTextColor(0xE0E0E0);
            setFocused(bound);
            int range = RandomInterval.range(random.getValue(),randomMax.getValue());
            if (current != next && range != 0) edit.accept(CoreRelations.RANDOM_RANGE, range);
            return true;
        }
        if (vertical != 0 && (duration.isMouseOver(mouseX, mouseY) || cooldown.isMouseOver(mouseX, mouseY))) {
            var snapshot = menu.snapshot();
            if (canEdit(snapshot) && snapshot.getBoolean(DAMAGE_KEY)) {
                boolean adjustDuration = duration.isMouseOver(mouseX, mouseY);
                var input = adjustDuration ? duration : cooldown;
                String key = adjustDuration ? DURATION_KEY : COOLDOWN_KEY;
                int current = input.isFocused() ? typedSeconds(input) : seconds(snapshot, key);
                if (current < MIN_SECONDS || current > MAX_SECONDS) current = seconds(snapshot, key);
                int next = Math.clamp(current + (vertical > 0 ? 1 : -1), MIN_SECONDS, MAX_SECONDS);
                input.setValue(Integer.toString(next));
                input.setTextColor(0xE0E0E0);
                setFocused(input);
                if (next != current) edit.accept(key, next);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (random.active && (getFocused() == random || getFocused() == randomMax)) { applyRandom(); return true; }
            if (duration.active && getFocused() == duration) {
                apply(duration, DURATION_KEY);
                return true;
            }
            if (cooldown.active && getFocused() == cooldown) {
                apply(cooldown, COOLDOWN_KEY);
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (minecraft.player != null && minecraft.player.containerMenu == menu) minecraft.setScreen(parent);
        else super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(x - 2, y - 2, x + panelWidth + 2, y + panelHeight + 2, 0xFF9B614E);
        graphics.fill(x, y, x + panelWidth, y + panelHeight, 0xFF242632);
        drawLabel(graphics, title, x + PADDING, y + PADDING, panelWidth - PADDING * 3 - BACK_WIDTH);
        int labelWidth = typeChoice.getX() - x - PADDING - GAP;
        drawLabel(graphics, tr("target_type_priority"), x + PADDING, typeChoice.getY(), labelWidth);
        drawLabel(graphics, tr("target_sort"), x + PADDING, sortChoice.getY(), labelWidth);
        if (random.visible) drawLabel(graphics, tr("random_interval"), x+PADDING, random.getY(), random.getX()-x-PADDING-GAP);
        if (duration.visible) {
            drawTiming(graphics, duration, "target_damage_duration");
            drawTiming(graphics, cooldown, "target_damage_cooldown");
        }
        graphics.drawWordWrap(font, note, x + PADDING, y + noteOffset, panelWidth - PADDING * 2, 0xFFAEB8C7);
    }

    private void drawTiming(GuiGraphics graphics, EditBox input, String label) {
        int left = x + PADDING;
        drawLabel(graphics, tr(label), left, input.getY(), input.getX() - left - GAP);
        graphics.drawCenteredString(font, range, input.getX() + INPUT_WIDTH + RANGE_WIDTH / 2,
                input.getY() + (input.getHeight() - (font.lineHeight - 1)) / 2, 0xFFAEB8C7);
    }

    private void drawLabel(GuiGraphics graphics, Component label, int left, int top, int availableWidth) {
        float scale = Math.min(LifeUiStyle.scale(), availableWidth / (float) Math.max(1, font.width(label)));
        graphics.pose().pushPose();
        graphics.pose().translate(left, top + (BUTTON_HEIGHT - (font.lineHeight - 1) * scale) / 2f, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, label, 0, 0, 0xFFD9C4ED, false);
        graphics.pose().popPose();
    }
}
