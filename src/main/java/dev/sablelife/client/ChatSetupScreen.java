package dev.sablelife.client;

import dev.sablelife.module.ChatAuthoring;
import dev.sablelife.module.ChatRules;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.VirtualModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** A child of the live dashboard. Server revisions protect edits, stable IDs protect references. */
final class ChatSetupScreen extends Screen {
    private final HeartDashboardScreen parent;
    private final HeartDashboardMenu menu;
    private final String field;
    private VirtualModule module;
    private CompoundTag snapshot;
    private CustomData decoded;
    private int revision, pending, left, top, inner, half, capacity, heightPanel;
    private final int[] pages = new int[2];
    private UUID sensor;
    private EditBox search;
    private String filter = "";
    private ChatRuleForm form;
    private Component status = Component.empty();
    private final List<RunnableLabel> labels = new ArrayList<>();
    private interface RunnableLabel { void draw(GuiGraphics g); }

    static Component tr(String key, Object... values) {
        return Component.translatable("chatedit.sablelife." + key, values);
    }
    static boolean handles(String key) {
        return key.equals("chatRules") || key.equals("chatPlayers") || key.equals("chatBinding");
    }
    private static String prefix(VirtualModule m, CompoundTag tag) {
        return ((int)m.value("chatCall") == 1 ? tag.getString("ChatName") : m.text("chatLabel")).strip();
    }
    private static boolean needsPrefix(VirtualModule m, CompoundTag tag) {
        return m.value("chatCall") != 0 && prefix(m,tag).isEmpty();
    }
    static Component label(String key, VirtualModule m, CompoundTag tag) {
        var rules = m.chatRules();
        return switch (key) {
            case "chatRules" -> tag.getBoolean("Editable") && needsPrefix(m,tag)
                    ? tr("needs_prefix") : tr("count", rules.rows().size(), ChatRules.LIMIT);
            case "chatPlayers" -> tr("count", rules.players().size(), ChatRules.PLAYER_LIMIT);
            default -> tr(rules.sensorId() == null ? "choose" : tag.getBoolean("ChatLinked") ? "linked" : "broken");
        };
    }
    ChatSetupScreen(HeartDashboardScreen parent, VirtualModule module, String field) {
        super(Component.translatable("dashboard.sablelife." + field));
        this.parent = parent;
        this.menu = parent.getMenu();
        this.module = module;
        this.field = field;
        decoded = menu.getSlot(0).getItem().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        snapshot = decoded.copyTag();
        revision = snapshot.getInt("Revision");
        if (field.equals("chatBinding") && snapshot.getBoolean("ChatLinked")) sensor = module.chatRules().sensorId();
    }
    private void send(String key, String text) {
        if (pending > 0) return;
        pending = 50;
        status = Component.empty();
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, revision, module.id(),
                ChatAuthoring.ACTION, key, 0, text));
    }
    Button button(Component label, int x, int y, int width, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(label, x, y, width, 18, action));
    }
    EditBox input(Component label, int x, int y, int width, int limit, String text) {
        var box = addRenderableWidget(new EditBox(font, x, y, width, 18, label));
        box.setMaxLength(limit);
        box.setValue(text);
        return box;
    }
    void caption(Component label, int x, int y, int width) {
        labels.add(g -> LifeUiStyle.drawButtonLabel(g, label, x, y, width, 18, 0xE8DEEE));
    }
    @Override protected void init() {
        inner = Math.min(442, width - 36);
        half = (inner - 6) / 2;
        capacity = Math.clamp((height - 118) / 22, 2, 12);
        heightPanel = form == null ? 103 + capacity * 22 : 222;
        left = (width - inner) / 2;
        top = (height - heightPanel) / 2;
        labels.clear();
        search = null;
        button(Component.translatable("dashboard.sablelife.back"), left + inner - 65, top + 9, 65, this::onClose);
        if (form != null) form.build(this, left, top, inner);
        else switch (field) {
            case "chatPlayers" -> players();
            case "chatBinding" -> binding();
            default -> rules();
        }
    }
    private void page(int column, int x, int w, int total, BiConsumer<Integer,Integer> row) {
        int count = Math.max(1, (total + capacity - 1) / capacity);
        int current = pages[column] = Math.clamp(pages[column], 0, count - 1);
        int footer = top + heightPanel - 27;
        var prev = button(Component.literal("‹"), x, footer, 23, () -> { pages[column]--; rebuildWidgets(); });
        var next = button(Component.literal("›"), x + w - 23, footer, 23, () -> { pages[column]++; rebuildWidgets(); });
        prev.active = current > 0;
        next.active = current + 1 < count;
        labels.add(g -> LifeUiStyle.drawPageNumber(g, font, Component.literal((current + 1) + " / " + count), prev, next, 0, 0));
        if (total == 0) caption(tr("empty"), x, top + 77, w);
        for (int i = current * capacity; i < Math.min(total, (current + 1) * capacity); i++)
            row.accept(i, top + 55 + i % capacity * 22);
    }
    private void edit(ChatRules.Row row) {
        form = new ChatRuleForm(row);
        status = Component.empty();
        rebuildWidgets();
    }
    void commit(String id, String data) {
        if (id.equals("add")) pages[0] = module.chatRules().rows().size() / capacity;
        send(id, data);
    }
    private void rules() {
        var rows = module.chatRules().rows();
        button(tr("add"), left, top + 32, half, () -> edit(null)).active = rows.size() < ChatRules.LIMIT;
        caption(tr(needsPrefix(module,snapshot) ? "needs_prefix" : "first"), left + half + 6, top + 32, half);
        page(0, left, inner, rows.size(), (i,y) -> {
            var row = rows.get(i);
            var id = row.id().toString();
            int right = left + inner;
            var name = row.name().isEmpty() ? row.keyword() : row.name();
            var label = Component.literal((i+1) + ". " + name + "  ·  ").append(row.channel() == 0 ? tr("event") : tr("channel_n", row.channel()));
            var edit = button(label, left, y, inner - 132, () -> edit(row));
            LifeUiStyle.bookmark(edit, row.enabled() ? 0xAE71DD : 0x625968);
            edit.setTooltip(Tooltip.create(tr("edit").copy().append("\n").append(example(row.keyword()))));
            button(tr("copy"), right - 128, y, 46, () -> send("copy",id)).active = rows.size() < ChatRules.LIMIT;
            button(Component.literal("↑"), right - 78, y, 22, () -> {
                pages[0] = (i - 1) / capacity;
                send("up",id);
            }).active = i > 0;
            button(Component.literal("↓"), right - 52, y, 22, () -> {
                pages[0] = (i + 1) / capacity;
                send("down",id);
            }).active = i + 1 < rows.size();
            button(Component.literal("×"), right - 26, y, 26, () -> send("remove",id)).setTooltip(Tooltip.create(tr("remove")));
        });
    }

    Component example(String keyword) {
        int mode = (int)module.value("chatCall");
        String name = prefix(module,snapshot);
        if (mode != 0 && name.isEmpty()) return tr("needs_prefix");
        if (keyword.isBlank()) return tr("needs_word");
        return tr("example", (mode == 0 ? "" : name + ", ") + keyword.strip());
    }
    private void players() {
        var roster = module.chatRules().players();
        int right = left + half + 6;
        search = input(tr("search"), left, top + 32, half - 49, 16, filter);
        search.setHint(tr("search"));
        search.setFilter(s -> s.isEmpty() || ChatRules.validName(s));
        var add = button(tr("add_name"), left + half - 45, top + 32, 45, this::addName);
        add.active = canAddName();
        add.setTooltip(Tooltip.create(tr("offline")));
        search.setResponder(s -> {
            filter = s;
            pages[0] = pages[1] = 0;
        });
        caption(tr("allowed", roster.size(), ChatRules.PLAYER_LIMIT), right, top + 32, half);
        var word = filter.toLowerCase(Locale.ROOT);
        var online = minecraft.getConnection().getOnlinePlayers().stream().map(info -> info.getProfile())
                .filter(p -> ChatRules.validName(p.getName()) && p.getName().toLowerCase(Locale.ROOT).contains(word))
                .sorted(java.util.Comparator.comparing(p -> p.getName(), String.CASE_INSENSITIVE_ORDER)).toList();
        page(0, left, half, online.size(), (i,y) -> {
            var p = online.get(i);
            var addOnline = button(Component.literal("+  " + p.getName()), left, y, half, () -> send("invite", p.getName()));
            addOnline.active = roster.size() < ChatRules.PLAYER_LIMIT && roster.stream().noneMatch(entry ->
                    entry.name().equalsIgnoreCase(p.getName()) || p.getId().equals(entry.id()));
        });
        var matches = roster.stream().filter(p -> p.name().toLowerCase(Locale.ROOT).contains(word)).toList();
        page(1, right, half, matches.size(), (i,y) -> {
            var player = matches.get(i);
            var entry = player.id() == null ? tr("pending", player.name()) : Component.literal(player.name());
            caption(entry, right, y, half - 26);
            button(Component.literal("×"), right + half - 22, y, 22, () -> send("drop", player.name()))
                    .setTooltip(Tooltip.create(tr("remove")));
        });
        displayedFilter = filter;
    }

    private String displayedFilter = "";
    private boolean canAddName() {
        var roster = module.chatRules().players();
        return roster.size() < ChatRules.PLAYER_LIMIT && ChatRules.validName(filter)
                && roster.stream().noneMatch(entry -> entry.name().equalsIgnoreCase(filter));
    }
    private void addName() {
        if (canAddName()) send("invite", filter);
    }

    private void binding() {
        int right = left + half + 6;
        caption(tr("source"), left, top + 32, half);
        caption(tr("rule"), right, top + 32, half - 53);
        button(tr("unbind"), right + half - 49, top + 32, 49, () -> send("unbind","")).active =
                module.chatRules().sensorId() != null;
        var modules = snapshot.getList("Modules", Tag.TAG_COMPOUND);
        var sources = new ArrayList<Integer>();
        for (int index = 0; index < modules.size(); index++)
            if (modules.getCompound(index).getString("Type").equals("chat_sensor")) sources.add(index);
        page(0, left, half, sources.size(), (i,y) -> {
            int index = sources.get(i);
            var source = modules.getCompound(index);
            var id = source.getUUID("Id");
            String name = source.getString("Name");
            var label = name.isEmpty() ? tr("sensor", index + 1) : Component.literal((index + 1) + ". " + name);
            var choice = button(label, left, y, half, () -> {
                if (pending > 0) return;
                sensor = id;
                pages[1] = 0;
                if (snapshot.hasUUID("ChatPicker") && id.equals(snapshot.getUUID("ChatPicker"))) rebuildWidgets();
                else send("pick", id.toString());
            });
            choice.active = !source.getString("Status").equals("server_disabled");
            if (id.equals(sensor)) LifeUiStyle.bookmark(choice, 0xAE71DD);
        });
        if (sensor == null) {
            caption(label(field,module,snapshot), right, top + 56, half);
            return;
        }
        if (!snapshot.hasUUID("ChatPicker") || !sensor.equals(snapshot.getUUID("ChatPicker"))) {
            if (!snapshot.getBoolean("ChatLinked") || !sensor.equals(module.chatRules().sensorId()))
                caption(tr("choose"), right, top + 56, half);
            else if (pending == 0) send("pick", sensor.toString());
            return;
        }
        var choices = snapshot.getList("ChatChoices", Tag.TAG_COMPOUND);
        page(1, right, half, choices.size(), (i,y) -> {
            var row = choices.getCompound(i);
            String name = row.getString("Name");
            if (name.isEmpty()) name = row.getString("Keyword");
            UUID rule = row.getUUID("Id");
            var choice = button(Component.literal((i + 1) + ". " + name), right, y, half,
                    () -> send("bind", sensor + "|" + rule));
            choice.setTooltip(Tooltip.create(Component.literal(row.getString("Keyword"))));
            if (sensor.equals(module.chatRules().sensorId()) && rule.equals(module.chatRules().ruleId()))
                LifeUiStyle.fill(choice, 0x28573F);
        });
    }
    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != menu) { minecraft.setScreen(null); return; }
        if (pending > 0 && --pending == 0) status = tr("retry");
        if (search != null && !filter.equals(displayedFilter)) {
            int cursor = search.getCursorPosition();
            rebuildWidgets();
            setFocused(search);
            search.setCursorPosition(cursor);
        }
        var data = menu.getSlot(0).getItem().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (data == decoded) return;
        decoded = data;
        var tag = data.copyTag();
        if (!tag.getBoolean("Editable")) { minecraft.setScreen(parent); return; }
        int current = tag.getInt("Revision");
        if (revision == current && java.util.Objects.equals(snapshot.get("ChatPicker"), tag.get("ChatPicker"))) return;
        snapshot = tag;
        revision = current;
        for (var element : snapshot.getList("Modules",Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)element;
            if (!module.id().equals(entry.getUUID("Id")) || entry.getString("Status").equals("server_disabled")) continue;
            module = VirtualModule.load(entry);
            if (!dev.sablelife.module.ChatControl.visible(module, field)) { minecraft.setScreen(parent); return; }
            if (form != null && pending == 0) status = tr("changed");
            pending = 0;
            form = null;
            rebuildWidgets();
            return;
        }
        minecraft.setScreen(parent);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 || key == 335) {
            if (search != null && search.isFocused()) { addName(); return true; }
            if (form != null) { form.save(); return true; }
        }
        return super.keyPressed(key, scan, mods);
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return form != null && form.scroll(x,y,dy) || super.mouseScrolled(x,y,dx,dy);
    }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        FootProtectionScreen.drawPanel(g, left-10, top, inner+20, heightPanel);
        Component heading = !status.getString().isEmpty() ? status : form == null ? title : tr("edit");
        LifeUiStyle.drawButtonLabel(g, heading, left, top + 9, inner - 70, 18, 0xE8DEEE);
        for (var label : labels) label.draw(g);
        if (form != null) form.draw(g);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if (form == null) minecraft.setScreen(parent);
        else { form = null; status = Component.empty(); rebuildWidgets(); }
    }
}
