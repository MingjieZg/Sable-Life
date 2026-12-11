package dev.sablelife.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.sablelife.module.AuthoringLimits;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Personal presets live in the client config, independently of a world or server. */
public final class ModulePresetLibrary {
    private static final int MAX_ENTRIES = 128;
    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;

    public record Entry(String name, CompoundTag module) {}

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/sablelife/module-presets.json");
    }

    /** Keep stored rows independent of the module definitions available in the current world. */
    private static List<JsonObject> readRows() throws IOException {
        var path = file();
        var rows = new ArrayList<JsonObject>();
        if (Files.notExists(path)) return rows;
        if (Files.size(path) > MAX_FILE_BYTES) throw new IOException("Preset library too large");

        try {
            for (var value : JsonParser.parseString(Files.readString(path)).getAsJsonArray()) {
                var row = value.getAsJsonObject();
                if (!row.getAsJsonPrimitive("name").isString() || !row.getAsJsonPrimitive("module").isString()) {
                    throw new IOException("Invalid preset row");
                }
                rows.add(row);
            }
            return rows;
        } catch (RuntimeException failure) {
            throw new IOException("Could not read module presets", failure);
        }
    }

    public static List<Entry> load() {
        try {
            var entries = new ArrayList<Entry>();
            for (var row : readRows()) {
                if (entries.size() >= MAX_ENTRIES) break;
                var text = row.get("module").getAsString();
                if (!AuthoringLimits.presetText(text)) continue;
                var module = ModulePreset.portable(TagParser.parseTag(text));
                if (VirtualModule.load(module).known()) entries.add(new Entry(name(row), module));
            }
            return List.copyOf(entries);
        } catch (Exception failure) {
            LogUtils.getLogger().warn("Could not read module presets", failure);
            return List.of();
        }
    }

    public static void delete(String name) throws IOException {
        var rows = readRows();
        if (rows.removeIf(row -> name(row).equals(name))) write(rows);
    }

    public static void moveRelative(String name, String neighbor) throws IOException {
        var rows = readRows();
        int from = -1;
        int to = -1;
        for (int i = 0; i < rows.size(); i++) {
            var current = name(rows.get(i));
            if (current.equals(name)) from = i;
            if (current.equals(neighbor)) to = i;
        }
        if (from < 0 || to < 0 || from == to) return;
        var entry = rows.remove(from);
        rows.add(to, entry);
        write(rows);
    }

    public static void save(String name, CompoundTag module) throws IOException {
        var rows = readRows();
        if (rows.size() >= MAX_ENTRIES) throw new IOException("Preset limit reached");
        String base = name.strip();
        if (base.isEmpty() || base.length() > 40) throw new IOException("Invalid preset name");
        String unique = base;
        int suffix = 2;
        var names = rows.stream().map(ModulePresetLibrary::name).toList();
        while (names.contains(unique)) unique = base + " (" + suffix++ + ")";

        var portable = ModulePreset.portable(module);
        if (!AuthoringLimits.compound(portable, AuthoringLimits.MAX_PRESET_BYTES)) throw new IOException("Preset too large");
        String text = portable.toString();
        if (text.length() > ModulePreset.MAX_TEXT) throw new IOException("Preset too large");
        var row = new JsonObject();
        row.addProperty("name", unique);
        row.addProperty("module", text);
        rows.add(row);
        write(rows);
    }

    private static String name(JsonObject row) {
        return row.get("name").getAsString();
    }

    private static void write(List<JsonObject> rows) throws IOException {
        var json = new JsonArray();
        rows.forEach(json::add);
        var text = new GsonBuilder().setPrettyPrinting().create().toJson(json);
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_FILE_BYTES) throw new IOException("Preset library too large");

        var path = file();
        Files.createDirectories(path.getParent());
        var temp = path.resolveSibling("module-presets.tmp");
        Files.writeString(temp, text);
        try {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException failure) {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private ModulePresetLibrary() {}
}
