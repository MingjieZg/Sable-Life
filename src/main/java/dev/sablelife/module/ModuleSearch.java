package dev.sablelife.module;

import java.util.Locale;

/** Presentation-only search. Module indices and references never change. */
public final class ModuleSearch {
    public static boolean matches(VirtualModule module, String localizedType, int number, String query) {
        return matches(module.name(), module.type(), localizedType, number, query);
    }

    public static boolean matches(String name, String type, String localizedType, int number, String query) {
        var text = query.strip().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) return true;
        if (text.startsWith("#")) return text.equals("#" + number);
        var searchable = (name + " " + type + " " + localizedType + " #" + number).toLowerCase(Locale.ROOT);
        for (var word : text.split("\\s+")) {
            if (!searchable.contains(word)) return false;
        }
        return true;
    }

    private ModuleSearch() {}
}
