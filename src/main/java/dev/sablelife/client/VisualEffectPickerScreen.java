package dev.sablelife.client;
import dev.sablelife.module.VirtualModule;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;

final class VisualEffectPickerScreen extends Screen {
    private static final int COLUMNS = 2;
    private static final int PADDING = 8;
    private int columnGap() { return selectParticles==null ? 6 : HeartSettingsScreen.BUTTON_GAP; }
    private static final int ROW_HEIGHT = 24;
    private static final int MAX_ROWS = 5;
    private static final int HEADER_HEIGHT = 36;
    private static final int PAGER_HEIGHT = 24;
    private static final int PAGER_BUTTON_HEIGHT = 18;
    private static final int BACK_WIDTH = 56;

    @FunctionalInterface
    interface Preview {
        void render(GuiGraphics g, net.minecraft.client.gui.Font font, int index, Component name,
                    int x, int y, int width, int height);
    }
    private Preview preview;
    private boolean hideSinglePager;

    static void orbBlast(Screen parent,Component title,VirtualModule module,List<Integer> allowed,
                         java.util.function.IntFunction<Component> label,IntConsumer apply) {
        // Preserve saved style IDs, including retired particles-only and implosion.
        var ids=List.of(1,2,4,5).stream().filter(allowed::contains).toList();
        if(ids.isEmpty())return;
        int selected=ids.indexOf((int)module.value("blastStyle"));
        var picker=new VisualEffectPickerScreen(parent,title,ids.stream().map(id->label.apply(id)).toList(),
                selected,index->{if(index!=selected)apply.accept(ids.get(index));});
        picker.hideSinglePager=true;
        picker.preview=new Preview() {
            private final VirtualModule sample=VirtualModule.load(module.save());
            private int last=-1;
            private long start;
            private OrbImpactPreview animation;

            @Override public void render(GuiGraphics g,net.minecraft.client.gui.Font font,int index,Component name,
                                         int x,int y,int w,int h) {
                long now=net.minecraft.Util.getMillis();
                if(index!=last) {
                    sample.edit("blastStyle",ids.get(index),"");
                    animation=new OrbImpactPreview(sample);
                    last=index;
                    start=now;
                }
                g.fill(x,y,x+w,y+h,0xff101320);
                g.enableScissor(x,y,x+w,y+h);
                try {
                    float time=((now-start)%(animation.cycleTicks()*50L))/50f;
                    animation.draw(g,time,false,x+w*.5f,y+h*.5f,Math.min(w,h)*.47f);
                    g.drawString(font,name,x+5,y+4,0xffe8def5,false);
                } finally { g.disableScissor(); }
            }
        };
        net.minecraft.client.Minecraft.getInstance().setScreen(picker);
    }
    private Runnable selectParticles;
    private Runnable sequenceEditor;
    private boolean sequenceActive;

    static void targetPriority(Screen parent, Component title, List<Component> choices, int current,
                               IntConsumer apply, boolean active, Runnable editor) {
        var picker = new VisualEffectPickerScreen(parent, title, choices, active ? -1 : current, apply);
        picker.sequenceEditor = editor;
        picker.sequenceActive = active;
        net.minecraft.client.Minecraft.getInstance().setScreen(picker);
    }
    private int particleTypes;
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
        this(parent, options, selected, choose, title, module, visibleIds(options, module));
    }

    private VisualEffectPickerScreen(Screen parent, List<String> options, int selected, IntConsumer choose,
                                     Component title, VirtualModule module, List<Integer> ids) {
        this(parent, ids.stream().map(options::get).toList(), ids.indexOf(selected),
                index -> choose.accept(ids.get(index)), title);
        if (module != null) {
            var effect = new EffectPreview(module);
            preview = (g,font,index,name,x,y,w,h) -> effect.render(g,font,ids.get(index),name,x,y,w,h);
        }
    }

    // Retire picker entries without renumbering saved patterns. Keep both barriers together.
    private static List<Integer> visibleIds(List<String> options, VirtualModule module) {
        if (module == null) return range(options.size());
        var ids = new java.util.ArrayList<>(range(options.size()));
        ids.removeIf(i -> i == dev.sablelife.module.ModuleFields.RETIRED_PATTERN || options.get(i).equals("visual_diamond"));
        // Keep distortion effects and expanding rings together without changing saved IDs.
        int radial = options.indexOf("shock_radial");
        if (radial >= 0) {
            for (String name : List.of("visual_echo", "visual_heat")) {
                int id = options.indexOf(name);
                if (ids.remove(Integer.valueOf(id))) ids.add(ids.indexOf(radial) + 1, id);
            }
        }
        int fracture = options.indexOf("visual_shield");
        if (fracture >= 0 && options.contains("visual_deployable_shield") && options.contains("visual_dome")) {
            ids.remove(Integer.valueOf(options.indexOf("visual_barrier")));
            var barriers = List.of(options.indexOf("visual_deployable_shield"), options.indexOf("visual_dome"));
            ids.removeAll(barriers);
            ids.addAll(ids.indexOf(fracture), barriers);
        }
        return List.copyOf(ids);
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

    VisualEffectPickerScreen(Screen parent, Component title, List<Component> options, int selected, IntConsumer choose, DeathPatternPreview preview, Runnable selectParticles) {
        this(parent,title,options,selected,choose);
        this.preview=preview;
        this.selectParticles=selectParticles;
        particleTypes=preview.types();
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
        int pager = (selectParticles!=null || hideSinglePager) && totalRows <= 6 && HEADER_HEIGHT + totalRows * ROW_HEIGHT + previewHeight + PADDING + 24 <= height ? 0 : PAGER_HEIGHT;
        int availableRows = (height - previewHeight - 24 - HEADER_HEIGHT - pager - PADDING) / ROW_HEIGHT;
        int rows = Math.min(totalRows, Math.clamp(availableRows, 1, preview==null ? MAX_ROWS : 6));
        int perPage = rows * COLUMNS;
        pages = (options.size() + perPage - 1) / perPage;
        page = page < 0 ? selected / perPage : Math.min(page, pages - 1);
        previewIndex=selected>=0 && selected/perPage==page ? selected : page*perPage;
        panelHeight = previewHeight + HEADER_HEIGHT + rows * ROW_HEIGHT + pager + PADDING;
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;

        addRenderableWidget(LifeUiStyle.button(Component.translatable("dashboard.sablelife.back"),
                x + panelWidth - PADDING - BACK_WIDTH, y + PADDING, BACK_WIDTH, 20, this::onClose));

        int gap = columnGap();
        int contentWidth = panelWidth - PADDING * 2;
        int cellWidth = (contentWidth - gap) / COLUMNS;
        if (selectParticles!=null) {
            int rightColumn=x+PADDING+cellWidth+gap;
            int backX=x+panelWidth-PADDING-BACK_WIDTH;
            addRenderableWidget(LifeUiStyle.button(Component.translatable("particles.sablelife.count",
                    particleTypes),rightColumn,y+PADDING,backX-gap-rightColumn,20,selectParticles));
        }
        for (int option = page * perPage; option < Math.min(options.size(), (page + 1) * perPage); option++) {
            int index = option;
            int cell = option - page * perPage;
            int column = cell % COLUMNS;
            int buttonX = x + PADDING + column * (cellWidth + gap);
            int buttonY = y + HEADER_HEIGHT + cell / COLUMNS * ROW_HEIGHT;
            int buttonWidth = column == 0 ? cellWidth : contentWidth - gap - cellWidth;
            Component name = options.get(option);
            var button = addRenderableWidget(LifeUiStyle.button(
                    option == selected ? Component.literal("✓ ").append(name) : name,
                    buttonX, buttonY, buttonWidth, 20, () -> select(index)));
            if (preview==null) button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(name));
            else cells.put(button,index);
            if (option == selected) LifeUiStyle.fill(button, 0xFF4D6355);
        }

        if (sequenceEditor != null) {
            int offset = pages > 1 ? 38 : 0;
            var label = Component.translatable("dashboard.sablelife.targetSequence");
            var button = addRenderableWidget(LifeUiStyle.button(sequenceActive ? Component.literal("✓ ").append(label) : label,
                    x + PADDING + offset, pagerY(), contentWidth - offset * 2, PAGER_BUTTON_HEIGHT, sequenceEditor));
            if (sequenceActive) LifeUiStyle.fill(button, 0xFF4D6355);
            if (pages == 1) return;
        }
        if (pager==0) return;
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
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), selectParticles==null ? panelWidth - BACK_WIDTH - PADDING * 3 : (panelWidth-PADDING*2-columnGap())/2), x + PADDING, y + PADDING + 6, 0xFFD9C4ED, false);
        if (preview!=null) {
            for (var cell:cells.entrySet()) {
                var b=cell.getKey();
                if (b.isMouseOver(mouseX,mouseY)) { previewIndex=cell.getValue(); break; }
                if (b.isFocused() && minecraft.getLastInputType().isKeyboard()) previewIndex=cell.getValue();
            }
            preview.render(graphics,font,previewIndex,options.get(previewIndex),x+PADDING,y+panelHeight-previewHeight,
                    panelWidth-2*PADDING,previewHeight-PADDING);
        }
        if (sequenceEditor == null && ((selectParticles==null && !hideSinglePager) || pages>1)) graphics.drawCenteredString(font, (page + 1) + " / " + pages,
                x + panelWidth / 2, pagerY() + (PAGER_BUTTON_HEIGHT - font.lineHeight) / 2, 0xFFD9C4ED);
    }
}
