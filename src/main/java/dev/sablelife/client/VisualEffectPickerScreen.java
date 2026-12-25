package dev.sablelife.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;

final class VisualEffectPickerScreen extends Screen {
    private static final int COLUMNS = 2;
    private static final int PADDING = 8;
    private static final int GAP = 6;
    private static final int ROW_HEIGHT = 24;
    private static final int MAX_ROWS = 5;
    private static final int HEADER_HEIGHT = 36;
    private static final int PAGER_HEIGHT = 24;
    private static final int PAGER_BUTTON_HEIGHT = 18;
    private static final int BACK_WIDTH = 56;

    private EffectPreview preview;
    private int previewHeight, previewIndex;
    private final java.util.Map<net.minecraft.client.gui.components.Button,Integer> cells=new java.util.LinkedHashMap<>();
    private final Screen parent;
    private final List<Component> options;
    private final int selected;
    private final IntConsumer choose;
    private int page = -1;
    private int pages;
    private int x, y, panelWidth, panelHeight;

    VisualEffectPickerScreen(Screen parent, List<String> options, int selected, IntConsumer choose) {
        this(parent,options,selected,choose,Component.translatable("dashboard.sablelife.visual_pattern_picker"));
    }

    VisualEffectPickerScreen(Screen parent, List<String> options, int selected, IntConsumer choose, Component title) {
        this(parent,title,options.stream().<Component>map(key -> Component.translatable("dashboard.sablelife.choice_" + key)).toList(),selected,choose);
    }

    VisualEffectPickerScreen(Screen parent,List<String> options,int selected,IntConsumer choose,Component title,
                             dev.sablelife.module.VirtualModule module) {
        this(parent,options,selected,choose,title);
        if (module!=null) preview=new EffectPreview(module);
    }

    /** Display indices are independent of saved IDs, including filtered or retired options. */
    static void choose(Screen parent, Component title, List<Integer> ids, int current, int direction,
                       java.util.function.IntFunction<Component> label, IntConsumer apply) {
        if (ids.isEmpty()) return;
        int index = ids.indexOf(current);
        if (ids.size() <= 3) {
            int next = index < 0 ? (direction < 0 ? ids.size()-1 : 0) : Math.floorMod(index+direction,ids.size());
            apply.accept(ids.get(next));
            return;
        }
        var values = List.copyOf(ids);
        var names = values.stream().map(id -> label.apply(id)).toList();
        net.minecraft.client.Minecraft.getInstance().setScreen(new VisualEffectPickerScreen(parent,title,names,index,
                selected -> { if (selected != index) apply.accept(values.get(selected)); }));
    }

    static List<Integer> range(int count) {
        return java.util.stream.IntStream.range(0,count).boxed().toList();
    }

    private VisualEffectPickerScreen(Screen parent, Component title, List<Component> options, int selected, IntConsumer choose) {
        super(title);
        this.parent = parent;
        this.options = List.copyOf(options);
        this.selected = selected;
        this.choose = choose;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(370, width - 24);
        int totalRows = (options.size() + COLUMNS - 1) / COLUMNS;
        cells.clear();
        previewHeight=preview==null ? 0 : Math.clamp(height/3,60,114);
        int availableRows = (height - previewHeight - 24 - HEADER_HEIGHT - PAGER_HEIGHT - PADDING) / ROW_HEIGHT;
        int rows = Math.min(totalRows, Math.clamp(availableRows, 1, preview==null ? MAX_ROWS : 6));
        int perPage = rows * COLUMNS;
        pages = (options.size() + perPage - 1) / perPage;
        page = page < 0 ? selected / perPage : Math.min(page, pages - 1);
        previewIndex=selected/perPage==page ? selected : page*perPage;
        panelHeight = previewHeight + HEADER_HEIGHT + rows * ROW_HEIGHT + PAGER_HEIGHT + PADDING;
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;

        addRenderableWidget(LifeUiStyle.button(Component.translatable("dashboard.sablelife.back"),
                x + panelWidth - PADDING - BACK_WIDTH, y + PADDING, BACK_WIDTH, 20, this::onClose));

        int contentWidth = panelWidth - PADDING * 2;
        int cellWidth = (contentWidth - GAP) / COLUMNS;
        for (int option = page * perPage; option < Math.min(options.size(), (page + 1) * perPage); option++) {
            int index = option;
            int cell = option - page * perPage;
            int column = cell % COLUMNS;
            int buttonX = x + PADDING + column * (cellWidth + GAP);
            int buttonY = y + HEADER_HEIGHT + cell / COLUMNS * ROW_HEIGHT;
            int buttonWidth = column == 0 ? cellWidth : contentWidth - GAP - cellWidth;
            Component name = options.get(option);
            var button = addRenderableWidget(LifeUiStyle.button(
                    option == selected ? Component.literal("✓ ").append(name) : name,
                    buttonX, buttonY, buttonWidth, 20, () -> select(index)));
            if (preview==null) button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(name));
            else cells.put(button,index);
            if (option == selected) LifeUiStyle.fill(button, 0xFF4D6355);
        }

        addRenderableWidget(LifeUiStyle.button(Component.literal("‹"),
                x + PADDING, pagerY(), 32, PAGER_BUTTON_HEIGHT, () -> changePage(-1))).active = page > 0;
        addRenderableWidget(LifeUiStyle.button(Component.literal("›"),
                x + panelWidth - PADDING - 32, pagerY(), 32, PAGER_BUTTON_HEIGHT, () -> changePage(1)))
                .active = page + 1 < pages;
    }

    private int pagerY() {
        return y + panelHeight - previewHeight - PADDING - PAGER_BUTTON_HEIGHT;
    }

    private void changePage(int direction) {
        page += direction;
        rebuildWidgets();
    }

    private void select(int index) {
        choose.accept(index);
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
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
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - BACK_WIDTH - PADDING * 3), x + PADDING, y + PADDING + 6, 0xFFD9C4ED, false);
        if (preview!=null) {
            for (var cell:cells.entrySet()) {
                var b=cell.getKey();
                if (b.isMouseOver(mouseX,mouseY)) { previewIndex=cell.getValue(); break; }
                if (b.isFocused() && minecraft.getLastInputType().isKeyboard()) previewIndex=cell.getValue();
            }
            preview.render(graphics,font,previewIndex,options.get(previewIndex),x+PADDING,y+panelHeight-previewHeight,
                    panelWidth-2*PADDING,previewHeight-PADDING);
        }
        graphics.drawCenteredString(font, (page + 1) + " / " + pages,
                x + panelWidth / 2, pagerY() + (PAGER_BUTTON_HEIGHT - font.lineHeight) / 2, 0xFFD9C4ED);
    }
}
