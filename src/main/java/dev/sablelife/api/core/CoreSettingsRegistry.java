package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentSkipListMap;
import org.jetbrains.annotations.Nullable;

/** Register matching definitions during addon initialization on both physical sides. */
public final class CoreSettingsRegistry {
    private static final ConcurrentSkipListMap<String, CoreSettingsPage> PAGES = new ConcurrentSkipListMap<>();

    public static void register(CoreSettingsPage page) {
        Objects.requireNonNull(page);
        if (PAGES.putIfAbsent(page.id().toString(), page) != null) {
            throw new IllegalArgumentException("Core settings page already registered: " + page.id());
        }
    }

    public static @Nullable CoreSettingsPage find(ResourceLocation id) {
        return PAGES.get(id.toString());
    }

    public static List<CoreSettingsPage> pages(Core core) {
        return PAGES.values().stream().filter(page -> page.cores().contains(core)).toList();
    }

    /**
     * Reads the configured value from a server-side core. Toggles return 0 or 1.
     * Missing or incompatible saved values use the registered default.
     * @throws IllegalArgumentException if the page does not apply or the setting is not a registered numeric field
     */
    public static double value(HeartBlockEntity heart, ResourceLocation id, String key) {
        return heart.addonSettingValue(id, key);
    }

    /**
     * Reads the selected stable option ID from a server-side core. Missing or incompatible saved
     * options use the registered default.
     * @throws IllegalArgumentException if the page does not apply or the setting is not a registered choice field
     */
    public static String choice(HeartBlockEntity heart, ResourceLocation id, String key) {
        return heart.addonChoiceValue(id, key);
    }

    private CoreSettingsRegistry() {}
}
