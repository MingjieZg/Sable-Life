package dev.sablelife.client;

import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.heart.ManualFootProtection;
import dev.sablelife.module.ModuleNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class FootProtectionScreen extends Screen {
    private static final UUID NO_MODULE = new UUID(0, 0);
    private static final int PADDING = 10, ROW_TOP = 53, ROW_HEIGHT = 21;
    private final HeartSettingsScreen parent;
    private final HeartSettingsMenu menu;
    private final List<Button> rowButtons = new ArrayList<>();
    private List<Area> areas = List.of();
    private Button add, previous, next;
    private boolean editable;
    private int x, y, panelWidth, panelHeight, page, capacity;
    private int areaToReveal = -1;

    FootProtectionScreen(HeartSettingsScreen parent) {
        super(tr("title"));
        this.parent = parent;
        menu = parent.getMenu();
    }

    record Area(UUID id, String name, double sizeX, double sizeY, double sizeZ, boolean wholePart, boolean fullProtection) {
        Component label(int number) {
            return name.isEmpty() ? tr("entry", number) : Component.literal(name);
        }
    }

    static Component tr(String key, Object... args) { return Component.translatable("core.sablelife.footZones_" + key, args); }

    private static List<Area> areas(CompoundTag snapshot) {
        var tags = snapshot.getCompound("Crush").getList(ManualFootProtection.AREAS_TAG, Tag.TAG_COMPOUND);
        var result = new ArrayList<Area>(tags.size());
        for (int index = 0; index < tags.size(); index++) {
            var tag = tags.getCompound(index);
            if (tag.hasUUID("Id")) {
                boolean wholePart = tag.getBoolean("WholePart");
                result.add(new Area(tag.getUUID("Id"), tag.getString("Name"),
                        tag.getDouble("SizeX"), tag.getDouble("SizeY"), tag.getDouble("SizeZ"),
                        wholePart, wholePart && tag.getBoolean("FullProtection")));
            }
        }
        return List.copyOf(result);
    }

    boolean openArea(UUID id) {
        var entries = areas(menu.snapshot());
        for (int index = 0; index < entries.size(); index++) {
            var area = entries.get(index);
            if (area.id().equals(id)) {
                areaToReveal = index;
                Minecraft.getInstance().setScreen(new FootAreaEditor(this, area, index + 1));
                return true;
            }
        }
        return false;
    }

    HeartSettingsMenu menu() { return menu; }

    void revealArea(UUID id) {
        var entries = areas(menu.snapshot());
        for (int index = 0; index < entries.size(); index++) {
            if (entries.get(index).id().equals(id)) {
                areaToReveal = index;
                return;
            }
        }
    }

    Area area(UUID id, CompoundTag snapshot) {
        return areas(snapshot).stream().filter(area -> area.id().equals(id)).findFirst().orElse(null);
    }

    @Override protected void init() {
        rowButtons.clear();
        panelWidth = Math.min(320, width - 20);
        capacity = Math.clamp((height - 105) / ROW_HEIGHT, 1, ManualFootProtection.LIMIT);
        if (areaToReveal >= 0) {
            page = areaToReveal / capacity;
            areaToReveal = -1;
        }
        panelHeight = ROW_TOP + capacity * ROW_HEIGHT + 34;
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;
        var back = Component.translatable("dashboard.sablelife.back");
        addRenderableWidget(LifeUiStyle.button(back, x + panelWidth - PADDING - 68, y + 8, 68, 17, this::onClose));
        add = addRenderableWidget(LifeUiStyle.button(tr("add"), x + PADDING, y + 29,
                panelWidth - 2 * PADDING, 17, () -> send(ManualFootProtection.MARK, "")));
        add.setTooltip(Tooltip.create(tr("help")));
        int footer = y + panelHeight - 28;
        previous = addRenderableWidget(LifeUiStyle.button(Component.literal("‹"), x + PADDING, footer, 28, 17, () -> turn(-1)));
        next = addRenderableWidget(LifeUiStyle.button(Component.literal("›"), x + panelWidth - PADDING - 28,
                footer, 28, 17, () -> turn(1)));
        sync(true);
    }

    private void sync(boolean first) {
        var snapshot = menu.snapshot();
        var nextAreas = areas(snapshot);
        boolean canEdit = snapshot.getBoolean("LiveControls");
        if (first || !nextAreas.equals(areas) || canEdit != editable) {
            areas = nextAreas;
            editable = canEdit;
            rebuildRows();
        }
    }

    private void turn(int direction) {
        page += direction;
        rebuildRows();
    }

    private int pages() { return Math.max(1, (areas.size() + capacity - 1) / capacity); }

    private void rebuildRows() {
        for (var button : rowButtons) {
            if (getFocused() == button) setFocused(null);
            removeWidget(button);
        }
        rowButtons.clear();
        page = Math.clamp(page, 0, pages() - 1);
        previous.active = page > 0;
        next.active = page + 1 < pages();
        add.active = editable && areas.size() < ManualFootProtection.LIMIT;
        int buttonWidth = Math.min(75, (panelWidth - 2 * PADDING - 58) / 2);
        int left = x + PADDING, right = x + panelWidth - PADDING;
        int previewX = right - 2 * buttonWidth - 4;
        for (int index = page * capacity; index < Math.min(areas.size(), (page + 1) * capacity); index++) {
            var area = areas.get(index);
            String id = area.id().toString();
            int rowY = y + ROW_TOP + (index - page * capacity) * ROW_HEIGHT;
            var name = LifeUiStyle.button(area.label(index + 1), left, rowY, previewX - left - 4, 17,
                    () -> openArea(area.id()));
            name.setTooltip(Tooltip.create(area.label(index + 1).copy().append("\n").append(tr("edit_help"))));
            var preview = LifeUiStyle.button(Component.translatable("core.sablelife.preview"), previewX, rowY, buttonWidth, 17,
                    () -> send(ManualFootProtection.PREVIEW, id));
            var remove = LifeUiStyle.button(tr("remove"), right - buttonWidth, rowY, buttonWidth, 17,
                    () -> send(ManualFootProtection.REMOVE, id));
            remove.active = editable;
            rowButtons.add(addRenderableWidget(name));
            rowButtons.add(addRenderableWidget(preview));
            rowButtons.add(addRenderableWidget(remove));
        }
    }

    void send(String key, String text) {
        send(key, 0, text);
    }

    void send(String key, double value, String text) {
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, 0, NO_MODULE, "core", key, value, text));
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != menu) minecraft.setScreen(null);
        else sync(false);
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.renderBackground(graphics, mouseX, mouseY, partial);
        drawPanel(graphics, x, y, panelWidth, panelHeight);
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 98), x + PADDING, y + 13, 0xFFE6D8EA, false);
        if (areas.isEmpty()) graphics.drawCenteredString(font, tr("empty"), width / 2, y + ROW_TOP + 4, 0xFFC8BDD1);
        LifeUiStyle.drawPageNumber(graphics, font, Component.literal((page + 1) + " / " + pages()), previous, next, 0, 0);
    }

    static void drawPanel(GuiGraphics graphics, int x, int y, int panelWidth, int panelHeight) {
        graphics.fill(x, y, x + panelWidth, y + panelHeight, 0xFF9B614E);
        graphics.fill(x + 2, y + 2, x + panelWidth - 2, y + panelHeight - 2, 0xFF242632);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
