package dev.sablelife.client;

import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.LightTimeline;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** The editor sends the latest complete gradient after a short editing pause. */
public final class LightTimelineScreen extends Screen {
    private static final int ROW_TOP = 44;
    private static final int ROW_SPACING = 22;
    private static final int INPUT_HEIGHT = 18;
    private static final int DEFAULT_FADE_TICKS = 20;
    private static final int SAVE_DELAY = 8;
    private static final int ACK_TIMEOUT = 60;
    private static final Pattern SECONDS = Pattern.compile("[0-9]{0,2}(\\.[0-9]{0,2})?");

    private final HeartDashboardScreen parent;
    private final HeartDashboardMenu menu;
    private final UUID moduleId;
    private String savedTimeline;
    private final List<DraftStop> stops;
    private final List<Row> rows = new ArrayList<>();
    private int left, top, panelWidth, panelHeight, page;
    private int dragged = -1, dropTarget = -1;
    private boolean updating;
    private boolean returning, editBlocked;
    private String pending;
    private int saveDelay = -1, waitTicks;
    private Component status = Component.empty();
    private Button previous, next, add, back;

    public LightTimelineScreen(HeartDashboardScreen parent, HeartDashboardMenu menu,
                               UUID moduleId, LightTimeline timeline) {
        super(tr("title"));
        this.parent = parent;
        this.menu = menu;
        this.moduleId = moduleId;
        savedTimeline = timeline.encode();
        stops = new ArrayList<>(timeline.stops().stream().map(DraftStop::new).toList());
    }

    private static Component tr(String key) {
        return Component.translatable("light_timeline.sablelife." + key);
    }

    @Override
    protected void init() {
        panelWidth = Math.min(440, width - 12);
        panelHeight = Math.min(326, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int innerWidth = panelWidth - 20;
        int rowWidth = innerWidth - 18 - 60;
        int timeWidth = Math.min(83, (rowWidth - 8) / 3);
        int colorWidth = rowWidth - timeWidth * 2 - 8;
        int x = left + 10;
        int firstVisible = page * rows.size();
        rows.clear();
        dragged = dropTarget = -1;
        int slots = Math.max(1, (panelHeight - 66 - ROW_TOP) / ROW_SPACING);
        page = Math.min(firstVisible, stops.size() - 1) / slots;
        for (int slot = 0; slot < slots; slot++) {
            final int index = slot;
            int y = top + ROW_TOP + slot * ROW_SPACING;
            int colorX = x + 18;
            int holdX = colorX + colorWidth + 4;
            int fadeX = holdX + timeWidth + 4;
            int controlsX = fadeX + timeWidth + 6;
            Button grip = addRenderableWidget(LifeUiStyle.dragHandleButton(x, y, 15, INPUT_HEIGHT));
            Button color = button(tr("color"), colorX, y, colorWidth, () -> pickColor(index));
            EditBox hold = timeBox(index, false, holdX, y, timeWidth);
            EditBox fade = timeBox(index, true, fadeX, y, timeWidth);
            Button up = addRenderableWidget(LifeUiStyle.verticalArrowButton(controlsX, y, 16, INPUT_HEIGHT, true,
                    () -> move(absolute(index), absolute(index) - 1)));
            Button down = addRenderableWidget(LifeUiStyle.verticalArrowButton(controlsX + 18, y, 16, INPUT_HEIGHT, false,
                    () -> move(absolute(index), absolute(index) + 1)));
            Button remove = button(Component.literal("×"), controlsX + 36, y, 16, () -> remove(absolute(index)));
            grip.setTooltip(Tooltip.create(tr("drag")));
            up.setTooltip(Tooltip.create(tr("up")));
            down.setTooltip(Tooltip.create(tr("down")));
            remove.setTooltip(Tooltip.create(tr("remove")));
            rows.add(new Row(grip, color, hold, fade, up, down, remove));
        }
        previous = button(Component.literal("‹"), x, top + panelHeight - 52, 27, () -> changePage(-1));
        next = button(Component.literal("›"), x + innerWidth - 27, top + panelHeight - 52, 27, () -> changePage(1));
        int footer = top + panelHeight - 28;
        int footerWidth = (innerWidth - 8) / 3;
        add = button(tr("add"), x, footer, footerWidth, this::add);
        back = button(Component.translatable("dashboard.sablelife.back"), x + innerWidth - footerWidth, footer,
                footerWidth, this::onClose);
        refresh();
    }

    private Button button(Component label, int x, int y, int width, Runnable handler) {
        return addRenderableWidget(LifeUiStyle.button(label, x, y, width, INPUT_HEIGHT, handler));
    }

    private EditBox timeBox(int row, boolean fade, int x, int y, int width) {
        String key = fade ? "fade" : "hold";
        var box = addRenderableWidget(new EditBox(font, x, y, width, INPUT_HEIGHT, tr(key)));
        box.setMaxLength(5);
        box.setFilter(value -> SECONDS.matcher(value).matches());
        box.setTooltip(Tooltip.create(tr(key + "_help").copy().append("\n0–" + LightTimeline.MAX_TIME_TICKS / 20)));
        box.setResponder(value -> {
            if (updating || absolute(row) >= stops.size()) return;
            var stop = stops.get(absolute(row));
            if (fade) stop.fade = value;
            else stop.hold = value;
            box.setTextColor(timeTicks(value) < 0 ? 0xFF7777 : 0xE0E0E0);
            queueSave();
        });
        return box;
    }

    private int absolute(int slot) {
        return page * rows.size() + slot;
    }

    private int pages() {
        return (stops.size() + rows.size() - 1) / rows.size();
    }

    private void refresh() {
        updating = true;
        boolean editable = canEdit();
        for (int slot = 0; slot < rows.size(); slot++) {
            var row = rows.get(slot);
            int index = absolute(slot);
            boolean exists = index < stops.size();
            for (var control : List.of(row.grip, row.color, row.hold, row.fade, row.up, row.down, row.remove)) {
                control.visible = exists;
                control.active = exists && editable;
            }
            if (!exists) continue;
            var stop = stops.get(index);
            row.color.setMessage(Component.literal(String.format(Locale.ROOT, "#%06X", stop.rgb)));
            LifeUiStyle.bookmark(row.color, 0xFF000000 | stop.rgb);
            row.hold.setValue(stop.hold);
            row.hold.setTextColor(timeTicks(stop.hold) < 0 ? 0xFF7777 : 0xE0E0E0);
            row.fade.setValue(stop.fade);
            row.fade.setTextColor(timeTicks(stop.fade) < 0 ? 0xFF7777 : 0xE0E0E0);
            row.hold.setEditable(editable);
            row.fade.setEditable(editable);
            row.up.active &= index > 0;
            row.down.active &= index + 1 < stops.size();
            row.remove.active &= stops.size() > LightTimeline.MIN_STOPS;
        }
        previous.active = editable && page > 0;
        next.active = editable && page + 1 < pages();
        back.active = !returning;
        add.active = editable && stops.size() < LightTimeline.MAX_STOPS;
        updating = false;
    }

    private void changePage(int delta) {
        showPage(Math.clamp(page + delta, 0, pages() - 1));
    }

    private void showPage(int target) {
        setFocused(null);
        page = target;
        refresh();
    }

    private void pickColor(int slot) {
        var stop = stops.get(absolute(slot));
        minecraft.setScreen(new ColorPickerScreen(this, tr("color"), stop.rgb, color -> {
            if (stop.rgb == color) return;
            stop.rgb = color;
            queueSave();
        }));
    }

    private void add() {
        if (stops.size() >= LightTimeline.MAX_STOPS) return;
        stops.add(new DraftStop(new LightTimeline.Stop(stops.getLast().rgb, 0, DEFAULT_FADE_TICKS)));
        queueSave();
        showPage(pages() - 1);
    }

    private void remove(int index) {
        if (stops.size() <= LightTimeline.MIN_STOPS) return;
        stops.remove(index);
        queueSave();
        showPage(Math.min(page, pages() - 1));
    }

    private void move(int from, int to) {
        if (to < 0 || to >= stops.size() || from == to) return;
        stops.add(to, stops.remove(from));
        queueSave();
        showPage(to / rows.size());
    }

    private static int timeTicks(String text) {
        try {
            double seconds = Double.parseDouble(text);
            return seconds >= 0 && seconds <= LightTimeline.MAX_TIME_TICKS / 20.0
                    ? (int) Math.round(seconds * 20) : -1;
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    private static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.2f", ticks / 20.0);
    }

    private boolean parentOpen() {
        return minecraft.player != null && minecraft.player.containerMenu == menu;
    }

    private CompoundTag settings(CompoundTag snapshot) {
        for (var tag : snapshot.getList("Modules", Tag.TAG_COMPOUND)) {
            var module = (CompoundTag) tag;
            if (module.hasUUID("Id") && module.getUUID("Id").equals(moduleId)
                    && module.getString("Type").equals(VirtualModule.LIGHT_SOURCE) && module.contains("Settings", Tag.TAG_COMPOUND)) {
                return module.getCompound("Settings");
            }
        }
        return null;
    }

    private boolean canEdit() {
        return !returning && !editBlocked;
    }

    private void queueSave() {
        saveDelay = SAVE_DELAY;
        status = Component.empty();
    }

    private void save(CompoundTag snapshot, CompoundTag current) {
        if (current == null || !snapshot.getBoolean("Editable") || current.getDouble("lightMode") != 2) {
            saveFailed("changed", true);
            return;
        }
        var candidate = new ArrayList<LightTimeline.Stop>(stops.size());
        for (int index = 0; index < stops.size(); index++) {
            var stop = stops.get(index);
            int hold = timeTicks(stop.hold), fade = timeTicks(stop.fade);
            if (hold < 0 || fade < 0) {
                if (returning) {
                    saveFailed("invalid_time", false);
                    showPage(index / rows.size());
                    var row = rows.get(index % rows.size());
                    setFocused(hold < 0 ? row.hold : row.fade);
                }
                return;
            }
            candidate.add(new LightTimeline.Stop(stop.rgb, hold, fade));
        }
        String encoded = new LightTimeline(candidate).encode();
        String observed = LightTimeline.decode(current.getString("lightTimeline")).encode();
        if (encoded.equals(observed)) {
            savedTimeline = observed;
            status = Component.empty();
            if (returning) minecraft.setScreen(parent);
        } else if (!observed.equals(savedTimeline)) {
            saveFailed("changed", true);
        } else {
            pending = encoded;
            waitTicks = ACK_TIMEOUT;
            PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, snapshot.getInt("Revision"),
                    moduleId, "edit", "lightTimeline", 0, encoded));
        }
    }

    private void saveFailed(String reason, boolean blocked) {
        waitTicks = 0;
        saveDelay = -1;
        returning = false;
        editBlocked = blocked;
        status = tr(reason);
        refresh();
    }

    @Override
    public void tick() {
        if (!parentOpen()) {
            minecraft.setScreen(null);
            return;
        }
        if (saveDelay > 0) saveDelay--;
        if (saveDelay != 0 && waitTicks == 0) return;
        var snapshot = menu.snapshot();
        var current = settings(snapshot);
        if (pending != null && current != null && pending.equals(current.getString("lightTimeline"))) {
            savedTimeline = pending;
            pending = null;
            waitTicks = 0;
            status = Component.empty();
            if (returning && saveDelay < 0) {
                minecraft.setScreen(parent);
                return;
            }
        }
        if (waitTicks > 0) {
            if (--waitTicks == 0) saveFailed("save_failed", false);
            return;
        }
        if (saveDelay != 0) return;
        saveDelay = -1;
        save(snapshot, current);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && canEdit()) for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).grip.isMouseOver(x, y)) {
                dragged = dropTarget = absolute(index);
                setFocused(null);
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || dragged < 0) return super.mouseDragged(x, y, button, dx, dy);
        int pointer = (int) Math.floor((y - top - ROW_TOP) / ROW_SPACING);
        dropTarget = x >= left && x < left + panelWidth && pointer >= 0 && pointer < rows.size()
                ? Math.min(absolute(pointer), stops.size() - 1) : -1;
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button != 0 || dragged < 0) return super.mouseReleased(x, y, button);
        move(dragged, dropTarget);
        dragged = dropTarget = -1;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!canEdit() || vertical == 0) return super.mouseScrolled(x, y, horizontal, vertical);
        for (var row : rows) for (var box : List.of(row.hold, row.fade)) {
            if (!box.isMouseOver(x, y)) continue;
            int ticks = Math.max(0, timeTicks(box.getValue())) + (int) Math.signum(vertical);
            box.setValue(seconds(Math.clamp(ticks, 0, LightTimeline.MAX_TIME_TICKS)));
            return true;
        }
        if (x < left || x >= left + panelWidth || y < top + ROW_TOP || y >= top + panelHeight - 52)
            return super.mouseScrolled(x, y, horizontal, vertical);
        changePage(-(int) Math.signum(vertical));
        return true;
    }

    private void center(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        float scale = Math.min(LifeUiStyle.scale(), width / (float) Math.max(1, font.width(text)));
        graphics.pose().pushPose();
        graphics.pose().translate(x + (width - font.width(text) * scale) / 2, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, color, false);
        graphics.pose().popPose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.renderBackground(graphics, mouseX, mouseY, partial);
        graphics.fill(left - 2, top - 2, left + panelWidth + 2, top + panelHeight + 2, 0xFF9B614E);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xFF242632);
        center(graphics, title, left + 10, top + 12, panelWidth - 20, 0xFFE6D8EA);
        var first = rows.getFirst();
        center(graphics, tr("color"), first.color.getX(), top + 29, first.color.getWidth(), 0xFFD9C4ED);
        center(graphics, tr("hold"), first.hold.getX(), top + 29, first.hold.getWidth(), 0xFFD9C4ED);
        center(graphics, tr("fade"), first.fade.getX(), top + 29, first.fade.getWidth(), 0xFFD9C4ED);
        if (dropTarget >= 0 && dropTarget != dragged) {
            int y = top + ROW_TOP + (dropTarget % rows.size()) * ROW_SPACING;
            int edge = dropTarget > dragged ? y + INPUT_HEIGHT + 1 : y - 2;
            graphics.fill(left + 10, edge, left + panelWidth - 10, edge + 2, 0xFFD9C4ED);
        }
        boolean saving = waitTicks > 0;
        center(graphics, saving ? tr("saving") : status, left + 10, top + panelHeight - 64,
                panelWidth - 20, saving ? 0xFFD9C4ED : 0xFFFF9999);
        LifeUiStyle.drawPageNumber(graphics, font, Component.literal((page + 1) + " / " + pages()),
                previous, next, 0, 0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (!parentOpen() || editBlocked) {
            minecraft.setScreen(parentOpen() ? parent : null);
        } else if (!returning) {
            returning = true;
            saveDelay = 0;
            dragged = dropTarget = -1;
            refresh();
        }
    }

    private record Row(Button grip, Button color, EditBox hold, EditBox fade, Button up, Button down, Button remove) {}

    private static final class DraftStop {
        private int rgb;
        private String hold;
        private String fade;

        private DraftStop(LightTimeline.Stop stop) {
            rgb = stop.rgb();
            hold = seconds(stop.holdTicks());
            fade = seconds(stop.fadeTicks());
        }
    }
}
