package dev.sablelife.client;

import dev.sablelife.heart.HeartWireless;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.TargetSequence;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import dev.sablelife.heart.CoreRelations;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Consumer;

final class TargetSequenceScreen extends Screen {
    private static final ModuleFields.Field PRIORITIES = ModuleFields.sensorPriorityField();
    private static final class Row {
        int priority;
        String seconds, channel, interval, upper;
        int lastTicks, lastChannel, randomTicks, maximum;
        Row(int priority, int ticks, int number, int randomTicks) {
            this.randomTicks = maximum = randomTicks;
            interval = upper = RandomInterval.seconds(randomTicks);
            lastTicks = ticks;
            lastChannel = number;
            channel = number == 0 ? "" : Integer.toString(number);
            this.priority = priority;
            seconds = RandomInterval.seconds(ticks);
        }
        int channelNumber() { return channel.isEmpty() ? 0 : Integer.parseInt(channel); }
        void change(boolean signal, String value) {
            if (signal) {
                channel = value;
                if (channelNumber() > 0 && channelNumber() <= HeartWireless.CHANNELS) lastChannel = channelNumber();
            } else {
                seconds = value;
                if (ticks() > 0 && ticks() <= TargetSequence.MAX_TICKS) lastTicks = ticks();
            }
        }
        int ticks() {
            return RandomInterval.ticks(seconds);
        }
    }

    private final Screen parent;
    private final Consumer<String> save;
    private final ArrayList<Row> rows = new ArrayList<>();
    private final String original;
    private static final int TOP = 53, STRIDE = 18;
    private static final int GAP = 4, ACTION = 16, VALUE = 56, BOUND = 48;
    private int mode, page, capacity, x, y, w, h;
    private int actionsX, minX, maxX, valueX;
    private boolean randomColumn;


    TargetSequenceScreen(Screen parent, VirtualModule sensor, Consumer<String> save) {
        super(tr("targetSequence"));
        this.parent = parent;
        this.save = save;
        var program = sensor.targetSequence();
        mode = program.mode();
        for (var step : program.steps()) {
            var row = new Row(step.priority(), step.ticks(), step.channel(), step.randomTicks());
            row.maximum = step.randomMax();
            row.upper = RandomInterval.seconds(row.maximum);
            rows.add(row);
        }
        if (rows.isEmpty()) {
            rows.add(new Row((int) sensor.value(ModuleFields.SENSOR_PRIORITY), 100, 1, CoreRelations.DEFAULT_RANDOM_TICKS));
            mode = TargetSequence.TIME;
        }
        original = encoded();
    }

    private static Component tr(String key) { return Component.translatable("dashboard.sablelife." + key); }
    private static Component label(int priority) { return tr("choice_" + PRIORITIES.choiceKey(priority)); }
    private Button button(Component label, int left, int top, int width, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(label, left, top, width, 16, action));
    }

    @Override protected void init() {
        randomColumn = mode != TargetSequence.OFF && rows.stream().anyMatch(r -> r.priority == CoreRelations.RANDOM_SORT);
        w = Math.min(randomColumn ? 460 : 354, width - 32);
        capacity = Math.clamp((height - TOP - 43) / STRIDE, 1, TargetSequence.MAX_STEPS);
        page = Math.clamp(page, 0, (rows.size() - 1) / capacity);
        h = TOP + 21 + Math.min(capacity, rows.size()) * STRIDE;
        x = (width - w) / 2;
        y = (height - h) / 2;
        actionsX = x + w - 3 * ACTION - 2 * GAP;
        maxX = actionsX - GAP - BOUND;
        minX = maxX - GAP - BOUND;
        valueX = (randomColumn ? minX : actionsX) - GAP - VALUE;
        int priorityWidth = (mode == TargetSequence.OFF ? actionsX : valueX) - GAP - x;
        button(tr("back"), actionsX, y, x+w-actionsX, this::onClose);
        var toggle = button(tr("priorityMode" + mode), x, y+20, priorityWidth, () -> cycle(1));
        LifeUiStyle.reverse(toggle, () -> cycle(-1));
        toggle.setTooltip(Tooltip.create(tr("priorityModeHelp")));

        for (int i = page*capacity; i < Math.min(rows.size(), (page+1)*capacity); i++) {
            int index = i;
            Row row = rows.get(i);
            int top = y+TOP+(i%capacity)*STRIDE;
            button(label(row.priority), x, top, priorityWidth, () ->
                    VisualEffectPickerScreen.choose(this, tr(ModuleFields.SENSOR_PRIORITY),
                            VisualEffectPickerScreen.range(PRIORITIES.choices().size()), row.priority, 1,
                            TargetSequenceScreen::label, value -> row.priority = value));
            if (mode != TargetSequence.OFF) {
                boolean signal = mode == TargetSequence.SIGNAL;
                input(valueX, top, VALUE, signal ? row.channel : row.seconds, signal, false, v -> row.change(signal, v));
                if (row.priority == CoreRelations.RANDOM_SORT) {
                    input(minX, top, BOUND, row.interval, false, true, v -> {
                        row.interval = v;
                        int ticks = RandomInterval.ticks(v);
                        if (ticks > 0) row.randomTicks = ticks;
                    });
                    input(maxX, top, BOUND, row.upper, false, true, v -> {
                        row.upper = v;
                        int ticks = RandomInterval.ticks(v);
                        if (ticks > 0) row.maximum = ticks;
                    });
                }
            }
            button(Component.literal("↑"), actionsX, top, ACTION, () -> move(index, -1)).active = index > 0;
            button(Component.literal("↓"), actionsX+ACTION+GAP, top, ACTION, () -> move(index, 1)).active = index+1 < rows.size();
            button(Component.literal("×"), actionsX+2*(ACTION+GAP), top, ACTION, () -> {
                rows.remove(index);
                rebuildWidgets();
            }).active = rows.size() > 1;
        }
        int bottom = y+h-16;
        int addWidth = Math.min(96, w-56);
        button(tr("priorityAdd"), x+(w-addWidth)/2, bottom, addWidth, () -> {
            rows.add(new Row(1,100, Math.max(1, rows.getLast().lastChannel), CoreRelations.DEFAULT_RANDOM_TICKS));
            page = (rows.size()-1)/capacity;
            rebuildWidgets();
        }).active = rows.size() < TargetSequence.MAX_STEPS;
        button(Component.literal("‹"), x, bottom, 24, () -> { page--; rebuildWidgets(); }).active = page > 0;
        button(Component.literal("›"), x+w-24, bottom, 24, () -> { page++; rebuildWidgets(); }).active = (page+1)*capacity < rows.size();
    }

    private void input(int left, int top, int width, String text, boolean signal, boolean random, Consumer<String> setter) {
        var box = addRenderableWidget(new EditBox(font,left,top,width,ACTION,tr(random ? "priorityInterval" : signal ? "priorityChannel" : "prioritySeconds")));
        box.setMaxLength(signal ? 5 : 6);
        box.setFilter(v -> v.matches(signal ? "[0-9]*" : "[0-9]*[.]?[0-9]{0,2}"));
        box.setValue(text);
        box.setTooltip(Tooltip.create(tr(random ? "property_help.targetRandomTicks" : signal ? "prioritySignalHelp" : "priorityTimeHelp")));
        box.setResponder(v -> {
            setter.accept(v);
            var row = rows.get(page*capacity+(top-y-TOP)/STRIDE);
            boolean valid = random ? RandomInterval.ticks(v) > 0 : signal ? row.channelNumber() > 0 && row.channelNumber() <= HeartWireless.CHANNELS
                    : row.ticks() > 0 && row.ticks() <= TargetSequence.MAX_TICKS;
            box.setTextColor(valid ? 0xE0E0E0 : 0xFF7777);
        });
    }

    private String encoded() {
        var steps = rows.stream().map(r -> new TargetSequence.Step(r.priority, r.lastTicks, r.lastChannel, Math.min(r.randomTicks,r.maximum), Math.max(r.randomTicks,r.maximum))).toList();
        return new TargetSequence(mode, steps.getFirst().channel(), steps).encode();
    }

    private void cycle(int direction) {
        mode = Math.floorMod(mode+direction,3);
        if (mode == TargetSequence.SIGNAL) {
            for (var row : rows) if (row.lastChannel == 0) row.change(true, "1");
        }
        rebuildWidgets();
    }
    private void move(int index, int delta) {
        Collections.swap(rows,index,index+delta);
        page = (index+delta)/capacity;
        rebuildWidgets();
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        for (var child : children()) if (child instanceof EditBox box && dy != 0 && box.isMouseOver(mx,my)) {
            int sign = dy > 0 ? 1 : -1;
            int index = page*capacity+(box.getY()-y-TOP)/STRIDE;
            if (randomColumn && box.getX() >= minX) {
                box.setValue(RandomInterval.seconds(Math.clamp((box.getX() == minX ? rows.get(index).randomTicks : rows.get(index).maximum)+sign,1,CoreRelations.MAX_RANDOM_TICKS)));
            } else if (mode == TargetSequence.SIGNAL) box.setValue(Integer.toString(Math.clamp(rows.get(index).channelNumber()+sign,1,HeartWireless.CHANNELS)));
            else {
                int ticks = Math.clamp(rows.get(index).ticks()+sign,1,TargetSequence.MAX_TICKS);
                box.setValue(RandomInterval.seconds(ticks));
            }
            return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x-10,y-10,x+w+10,y+h+10,0xFF9B614E);
        g.fill(x-8,y-8,x+w+8,y+h+8,0xFF242632);
        g.drawString(font,title,x,y+4,0xFFD9C4ED);
        g.drawString(font,tr(ModuleFields.SENSOR_PRIORITY),x,y+40,0xFFD9C4ED);
        if (randomColumn) g.drawCenteredString(font,tr("priorityInterval"),(minX+maxX+BOUND)/2,y+40,0xFFD9C4ED);
        if (mode == TargetSequence.TIME) g.drawCenteredString(font,tr("prioritySeconds"),valueX+VALUE/2,y+40,0xFFD9C4ED);
        if (mode == TargetSequence.SIGNAL) g.drawCenteredString(font,tr("priorityChannel"),valueX+VALUE/2,y+40,0xFFD9C4ED);
    }
    @Override public void onClose() {
        String next = encoded();
        if (!next.equals(original)) save.accept(next);
        minecraft.setScreen(parent);
    }
    @Override public boolean isPauseScreen() { return false; }
}
