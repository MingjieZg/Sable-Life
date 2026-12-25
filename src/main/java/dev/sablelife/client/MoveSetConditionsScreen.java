package dev.sablelife.client;

import dev.sablelife.api.moveset.MoveSetConditionRegistry;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModuleMoveSet;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.MoveRules;
import dev.sablelife.module.MoveSet;
import dev.sablelife.module.SightMemory;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Conditions for one move. The dashboard menu remains open while editing or paging. */
final class MoveSetConditionsScreen extends AbstractContainerScreen<HeartDashboardMenu> {
    private static final int PADDING = 10, COLUMN_GAP = 12, ROW_START = 34;
    private static final int INPUT_OFFSET = 12, INPUT_HEIGHT = 15, ROW_HEIGHT = INPUT_OFFSET + INPUT_HEIGHT + 1;
    private static final String DAMAGE = "dispatchDamage", DAMAGE_THRESHOLD = "dispatchDamageThreshold";
    private static final String DAMAGE_SCOPE = "dispatchDamageScope", MOTION = "dispatchMotion";
    private static final String MOTION_THRESHOLD = "dispatchMotionThreshold", RESULT = "dispatchResult";
    private static final Set<String> INTEGERS = Set.of("dispatchSignalChannel", "dispatchStageLimit");
    private static final Set<String> CONDITION_CHOICES = Set.of("dispatchSignalMode", RESULT, DAMAGE_SCOPE, MOTION);
    private static final String ADDON_ROW = "addon:";

    private record Columns(List<String> left, List<String> right) {}

    private static final List<Columns> GROUPS = List.of(
            new Columns(List.of("dispatchTargetGate", "target", "dispatchNear", "dispatchFar", "dispatchCone", "dispatchFront"),
                    List.of("lineOfSight", SightMemory.FIELD, "inheritMoveTarget", "phaseUpper", "phaseLower", "dispatchStageLimit")),
            new Columns(List.of("dispatchSignalChannel", "dispatchSignalMode", RESULT),
                    List.of(MOTION, MOTION_THRESHOLD, "ground_tools")),
            new Columns(List.of(DAMAGE, DAMAGE_THRESHOLD, "dispatchDamageWindow", DAMAGE_SCOPE, "damage_tools"),
                    List.of("dispatchObstacle", "dispatchObstacleDistance", "dispatchObstacleWidth", "dispatchObstacleHeight", "obstacle_tools")));

    private record RuleRow(ModuleFields.Field field, int x, int y, int width, EditBox input, Button apply, Button choice) {}
    private record MarkRow(String kind, int x, int y, int width, Button mark, Button preview, Button clear) {}
    private record AddonRow(ResourceLocation id, Component label, int x, int y, int width, Button toggle) {}

    private final MoveSetScreen parent;
    private final UUID tableId, moveId;
    private final Map<String, String> drafts = new HashMap<>();
    private final List<RuleRow> ruleRows = new ArrayList<>();
    private final List<MarkRow> markRows = new ArrayList<>();
    private final List<AddonRow> addonRows = new ArrayList<>();
    private Set<ResourceLocation> availableAddons = Set.of();
    private List<Columns> pages = List.of();
    private CompoundTag snapshot = new CompoundTag(), runtime = new CompoundTag();
    private VirtualModule table;
    private MoveSet.Move move;
    private int moveIndex = -1, page;
    private String initialRow = "";
    private boolean refreshing;
    private Button previous, next;

    MoveSetConditionsScreen(MoveSetScreen parent, HeartDashboardMenu menu, Inventory inventory, UUID tableId, UUID moveId) {
        super(menu, inventory, Component.translatable("moveset.sablelife.conditions_open"));
        this.parent = parent;
        this.tableId = tableId;
        this.moveId = moveId;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("moveset.sablelife." + key, args);
    }

    private Button button(Component name, int x, int y, int width, int height, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(name, leftPos + x, topPos + y, width, height, action));
    }

    void showRowOnOpen(String row) {
        initialRow = row;
    }

    @Override protected void init() {
        imageWidth = Math.min(540, width - 12);
        imageHeight = Math.min(330, height - 12);
        super.init();
        ruleRows.clear();
        markRows.clear();
        addonRows.clear();
        sync();
        button(tr("back"), imageWidth - PADDING - 55, 7, 55, 18, this::onClose);

        int footer = imageHeight - 24;
        int rowsPerColumn = Math.max(1, (footer - ROW_START - 2) / ROW_HEIGHT);
        var available = new ArrayList<Columns>();
        for (var group : GROUPS) {
            int size = Math.max(group.left.size(), group.right.size());
            for (int start = 0; start < size; start += rowsPerColumn) {
                available.add(new Columns(slice(group.left, start, rowsPerColumn), slice(group.right, start, rowsPerColumn)));
            }
        }
        var addons = new TreeSet<>(availableAddons);
        if (move != null) addons.addAll(move.config().addonConditions());
        var addonKeys = addons.stream().map(id -> ADDON_ROW + id).toList();
        for (int start = 0; start < addonKeys.size(); start += 2 * rowsPerColumn) {
            int split = start + (Math.min(2 * rowsPerColumn, addonKeys.size() - start) + 1) / 2;
            available.add(new Columns(addonKeys.subList(start, split), slice(addonKeys, split, rowsPerColumn)));
        }
        pages = List.copyOf(available);
        if (!initialRow.isEmpty()) {
            for (int index = 0; index < pages.size(); index++) {
                var columns = pages.get(index);
                if (columns.left.contains(initialRow) || columns.right.contains(initialRow)) {
                    page = index;
                    break;
                }
            }
            initialRow = "";
        }
        page = Math.clamp(page, 0, pages.size() - 1);
        previous = button(Component.literal("‹"), PADDING, footer, 25, 18, () -> turn(-1));
        next = button(Component.literal("›"), imageWidth - PADDING - 25, footer, 25, 18, () -> turn(1));
        previous.active = page > 0;
        next.active = page + 1 < pages.size();

        int columnWidth = (imageWidth - 2 * PADDING - COLUMN_GAP) / 2;
        var columns = pages.get(page);
        initColumn(columns.left, PADDING, columnWidth);
        initColumn(columns.right, PADDING + columnWidth + COLUMN_GAP, imageWidth - 2 * PADDING - columnWidth - COLUMN_GAP);
        sync();
    }

    private static List<String> slice(List<String> list, int first, int count) {
        return first >= list.size() ? List.of() : list.subList(first, Math.min(list.size(), first + count));
    }

    private void turn(int direction) {
        page = Math.clamp(page + direction, 0, pages.size() - 1);
        rebuildWidgets();
    }

    private void initColumn(List<String> keys, int x, int width) {
        for (int index = 0; index < keys.size(); index++) {
            String key = keys.get(index);
            int y = ROW_START + index * ROW_HEIGHT;
            if (key.startsWith(ADDON_ROW)) {
                var id = ResourceLocation.parse(key.substring(ADDON_ROW.length()));
                var definition = MoveSetConditionRegistry.find(id);
                var label = definition != null && I18n.exists(definition.titleKey())
                        ? Component.translatable(definition.titleKey()) : Component.literal(id.toString());
                var toggle = button(Component.empty(), x, y + INPUT_OFFSET, width, INPUT_HEIGHT, () -> toggleAddon(id));
                addonRows.add(new AddonRow(id, label, x, y, width, toggle));
                continue;
            }
            if (key.endsWith("_tools")) {
                initMarkRow(key.substring(0, key.length() - 6), x, y, width);
                continue;
            }
            var field = ModuleFields.moveRules().stream().filter(value -> value.key().equals(key)).findFirst().orElse(null);
            if (field == null) continue;
            if (field.choice()) {
                var choice = button(Component.empty(), x, y + INPUT_OFFSET, width, INPUT_HEIGHT, () -> cycle(field, 1));
                LifeUiStyle.reverse(choice, () -> cycle(field, -1));
                ruleRows.add(new RuleRow(field, x, y, width, null, null, choice));
                continue;
            }
            var input = addRenderableWidget(new EditBox(font, leftPos + x, topPos + y + INPUT_OFFSET,
                    width - 24, INPUT_HEIGHT, tr("rule_label_" + key)));
            input.setMaxLength(10);
            input.setFilter(text -> text.matches(INTEGERS.contains(key) ? "[0-9]{0,5}" : "[0-9]{0,7}(\\.[0-9]{0,2})?"));
            input.setResponder(text -> {
                if (!refreshing) {
                    drafts.put(key, text);
                    input.setTextColor(0xFFFFFF);
                }
            });
            var apply = button(Component.literal("✓"), x + width - 20, y + INPUT_OFFSET, 20, INPUT_HEIGHT, () -> apply(field, input));
            ruleRows.add(new RuleRow(field, x, y, width, input, apply, null));
        }
    }

    private void initMarkRow(String kind, int x, int y, int width) {
        int fit = (width - 8) / 3;
        int controls = y + INPUT_OFFSET;
        var mark = button(Component.empty(), x, controls, fit, INPUT_HEIGHT, () -> send(kind + "_mark", 0));
        var preview = button(tr("obstacle_preview"), x + fit + 4, controls, fit, INPUT_HEIGHT, () -> send(kind + "_preview", 0));
        var clear = button(tr("obstacle_clear"), x + 2 * (fit + 4), controls, width - 2 * (fit + 4), INPUT_HEIGHT,
                () -> send(kind + "_clear", 0));
        mark.setTooltip(Tooltip.create(tr(kind + "_mark_help")));
        preview.setTooltip(Tooltip.create(tr(kind + "_preview_help")));
        clear.setTooltip(Tooltip.create(tr(kind + "_clear_help")));
        markRows.add(new MarkRow(kind, x, y, width, mark, preview, clear));
    }

    @Override protected void containerTick() {
        super.containerTick();
        sync();
    }

    private void sync() {
        snapshot = menu.snapshot();
        var advertised = snapshot.getList("MoveConditionIds", Tag.TAG_STRING);
        if (advertised.isEmpty()) {
            availableAddons = Set.of();
        } else {
            var ids = new java.util.HashSet<ResourceLocation>();
            for (var entry : advertised) {
                var id = ResourceLocation.tryParse(entry.getAsString());
                if (id != null) ids.add(id);
            }
            availableAddons = ids;
        }
        table = null;
        move = null;
        moveIndex = -1;
        var entries = snapshot.getList("Modules", 10);
        for (int i = 0; i < entries.size(); i++) {
            var tag = entries.getCompound(i);
            if (!tag.hasUUID("Id") || !tag.getUUID("Id").equals(tableId)) continue;
            table = VirtualModule.load(tag);
            runtime = tag.getCompound("MoveSetRuntime");
            var moves = table.moveSet().moves();
            for (int index = 0; index < moves.size(); index++) {
                var candidate = moves.get(index);
                if (!candidate.config().id().equals(moveId)) continue;
                move = candidate;
                moveIndex = index;
                break;
            }
            break;
        }
        refreshing = true;
        for (var row : ruleRows) syncRule(row);
        refreshing = false;
        for (var row : markRows) syncMark(row);
        for (var row : addonRows) syncAddon(row);
    }

    private void syncAddon(AddonRow row) {
        boolean enabled = move != null && move.config().addonConditionEnabled(row.id);
        boolean available = availableAddons.contains(row.id);
        row.toggle.active = canEdit(MoveRules.ADDON_CONDITION) && (enabled || available && move.config().canEnableAddonCondition());
        row.toggle.setMessage(Component.translatable("dashboard.sablelife.choice_" + (enabled ? "on" : "off")));
        var definition = MoveSetConditionRegistry.find(row.id);
        Component help = !available ? tr("addon_condition_missing")
                : !enabled && move != null && !move.config().canEnableAddonCondition() ? tr("addon_condition_limit")
                : definition != null && I18n.exists(definition.helpKey()) ? Component.translatable(definition.helpKey())
                : row.label;
        row.toggle.setTooltip(Tooltip.create(help));
        if (!row.toggle.active && getFocused() == row.toggle) setFocused(null);
    }

    private void toggleAddon(ResourceLocation id) {
        if (moveIndex < 0 || !canEdit(MoveRules.ADDON_CONDITION)) return;
        boolean enabled = move.config().addonConditionEnabled(id);
        if (!enabled && (!availableAddons.contains(id) || !move.config().canEnableAddonCondition())) return;
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, snapshot.getInt("Revision"),
                tableId, "move_set", MoveRules.ADDON_CONDITION, enabled ? 0 : 1, moveIndex + "|" + id));
    }

    private void syncRule(RuleRow row) {
        var field = row.field;
        String key = field.key();
        boolean editable = canEdit(key);
        double value = move == null ? field.initial() : move.config().value(key);
        var help = Tooltip.create(tr("rule_help_" + key));
        if (row.choice != null) {
            row.choice.active = editable;
            row.choice.setMessage(choiceLabel(field,(int)value));
            row.choice.setTooltip(help);
        } else {
            row.input.active = editable;
            row.input.setEditable(editable);
            row.apply.active = editable;
            row.input.setTooltip(help);
            var saved = format(field, value / field.scale());
            var shown = editable ? drafts.getOrDefault(key, saved) : saved;
            if (!row.input.getValue().equals(shown)) row.input.setValue(shown);
            if (!editable) row.input.setTextColor(0xFFFFFF);
        }
        if (!editable && (getFocused() == row.input || getFocused() == row.choice || getFocused() == row.apply)) setFocused(null);
    }

    private void syncMark(MarkRow row) {
        boolean marked = move != null && switch (row.kind) {
            case "damage" -> move.config().damageMark() != null;
            case "ground" -> move.config().groundMark() != null;
            default -> move.config().obstacleMark() != null;
        };
        boolean enabled = move != null && switch (row.kind) {
            case "damage" -> move.config().damageEnabled() && move.config().value(DAMAGE_SCOPE) == 1;
            case "ground" -> move.config().value(MOTION) >= 6;
            default -> move.config().obstacleEnabled();
        };
        String prefix = row.kind.equals("obstacle") ? "obstacle_" : "block_";
        row.mark.setMessage(tr(prefix + (marked ? "remark" : "mark")));
        row.mark.active = enabled && canEdit(row.kind + "_mark");
        row.preview.active = enabled && marked && canEdit(row.kind + "_preview");
        row.clear.active = marked && canEdit(row.kind + "_clear");
    }

    private boolean locked(String key) {
        return move == null || ModuleMoveSet.ruleLocked(table, move, key, snapshot.getBoolean("ControlCore"))
                || key.equals(SightMemory.FIELD) && (move.config().value("lineOfSight") == 0 || table.value("facingSource") != 0);
    }

    private boolean canEdit(String key) { return snapshot.getBoolean("Editable") && !locked(key); }

    private void cycle(ModuleFields.Field field, int direction) {
        if (!canEdit(field.key())) return;
        VisualEffectPickerScreen.choose(this,tr("rule_label_"+field.key()),VisualEffectPickerScreen.range(field.choices().size()),
                (int)move.config().value(field.key()),direction,id -> choiceLabel(field,id),id -> send(field.key(),id));
    }

    private Component choiceLabel(ModuleFields.Field field,int value) {
        String key=field.key(), choice=field.choiceKey(value);
        if (choice.equals("move_auto") && !locked(key))
            choice = move.config().requiresTarget(snapshot.getBoolean("ControlCore")) ? "move_auto_require" : "move_auto_ignore";
        return CONDITION_CHOICES.contains(key) && (!choice.equals("off") || key.equals(RESULT))
                ? tr("choice_" + key + "_" + choice) : Component.translatable("dashboard.sablelife.choice_" + choice);
    }

    private void send(String key, double value) {
        if (moveIndex < 0 || !canEdit(key)) return;
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, snapshot.getInt("Revision"),
                tableId, "move_set", key, value, Integer.toString(moveIndex)));
    }

    private void apply(ModuleFields.Field field, EditBox input) {
        if (!input.active) return;
        try {
            double value = Double.parseDouble(input.getValue()) * field.scale();
            if (!Double.isFinite(value) || value < field.min() || value > field.max()) throw new NumberFormatException();
            send(field.key(), value);
            drafts.remove(field.key());
            setFocused(null);
        } catch (NumberFormatException invalid) {
            input.setTextColor(0xFF7777);
        }
    }

    private static String format(ModuleFields.Field field, double value) {
        return String.format(Locale.ROOT, INTEGERS.contains(field.key()) ? "%.0f" : "%.2f", value);
    }

    private Component label(ModuleFields.Field field) {
        String key = field.key();
        if (field.choice()) return tr("rule_label_" + key);
        // Angular speed has a different unit from translation, but uses the same saved field.
        if (key.equals(MOTION_THRESHOLD) && move != null
                && ModuleFields.moveRules().stream().filter(option -> option.key().equals(MOTION)).findFirst()
                .map(option -> option.choices().indexOf("turning") == (int) move.config().value(MOTION)).orElse(false))
            key = "motion_angle";
        var limit = java.math.BigDecimal.valueOf(field.max() / field.scale()).stripTrailingZeros().toPlainString();
        return tr("rule_limit", tr("rule_label_" + key), limit);
    }

    private Component damageProgress() {
        if (move == null || move.config().value(DAMAGE) != 1 || ModuleMoveSet.ignoresConditions(table)
                || snapshot.getBoolean("ControlCore")) return null;
        var rows = runtime.getList("Rows", 10);
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.getCompound(index);
            if (!row.hasUUID("Id") || !row.getUUID("Id").equals(moveId) || !row.contains("DamageProgress")) continue;
            return tr(row.getBoolean("DamageReady") ? "damage_progress_ready" : "damage_progress",
                    String.format(Locale.ROOT, "%.2f", row.getDouble("DamageProgress")),
                    String.format(Locale.ROOT, "%.2f", move.config().value(DAMAGE_THRESHOLD)));
        }
        return null;
    }

    private void text(GuiGraphics graphics, Component message, int x, int y, int width, int height, int color) {
        float scale = Math.min(.85f, width / (float) Math.max(1, font.width(message)));
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos + x, topPos + y + (height - font.lineHeight * scale) / 2, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, message, 0, 0, color, false);
        graphics.pose().popPose();
    }

    @Override protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        FootProtectionScreen.drawPanel(graphics, leftPos, topPos, imageWidth, imageHeight);
        var moveName = move == null || move.config().name().isBlank() ? tr("move_number", Math.max(1, moveIndex + 1))
                : Component.literal(move.config().name());
        text(graphics, tr("conditions_title", moveName), PADDING, 7, imageWidth - 2 * PADDING - 65, 18, 0xE6D8EA);
        int center = leftPos + imageWidth / 2;
        graphics.fill(center - 1, topPos + 31, center + 1, topPos + imageHeight - 30, 0xFF9A79B6);
        for (var row : ruleRows) {
            String key = row.field.key();
            var message = label(row.field);
            var progress = key.equals(DAMAGE) ? damageProgress() : null;
            if (progress != null) message = message.copy().append("  ·  ").append(progress);
            text(graphics, message, row.x, row.y, row.width, INPUT_OFFSET, locked(key) ? 0x908994 : 0xE6D8EA);
        }
        for (var row : markRows) text(graphics, tr(row.kind + "_tools"), row.x, row.y, row.width, INPUT_OFFSET,
                row.mark.active || row.clear.active ? 0xE6D8EA : 0x908994);
        for (var row : addonRows) text(graphics, row.label, row.x, row.y, row.width, INPUT_OFFSET,
                row.toggle.active ? 0xE6D8EA : 0x908994);
        LifeUiStyle.drawPageNumber(graphics, font, Component.literal((page + 1) + " / " + pages.size()), previous, next, 0, 0);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if ((key == 257 || key == 335) && getFocused() instanceof EditBox input && input.active) {
            for (var row : ruleRows) {
                if (row.input == input) {
                    apply(row.field, input);
                    return true;
                }
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0) for (var row : ruleRows) {
            var input = row.input;
            if (input == null || !input.active || !input.isMouseOver(x, y)) continue;
            var field = row.field;
            try {
                double step = INTEGERS.contains(field.key()) || field.key().startsWith("dispatchObstacle") ? 1
                        : NumericWheelSteps.module("move_set", field.key(), field.scale(), field.min());
                double target = Double.parseDouble(input.getValue()) + Math.signum(vertical) * step;
                input.setValue(format(field, Math.clamp(target, field.min() / field.scale(), field.max() / field.scale())));
                apply(field, input);
            } catch (NumberFormatException invalid) {
                input.setTextColor(0xFF7777);
            }
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
