package dev.sablelife.client;

import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.module.ModuleSearch;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class OverrideProtectionScreen extends Screen {
    private static final int PADDING = 12;
    private static final int ROW_TOP = 54;
    private static final int ROW_HEIGHT = 22;

    private final HeartSettingsScreen parent;
    private final List<Button> buttons = new ArrayList<>();
    private ListTag snapshotRows;
    private List<Row> rows = List.of(), matches = List.of();
    private EditBox search;
    private Button previous, next;
    private String query = "";
    private int x, y, panelWidth, panelHeight, capacity, page, pages, selected;

    private record Row(UUID id, int number, String name, String type, boolean selected) {
        Component label() {
            return name.isBlank() ? ModuleText.name(type).copy().append(" #" + number) : Component.literal(name);
        }
    }

    OverrideProtectionScreen(HeartSettingsScreen parent) {
        super(Component.translatable("core.sablelife.override_protection"));
        this.parent = parent;
    }

    @Override protected void init() {
        buttons.clear();
        panelWidth = Math.min(338, width - 20);
        capacity = Math.clamp((height - 112) / ROW_HEIGHT, 1, 8);
        panelHeight = 94 + capacity * ROW_HEIGHT;
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;

        var searchLabel = Component.translatable("dashboard.sablelife.module_search");
        search = addRenderableWidget(new EditBox(font, x + PADDING, y + 28, panelWidth - PADDING * 2, 18, searchLabel));
        search.setHint(searchLabel);
        search.setMaxLength(80);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            page = 0;
            refreshRows();
        });

        int footer = y + panelHeight - 29;
        previous = addRenderableWidget(LifeUiStyle.button(Component.literal("‹"), x + PADDING, footer, 28, 19, () -> turn(-1)));
        next = addRenderableWidget(LifeUiStyle.button(Component.literal("›"), x + panelWidth - PADDING - 28, footer, 28, 19, () -> turn(1)));
        addRenderableWidget(LifeUiStyle.button(Component.translatable("gui.done"), x + panelWidth - PADDING - 50,
                y + 7, 50, 16, this::onClose));
        syncRows();
        refreshRows();
    }

    private void syncRows() {
        var snapshot = parent.getMenu().snapshot();
        selected = snapshot.getInt(HeartSettingsMenu.OVERRIDE_PROTECTION_COUNT);
        if (!snapshot.contains(HeartSettingsMenu.OVERRIDE_PROTECTION_ROWS, Tag.TAG_LIST)) return;
        var data = snapshot.getList(HeartSettingsMenu.OVERRIDE_PROTECTION_ROWS, Tag.TAG_COMPOUND);
        if (data.equals(snapshotRows)) return;
        snapshotRows = data;
        var updated = new ArrayList<Row>(data.size());
        for (int i = 0; i < data.size(); i++) {
            var row = data.getCompound(i);
            if (row.hasUUID("Id")) updated.add(new Row(row.getUUID("Id"), row.getInt("Number"),
                    row.getString("Name"), row.getString("Type"), row.getBoolean("Selected")));
        }
        rows = List.copyOf(updated);
        refreshRows();
    }

    private void refreshRows() {
        for (var button : buttons) {
            if (getFocused() == button) setFocused(null);
            removeWidget(button);
        }
        buttons.clear();
        matches = query.isBlank() ? rows : rows.stream().filter(row -> ModuleSearch.matches(
                row.name(), row.type(), ModuleText.name(row.type()).getString(), row.number(), query)).toList();
        pages = Math.max(1, (matches.size() + capacity - 1) / capacity);
        page = Math.clamp(page, 0, pages - 1);
        previous.active = page > 0;
        next.active = page + 1 < pages;

        int top = y + ROW_TOP;
        for (int i = page * capacity; i < Math.min(matches.size(), (page + 1) * capacity); i++) {
            var row = matches.get(i);
            var title = Component.literal(row.selected() ? "[✓] " : "[ ] ").append(row.label());
            var button = addRenderableWidget(LifeUiStyle.button(title, x + PADDING, top,
                    panelWidth - PADDING * 2, 19, () -> parent.setOverrideProtection(row.id(), !row.selected())));
            LifeUiStyle.bookmark(button, ModuleCategory.of(row.type()).color);
            button.setTooltip(Tooltip.create(row.label()));
            buttons.add(button);
            top += ROW_HEIGHT;
        }
    }

    private void turn(int direction) {
        page += direction;
        refreshRows();
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        var snapshot = parent.getMenu().snapshot();
        if (!snapshot.getBoolean("OverrideEditable") || !snapshot.getBoolean(CoreOverrideSettings.ENABLED)) onClose();
        else syncRows();
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.renderBackground(graphics, mouseX, mouseY, partial);
        graphics.fill(x, y, x + panelWidth, y + panelHeight, 0xFF9B614E);
        graphics.fill(x + 2, y + 2, x + panelWidth - 2, y + panelHeight - 2, 0xFF242632);
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 80),
                x + PADDING, y + 11, 0xFFE6D8EA, false);
        if (snapshotRows != null && matches.isEmpty()) {
            var message = Component.translatable(rows.isEmpty() ? "core.sablelife.override_protection_empty"
                    : "dashboard.sablelife.module_search_empty");
            graphics.drawCenteredString(font, message, width / 2, y + ROW_TOP + 4, 0xFFC8BDD1);
        }
        var status = Component.translatable("core.sablelife.override_protection_count", page + 1, pages, selected);
        LifeUiStyle.drawPageNumber(graphics, font, status, previous, next, 0, 0);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { parent.closeOverrideProtection(); }
}
