package dev.sablelife.client;

import dev.sablelife.module.ChatRules;
import dev.sablelife.heart.HeartWireless;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import static dev.sablelife.client.ChatSetupScreen.tr;

/** An isolated draft. An incomplete rule is never sent and never runs. */
final class ChatRuleForm {
    private final String id;
    private ChatSetupScreen screen;
    private EditBox name, word, channel, strength, pulse, cooldown;
    private Button output, save;
    private int enabled, ignore, match, mode, left, top, width;
    private String initialName, initialWord;
    private int initialChannel, initialStrength, initialPulse, initialCooldown;
    private final List<NumberBox> numbers = new ArrayList<>();

    ChatRuleForm(ChatRules.Row row) {
        id = row == null ? "add" : row.id().toString();
        initialName = row == null ? "" : row.name();
        initialWord = row == null ? "" : row.keyword();
        enabled = row == null || row.enabled() ? 1 : 0;
        ignore = row == null || row.ignoreCase() ? 1 : 0;
        match = row == null ? 0 : row.match();
        mode = row == null ? 0 : row.output();
        initialChannel = row == null ? 0 : row.channel();
        initialStrength = row == null ? 15 : row.power();
        initialPulse = row == null ? 20 : row.pulse();
        initialCooldown = row == null ? 20 : row.cooldown();
    }

    private record NumberBox(EditBox field, int minimum, int maximum, int scale) {
        int read() {
            try { return new BigDecimal(field.getValue()).multiply(BigDecimal.valueOf(scale)).intValueExact(); }
            catch (NumberFormatException | ArithmeticException invalid) { return -1; }
        }
        boolean valid() {
            int value = read();
            return value >= minimum && value <= maximum;
        }
        void scroll(double direction) {
            var value = Math.clamp(read() + (int)Math.signum(direction), minimum, maximum);
            field.setValue(display(value, scale));
        }
    }
    private static String display(int value, int scale) {
        return BigDecimal.valueOf(value).divide(BigDecimal.valueOf(scale)).stripTrailingZeros().toPlainString();
    }
    private EditBox number(String label, int x, int y, int w, int initial, int min, int max, int scale) {
        int boxWidth = Math.min(68, w / 2 - 5);
        var title = tr(label);
        screen.caption(title, x, y, w - boxWidth - 3);
        var box = screen.input(title, x + w - boxWidth, y, boxWidth, 6, display(initial, scale));
        box.setFilter(value -> value.matches(scale == 1 ? "[0-9]{0,5}" : "[0-9]{0,3}(\\.[0-9]{0,2})?"));
        box.setTooltip(Tooltip.create(title.copy().append("  " + display(min,scale) + " – " + display(max,scale))));
        numbers.add(new NumberBox(box,min,max,scale));
        return box;
    }

    private Button cycle(int x, int y, int w, String key, IntSupplier value, IntConsumer update, String... values) {
        var text = (java.util.function.Supplier<Component>)() -> tr(key,tr(values[value.getAsInt()]));
        // LifeUiStyle keeps disabled state and sound consistent in both directions.
        IntConsumer select = direction -> VisualEffectPickerScreen.choose(screen,text.get(),
                VisualEffectPickerScreen.range(values.length),value.getAsInt(),direction,
                id -> tr(values[id]), id -> { update.accept(id); refresh(); });
        var active = screen.button(text.get(),x,y,w,() -> select.accept(1));
        LifeUiStyle.reverse(active, () -> select.accept(-1));
        labels.add(() -> active.setMessage(text.get()));
        return active;
    }

    private final List<Runnable> labels = new ArrayList<>();

    void build(ChatSetupScreen ui, int x, int y, int w) {
        // Reinitializing the screen for a different GUI scale keeps the draft.
        var draft = fields();
        screen = ui;
        left = x;
        top = y;
        width = w;
        labels.clear();
        numbers.clear();
        int half = (w - 6) / 2, right = x + half + 6;
        int inset = w / 4;
        ui.caption(tr("name"), x, y + 32, inset - 3);
        name = ui.input(tr("name"), x + inset, y + 32, w - inset, ChatRules.NAME_LIMIT, initialName);
        ui.caption(tr("keyword"), x, y + 55, inset - 3);
        word = ui.input(tr("keyword"), x + inset, y + 55, w - inset, ChatRules.KEYWORD_LIMIT, initialWord);
        cycle(x, y + 78, half, "enabled", () -> enabled, v -> enabled = v, "off","on");
        cycle(right, y + 78, half, "ignore", () -> ignore, v -> ignore = v, "off","on");
        cycle(x, y + 101, half, "match", () -> match, v -> match = v, "exact","prefix","contains");
        output = cycle(right, y + 101, half, "mode", () -> mode, v -> mode = v, "pulse","toggle","set","reset");
        channel = number("channel",x,y+124,half,initialChannel,0,HeartWireless.CHANNELS,1);
        channel.setTooltip(Tooltip.create(tr("channel_help")));
        strength = number("power",right,y+124,half,initialStrength,1,15,1);
        pulse = number("duration",x,y+147,half,initialPulse,1,ChatRules.MAX_TICKS,20);
        cooldown = number("cooldown",right,y+147,half,initialCooldown,0,ChatRules.MAX_TICKS,20);
        save = ui.button(tr("save"),x,y+193,w,this::save);
        var inputs = List.of(name,word,channel,strength,pulse,cooldown);
        if (!draft.isEmpty()) for (int i = 0; i < draft.size(); i++) inputs.get(i).setValue(draft.get(i));
        inputs.forEach(box -> box.setResponder(value -> refresh()));
        refresh();
    }
    private List<String> fields() {
        if (name == null) return List.of();
        return List.of(name.getValue(), word.getValue(), channel.getValue(), strength.getValue(),
                pulse.getValue(), cooldown.getValue());
    }
    private void refresh() {
        labels.forEach(Runnable::run);
        boolean active = numbers.getFirst().read() > 0;
        output.active = active;
        strength.active = active && mode != 3;
        pulse.active = active && mode == 0;
        if (!strength.active && !numbers.get(1).valid()) strength.setValue("15");
        if (!pulse.active && !numbers.get(2).valid()) pulse.setValue("1");
        boolean valid = !word.getValue().isBlank() && ChatRules.validText(name.getValue(), ChatRules.NAME_LIMIT)
                && ChatRules.validText(word.getValue(), ChatRules.KEYWORD_LIMIT);
        for (var number : numbers) {
            valid &= number.valid();
            number.field().setEditable(number.field().active);
            number.field().setTextColor(number.valid() ? 0xE0E0E0 : 0xFF7777);
        }
        save.active = valid;
    }
    void draw(GuiGraphics g) {
        LifeUiStyle.drawButtonLabel(g, screen.example(word.getValue()), left, top + 170, width, 18, 0xBDE4D6);
    }
    boolean scroll(double x, double y, double dy) {
        if (dy == 0) return false;
        for (var number : numbers) if (number.field().active && number.field().isMouseOver(x,y)) {
            number.scroll(dy);
            return true;
        }
        return false;
    }
    void save() {
        if (!save.active) return;
        var values = new ArrayList<>(List.of(name.getValue(),word.getValue(),String.valueOf(enabled),
                String.valueOf(ignore),String.valueOf(match),String.valueOf(mode)));
        for (var number : numbers) values.add(String.valueOf(number.read()));
        screen.commit(id, String.join("\t", values));
    }
}
