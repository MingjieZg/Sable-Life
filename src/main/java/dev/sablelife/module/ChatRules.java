package dev.sablelife.module;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/** Authoring data only. Includes the explicit roster, never a history of messages or speakers. */
public final class ChatRules {
    public static final int LIMIT = 64, PLAYER_LIMIT = 32;
    public static final int NAME_LIMIT = 40, KEYWORD_LIMIT = 80, MAX_TICKS = 12000;
    private static final UUID MISSING = new UUID(0, 0);
    private static final Pattern PLAYER_NAME = Pattern.compile("[a-zA-Z0-9_]{1,16}");
    private final List<Row> rows = new ArrayList<>();
    private final List<Row> ordered = Collections.unmodifiableList(rows);
    private final List<Listener> players = new ArrayList<>();
    private int revision;
    private boolean identityChanged;
    private UUID sensorId, ruleId;

    public record Listener(String name, UUID id) {}

    public static boolean textField(String key) {
        return key.equals("ownerPlayer") || key.equals("chatLabel");
    }

    public static boolean validField(String key, String value) {
        return switch (key) {
            case "ownerPlayer" -> value != null && (value.isEmpty() || validName(value));
            case "chatLabel" -> validText(value, NAME_LIMIT);
            default -> false;
        };
    }

    public static boolean validName(String name) {
        return name != null && PLAYER_NAME.matcher(name).matches();
    }

    public static boolean validText(String value, int limit) {
        return value != null && value.length() <= limit && value.codePoints().noneMatch(c ->
                c == 0xA7 || Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE
                        || Character.getType(c) == Character.FORMAT || c == 0x2028 || c == 0x2029);
    }

    public final class Row {
        private final UUID id;
        private String name = "", keyword = "";
        private boolean enabled = true, ignoreCase = true;
        private int match, channel, output, power = 15, pulse = 20, cooldown = 20;

        private Row(UUID id) { this.id = id; }
        public UUID id() { return id; }
        public String name() { return name; }
        public String keyword() { return keyword; }
        public boolean enabled() { return enabled; }
        public boolean ignoreCase() { return ignoreCase; }
        public int match() { return match; }
        public int channel() { return channel; }
        public int output() { return output; }
        public int power() { return power; }
        public int pulse() { return pulse; }
        public int cooldown() { return cooldown; }

        public boolean edit(String key, double value, String text) {
            if (key == null || text == null || !Double.isFinite(value) || value != Math.rint(value) || value < 0) return false;
            int number = (int) value;
            if (key.equals("name") || key.equals("keyword")) {
                if (number != 0 || !validText(text, key.equals("name") ? NAME_LIMIT : KEYWORD_LIMIT)) return false;
                if (key.equals("name")) name = text.strip();
                else {
                    if (text.isBlank()) return false;
                    keyword = text.strip();
                }
            } else {
                if (!text.isEmpty()) return false;
                switch (key) {
                    case "enabled" -> { if (number > 1) return false; enabled = number == 1; }
                    case "ignoreCase" -> { if (number > 1) return false; ignoreCase = number == 1; }
                    case "match" -> { if (number > 2) return false; match = number; }
                    case "output" -> { if (number > 3) return false; output = number; }
                    case "channel" -> { if (number > 65535) return false; channel = number; }
                    case "power" -> { if (number < 1 || number > 15) return false; power = number; }
                    case "pulse" -> { if (number < 1 || number > MAX_TICKS) return false; pulse = number; }
                    case "cooldown" -> { if (number > MAX_TICKS) return false; cooldown = number; }
                    default -> { return false; }
                }
            }
            revision++;
            return true;
        }

        private CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putString("name", name);
            tag.putString("keyword", keyword);
            tag.putBoolean("enabled", enabled);
            tag.putBoolean("ignoreCase", ignoreCase);
            tag.putInt("match", match);
            tag.putInt("output", output);
            tag.putInt("channel", channel);
            tag.putInt("power", power);
            tag.putInt("pulse", pulse);
            tag.putInt("cooldown", cooldown);
            return tag;
        }

        private boolean read(CompoundTag tag) {
            if (!tag.contains("name", Tag.TAG_STRING) || !edit("name", 0, tag.getString("name"))
                    || !tag.contains("keyword", Tag.TAG_STRING)) return false;
            // Newly added rows are inert drafts until a nonempty keyword is confirmed.
            var word = tag.getString("keyword");
            if (!word.isEmpty() && !edit("keyword", 0, word)) return false;
            for (String key : NUMBERS)
                if (!tag.contains(key, Tag.TAG_ANY_NUMERIC) || !edit(key, tag.getDouble(key), "")) return false;
            return true;
        }
    }

    private static final List<String> NUMBERS = List.of("enabled","ignoreCase","match","output","channel","power","pulse","cooldown");
    public int revision() { return revision; }
    public List<Row> rows() { return ordered; }
    public Row find(UUID id) {
        for (Row row : rows) if (row.id.equals(id)) return row;
        return null;
    }
    /** Validate a draft in isolation so a bad field cannot partially replace a live rule. */
    boolean submit(UUID id, String text) {
        if (id == null ? rows.size() >= LIMIT : find(id) == null) return false;
        String[] parts = text.split("\\t", -1);
        if (parts.length != NUMBERS.size() + 2) return false;
        var temp = new ChatRules();
        var draft = temp.new Row(id == null ? UUID.randomUUID() : id);
        if (!draft.edit("name", 0, parts[0]) || !draft.edit("keyword", 0, parts[1])) return false;
        for (int i = 0; i < NUMBERS.size(); i++) {
            var field = parts[i + 2];
            if (!field.matches("[0-9]{1,5}") || !draft.edit(NUMBERS.get(i), Integer.parseInt(field), "")) return false;
        }
        var target = id == null ? add() : find(id);
        return target.read(draft.save());
    }

    public Row add() {
        if (rows.size() >= LIMIT) return null;
        var row = new Row(UUID.randomUUID());
        rows.add(row);
        revision++;
        return row;
    }
    public Row copy(UUID id) {
        var from = find(id);
        if (from == null || rows.size() >= LIMIT) return null;
        var copy = new Row(UUID.randomUUID());
        if (!copy.read(from.save())) return null;
        rows.add(rows.indexOf(from) + 1, copy);
        return copy;
    }
    public boolean remove(UUID id) {
        if (!rows.removeIf(row -> row.id.equals(id))) return false;
        revision++;
        return true;
    }
    public boolean move(UUID id, int delta) {
        int from = rows.indexOf(find(id));
        if ((delta != 1 && delta != -1) || from < 0 || from + delta < 0 || from + delta >= rows.size()) return false;
        Collections.swap(rows, from, from + delta);
        revision++;
        return true;
    }
    public boolean channelDeleted(int index) {
        if (index < 0) return false;
        boolean changed = false;
        for (Row row : rows) if (row.channel > index) {
            row.edit("channel", row.channel == index + 1 ? 0 : row.channel - 1, "");
            changed = true;
        }
        return changed;
    }
    public void unbind() {
        for (Row row : rows) if (row.channel > 0) row.edit("channel", 0, "");
    }
    public UUID sensorId() { return sensorId; }
    public UUID ruleId() { return ruleId; }
    public void bind(UUID sensor, UUID rule) {
        sensorId = rule == null ? null : sensor;
        ruleId = sensor == null ? null : rule;
        revision++;
    }
    public void remap(Map<UUID,UUID> modules) {
        if (sensorId != null) bind(modules.getOrDefault(sensorId, MISSING), ruleId);
    }

    public List<Listener> players() { return List.copyOf(players); }
    public void clearPlayers() { players.clear(); revision++; }
    public boolean addPlayer(String name, UUID id) {
        if (!validName(name) || players.size() >= PLAYER_LIMIT || MISSING.equals(id)) return false;
        for (var entry : players)
            if (entry.name().equalsIgnoreCase(name) || id != null && id.equals(entry.id())) return false;
        players.add(new Listener(name, id));
        revision++;
        return true;
    }
    public boolean removePlayer(String name) {
        if (!players.removeIf(entry -> entry.name().equalsIgnoreCase(name))) return false;
        revision++;
        return true;
    }

    /** Unresolved names are pinned to the first matching verified login. Never reassign a pinned name. */
    public boolean permits(ServerPlayer player) {
        var id = player.getUUID();
        var name = player.getGameProfile().getName();
        for (int i = 0; i < players.size(); i++) {
            var entry = players.get(i);
            if (!id.equals(entry.id())) continue;
            if (!entry.name().equals(name) && validName(name)
                    && players.stream().noneMatch(other -> other != entry && other.name().equalsIgnoreCase(name))) {
                players.set(i, new Listener(name, id));
                identityChanged = true;
            }
            return true;
        }
        for (int i = 0; i < players.size(); i++) {
            var entry = players.get(i);
            if (entry.id() == null && entry.name().equalsIgnoreCase(name)) {
                players.set(i, new Listener(name, id));
                identityChanged = true;
                return true;
            }
        }
        return false;
    }
    public boolean identityChanged() {
        boolean dirty = identityChanged;
        identityChanged = false;
        return dirty;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (!rows.isEmpty()) {
            var list = new ListTag();
            for (var row : rows) list.add(row.save());
            tag.put("Rules", list);
        }
        if (!players.isEmpty()) {
            var list = new ListTag();
            for (var player : players) {
                var entry = new CompoundTag();
                entry.putString("Name", player.name());
                if (player.id() != null) entry.putUUID("UUID", player.id());
                list.add(entry);
            }
            tag.put("Players", list);
        }
        if (sensorId != null) {
            tag.putUUID("Sensor", sensorId);
            tag.putUUID("Rule", ruleId);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        rows.clear();
        players.clear();
        identityChanged = false;
        bind(tag.hasUUID("Sensor") ? tag.getUUID("Sensor") : null, tag.hasUUID("Rule") ? tag.getUUID("Rule") : null);
        var list = tag.getList("Rules", Tag.TAG_COMPOUND);
        var ids = new HashSet<UUID>();
        for (int i = 0; i < Math.min(LIMIT, list.size()); i++) {
            var entry = list.getCompound(i);
            if (!entry.hasUUID("Id")) continue;
            var id = entry.getUUID("Id");
            if (MISSING.equals(id) || !ids.add(id)) continue;
            var row = new Row(id);
            if (row.read(entry)) rows.add(row);
        }
        var names = tag.getList("Players", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(PLAYER_LIMIT, names.size()); i++) {
            var entry = names.getCompound(i);
            if (entry.contains("UUID") && !entry.hasUUID("UUID")) continue;
            addPlayer(entry.getString("Name"), entry.hasUUID("UUID") ? entry.getUUID("UUID") : null);
        }
    }
}
