package dev.sablelife.client;

import dev.sablelife.api.core.CoreSetting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A menu-backed picker that returns to the addon's settings page. */
final class AddonChoiceScreen extends Screen {
    private static final int PADDING = 8;
    private static final int BUTTON_HEIGHT = 16;
    private static final int ROW_HEIGHT = 20;
    private static final int HEADER_HEIGHT = PADDING * 2 + BUTTON_HEIGHT;
    private static final int BACK_WIDTH = 56;
    private static final int SELECTED_FILL = 0xFF4D6355;

    private final HeartSettingsScreen parent;
    private final List<CoreSetting.Choice> choices;
    private final Supplier<String> selection;
    private final Consumer<String> apply;
    private final List<Button> buttons = new ArrayList<>();
    private int x, y, panelWidth, panelHeight, rows, page, pages;
    private Button previous, next;
    private boolean initialized;
    private String visibleSelection;

    AddonChoiceScreen(HeartSettingsScreen parent, CoreSetting setting, Supplier<String> selection,
                      Consumer<String> apply) {
        super(Component.translatable(setting.nameKey()));
        this.parent = parent;
        this.choices = setting.choices();
        this.selection = selection;
        this.apply = apply;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(288, width - 16);
        rows = Math.min(choices.size(), Math.max(1, (height - HEADER_HEIGHT - BUTTON_HEIGHT - 24) / ROW_HEIGHT));
        pages = (choices.size() - 1) / rows + 1;
        if (!initialized) {
            String selected = selection.get();
            for (int i = 0; i < choices.size(); i++) {
                if (choices.get(i).id().equals(selected)) {
                    page = i / rows;
                    break;
                }
            }
            initialized = true;
        }
        page = Math.clamp(page, 0, pages - 1);
        panelHeight = HEADER_HEIGHT + rows * ROW_HEIGHT + (pages > 1 ? ROW_HEIGHT : 0) + PADDING;
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;

        button(Component.translatable("dashboard.sablelife.back"), x + panelWidth - PADDING - BACK_WIDTH,
                y + PADDING, BACK_WIDTH, this::onClose);
        buttons.clear();
        int start = page * rows;
        for (int i = start; i < Math.min(choices.size(), start + rows); i++) {
            var choice = choices.get(i);
            var label = Component.translatable(choice.nameKey());
            var row = button(label, x + PADDING, y + HEADER_HEIGHT + (i - start) * ROW_HEIGHT,
                    panelWidth - PADDING * 2, () -> select(choice.id()));
            row.setTooltip(Tooltip.create(label));
            buttons.add(row);
        }
        previous = next = null;
        if (pages > 1) {
            int footer = y + panelHeight - BUTTON_HEIGHT - PADDING;
            previous = button(Component.literal("<"), x + PADDING, footer, 28, () -> turn(-1));
            next = button(Component.literal(">"), x + panelWidth - PADDING - 28, footer, 28, () -> turn(1));
            previous.active = page > 0;
            next.active = page + 1 < pages;
        }
        sync(selection.get());
    }

    private Button button(Component label, int buttonX, int buttonY, int buttonWidth, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(label, buttonX, buttonY, buttonWidth, BUTTON_HEIGHT, action));
    }

    private void sync(String selected) {
        visibleSelection = selected;
        for (int i = 0; i < buttons.size(); i++) {
            var row = buttons.get(i);
            var choice = choices.get(page * rows + i);
            boolean current = choice.id().equals(selected);
            var label = Component.translatable(choice.nameKey());
            row.setMessage(current ? Component.literal("✓ ").append(label) : label);
            row.active = selected != null;
            LifeUiStyle.fill(row, current ? SELECTED_FILL : 0);
        }
    }

    private boolean turn(int direction) {
        int target = page + direction;
        if (target < 0 || target >= pages) return false;
        page = target;
        rebuildWidgets();
        return true;
    }

    private void select(String id) {
        String selected = selection.get();
        if (selected != null && !selected.equals(id)) apply.accept(id);
        onClose();
    }

    @Override
    public void tick() {
        String selected = selection.get();
        if (selected == null) {
            onClose();
            return;
        }
        if (!Objects.equals(visibleSelection, selected)) sync(selected);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical != 0 && mouseX >= x && mouseX < x + panelWidth && mouseY >= y && mouseY < y + panelHeight
                && turn(vertical > 0 ? -1 : 1)) return true;
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public void onClose() {
        if (minecraft.player != null && minecraft.player.containerMenu == parent.getMenu()) minecraft.setScreen(parent);
        else minecraft.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(x - 2, y - 2, x + panelWidth + 2, y + panelHeight + 2, 0xFF9B614E);
        graphics.fill(x, y, x + panelWidth, y + panelHeight, 0xFF242632);
        int labelWidth = panelWidth - PADDING * 3 - BACK_WIDTH;
        LifeUiStyle.drawButtonLabel(graphics, title, x + PADDING, y + PADDING, labelWidth, BUTTON_HEIGHT, 0xD9C4ED);
        if (previous != null) {
            LifeUiStyle.drawPageNumber(graphics, font, Component.literal((page + 1) + " / " + pages), previous, next, 0, 0);
        }
    }
}
