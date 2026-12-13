package dev.sablelife.client;

import dev.sablelife.heart.ManualFootProtection;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.StepParts;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** The dashboard stays open on the server. Row indices always refer to the displayed revision. */
final class StepPartsScreen extends Screen {
    private final HeartDashboardScreen parent;
    private final HeartDashboardMenu menu;
    private VirtualModule module;
    private UUID reveal;
    private int x, y, w, h, page, capacity, revision;
    private Button previous, next;
    private EditBox input;
    private int editing;

    StepPartsScreen(HeartDashboardScreen parent, VirtualModule module, UUID reveal) {
        super(tr("title"));
        this.parent = parent;
        this.module = module;
        this.reveal = reveal;
        menu = parent.getMenu();
        revision = menu.snapshot().getInt("Revision");
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("dashboard.sablelife.step_" + key, args);
    }

    private void send(String key, int index, String text) {
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, revision, module.id(),
                "step_parts", key, index, text));
    }

    private Button button(Component label, int left, int top, int width, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(label, left, top, width, 17, action));
    }

    @Override protected void init() {
        w = Math.min(390, width - 20);
        capacity = Math.clamp((height - 105) / 21, 1, StepParts.LIMIT);
        var entries = module.anchors();
        if (reveal != null) {
            for (int i = 0; i < entries.size(); i++) if (entries.get(i).bodyId().equals(reveal)) page = i / capacity;
            reveal = null;
        }
        page = Math.clamp(page, 0, Math.max(0, entries.size() - 1) / capacity);
        h = 87 + capacity * 21;
        x = (width - w) / 2;
        y = (height - h) / 2;
        int left = x + 10, right = x + w - 10;
        button(Component.translatable("dashboard.sablelife.back"), right - 68, y + 8, 68, this::onClose);
        int half = (w - 24) / 2;
        var add = button(tr("add"), left, y + 29, half, () -> send("mark", -1, ""));
        var copy = button(tr("import"), left + half + 4, y + 29, w - 24 - half, () -> send("import", -1, ""));
        copy.setTooltip(Tooltip.create(tr("import_help")));
        add.active = copy.active = entries.size() < StepParts.LIMIT;
        int footer = y + h - 28;
        previous = button(Component.literal("‹"), left, footer, 28, () -> { page--; rebuildWidgets(); });
        next = button(Component.literal("›"), right - 28, footer, 28, () -> { page++; rebuildWidgets(); });
        previous.active = page > 0;
        next.active = (page + 1) * capacity < entries.size();
        input = null;
        int bw = Math.min(68, (w - 115) / 3);
        for (int i = page * capacity; i < Math.min(entries.size(), (page + 1) * capacity); i++) {
            int row = i, top = y + 53 + (i % capacity) * 21;
            int nameWidth = w - 32 - 3 * bw;
            String name = module.stepName(entries.get(i).bodyId());
            var label = name.isBlank() ? tr("entry", i + 1) : Component.literal(name);
            var rename = button(label, left, top, nameWidth, () -> rename(row, name));
            rename.setTooltip(Tooltip.create(label.copy().append("\n").append(tr("rename"))));
            button(tr("remark"), right - 3 * bw - 8, top, bw, () -> send("mark", row, ""));
            button(Component.translatable("core.sablelife.preview"), right - 2 * bw - 4, top, bw, () -> send("preview", row, ""));
            button(Component.translatable("core.sablelife.footZones_remove"), right - bw, top, bw, () -> send("remove", row, ""));
        }
    }

    private void rename(int row, String name) {
        clearWidgets();
        editing = row;
        int left = x + 10, top = y + 33, width = w - 20;
        input = addRenderableWidget(new EditBox(font, left, top, width - 22, 17, tr("rename")));
        input.setMaxLength(ManualFootProtection.NAME_LIMIT);
        input.setValue(name);
        setFocused(input);
        button(Component.literal("✓"), left + width - 18, top, 18, () -> saveName(row));
        button(Component.translatable("dashboard.sablelife.back"), x + w - 78, y + 8, 68, this::onClose);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (input != null && (key == 257 || key == 335)) { saveName(editing); return true; }
        return super.keyPressed(key, scan, modifiers);
    }

    private void saveName(int row) {
        send("rename", row, input.getValue());
        rebuildWidgets();
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != menu) { minecraft.setScreen(null); return; }
        var data = menu.snapshot();
        if (!data.getBoolean("Editable")) { minecraft.setScreen(parent); return; }
        if (revision == data.getInt("Revision")) return;
        revision = data.getInt("Revision");
        for (var element : data.getList("Modules", 10)) {
            var tag = (net.minecraft.nbt.CompoundTag)element;
            if (!tag.hasUUID("Id") || !tag.getUUID("Id").equals(module.id())) continue;
            module = VirtualModule.load(tag);
            if (module.type().equals(VirtualModule.STEP_ASSIST) && module.value("stepScope") == 1) {
                rebuildWidgets();
                return;
            }
        }
        minecraft.setScreen(parent);
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.renderBackground(graphics, mouseX, mouseY, partial);
        FootProtectionScreen.drawPanel(graphics, x, y, w, h);
        graphics.drawString(font, font.plainSubstrByWidth((input == null ? title : tr("rename")).getString(), w-98),
                x + 10, y + 13, 0xFFE6D8EA, false);
        if (input != null) return;
        int size = module.anchors().size();
        if (size == 0) graphics.drawCenteredString(font, tr("empty"), width / 2, y + 57, 0xFFC8BDD1);
        LifeUiStyle.drawPageNumber(graphics, font, Component.literal((page + 1) + " / " + Math.max(1,(size+capacity-1)/capacity)),
                previous, next, 0, 0);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if (input != null) rebuildWidgets();
        else minecraft.setScreen(parent);
    }
}
