package dev.sablelife.client;

import dev.sablelife.module.InspectionSnapshot;
import dev.sablelife.module.ModuleSearch;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

final class InspectionScreen extends Screen {
    private static final int ROW_HEIGHT = 22;
    private static final int ROWS_TOP = 54;
    private static final int PANEL_CHROME = 100;
    private static final int PADDING = 12;
    private final List<RowButton> rowButtons = new ArrayList<>();
    private List<InspectionSnapshot.Row> rows;
    private List<InspectionSnapshot.Row> matches = List.of();
    private String query = "";
    private EditBox search;
    private Button previous;
    private Button next;
    private Button done;
    private int capacity;
    private int page;
    private int pageCount;
    private int x;
    private int y;
    private int panelWidth;
    private int panelHeight;

    InspectionScreen(List<InspectionSnapshot.Row> rows) {
        super(Component.translatable("screen.sablelife.inspection"));
        this.rows = List.copyOf(rows);
    }

    void updateRows(List<InspectionSnapshot.Row> rows) {
        if (this.rows.equals(rows)) return;
        this.rows = List.copyOf(rows);
        if (search != null) {
            layout();
            filterRows();
        }
    }

    @Override
    protected void init() {
        var searchLabel = Component.translatable("dashboard.sablelife.module_search");
        search = addRenderableWidget(new EditBox(font, 0, 0, 1, 18, searchLabel));
        search.setMaxLength(80);
        search.setHint(searchLabel);
        previous = addRenderableWidget(LifeUiStyle.button(Component.literal("‹"), 0, 0, 28, 19, () -> turn(-1)));
        next = addRenderableWidget(LifeUiStyle.button(Component.literal("›"), 0, 0, 28, 19, () -> turn(1)));
        done = addRenderableWidget(LifeUiStyle.button(Component.translatable("gui.done"), 0, 0, 62, 19, this::onClose));
        previous.setTabOrderGroup(1);
        next.setTabOrderGroup(1);
        done.setTabOrderGroup(1);
        layout();
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            page = 0;
            filterRows();
        });
        filterRows();
    }

    private void layout() {
        capacity = Math.clamp((height - PANEL_CHROME - 16) / ROW_HEIGHT, 1, 8);
        panelWidth = Math.min(338, width - 20);
        panelHeight = PANEL_CHROME + Math.clamp(rows.size(), 1, capacity) * ROW_HEIGHT;
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;
        int left = x + PADDING;
        search.setX(left);
        search.setY(y + 28);
        search.setWidth(panelWidth - PADDING * 2);
        int controls = y + panelHeight - 31;
        previous.setPosition(left, controls);
        next.setPosition(left + 34, controls);
        done.setPosition(x + panelWidth - PADDING - done.getWidth(), controls);
    }

    private void filterRows() {
        matches = query.isBlank() ? rows : rows.stream().filter(row -> ModuleSearch.matches(
                row.name(), row.moduleType(), ModuleText.name(row.moduleType()).getString(), row.number(), query)).toList();
        refreshRows();
    }

    private void refreshRows() {
        for (var entry : rowButtons) {
            if (getFocused() == entry.button()) setFocused(null);
            removeWidget(entry.button());
        }
        rowButtons.clear();
        pageCount = Math.max(1, (matches.size() + capacity - 1) / capacity);
        page = Math.clamp(page, 0, pageCount - 1);
        previous.active = page > 0;
        next.active = page + 1 < pageCount;
        int left = x + PADDING;
        int contentWidth = panelWidth - PADDING * 2;
        int rowY = y + ROWS_TOP;
        for (int i = page * capacity; i < Math.min(matches.size(), (page + 1) * capacity); i++) {
            var row = matches.get(i);
            var button = addRenderableWidget(LifeUiStyle.button(Component.empty(), left, rowY, contentWidth, 19,
                    () -> { InspectionClient.toggle(row); refreshChecks(); }));
            LifeUiStyle.bookmark(button, ModuleCategory.of(row.moduleType()).color);
            button.setTooltip(Tooltip.create(InspectionClient.name(row).copy().append("\n")
                    .append(ModuleText.description(row.moduleType()))));
            rowButtons.add(new RowButton(row, button));
            rowY += ROW_HEIGHT;
        }
        refreshChecks();
    }

    private record RowButton(InspectionSnapshot.Row row, Button button) {}

    @Override
    protected void clearWidgets() {
        super.clearWidgets();
        rowButtons.clear();
    }

    private void refreshChecks() {
        for (var entry : rowButtons) {
            boolean checked = InspectionClient.checked(entry.row().id());
            entry.button().setMessage(Component.literal(checked ? "[✓] " : "[ ] ").append(InspectionClient.name(entry.row())));
            entry.button().active = checked || InspectionClient.count() < InspectionClient.MAX_SELECTED;
        }
    }

    private void turn(int delta) {
        page += delta;
        refreshRows();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.renderBackground(graphics, mouseX, mouseY, partial);
        graphics.fill(x, y, x + panelWidth, y + panelHeight, 0xFF9B614E);
        graphics.fill(x + 2, y + 2, x + panelWidth - 2, y + panelHeight - 2, 0xFF242632);
        graphics.drawCenteredString(font, title, width / 2, y + 12, 0xFFE6D8EA);
        if (matches.isEmpty()) {
            var message = Component.translatable(rows.isEmpty()
                    ? "screen.sablelife.inspection_empty" : "dashboard.sablelife.module_search_empty");
            var lines = font.split(message, panelWidth - PADDING * 2);
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawCenteredString(font, lines.get(i), width / 2, y + ROWS_TOP + 4 + i * font.lineHeight, 0xFFC8BDD1);
            }
        }
        var status = Component.translatable("screen.sablelife.inspection_status", page + 1, pageCount,
                InspectionClient.count(), InspectionClient.MAX_SELECTED);
        graphics.drawCenteredString(font, status, width / 2, y + panelHeight - 26, 0xFFC8BDD1);
    }

    @Override public boolean isPauseScreen() { return false; }
}
