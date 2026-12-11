package dev.sablelife.api.core;

import dev.sablelife.api.module.ModuleDefinition.Core;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** Registers a page of core-wide settings identified by an addon-owned ID. */
public record CoreSettingsPage(ResourceLocation id, String titleKey, Set<Core> cores, List<CoreSetting> settings) {
    public static final int MAX_ID_LENGTH = 64;

    public CoreSettingsPage {
        Objects.requireNonNull(id);
        if (id.getPath().isEmpty() || id.toString().length() > MAX_ID_LENGTH || id.getNamespace().equals("sablelife")
                || id.getNamespace().equals("minecraft")) {
            throw new IllegalArgumentException("Use a core settings page ID of at most 64 characters in your own namespace: " + id);
        }
        if (titleKey == null || titleKey.isBlank()) {
            throw new IllegalArgumentException("A core settings page needs a title translation key: " + id);
        }
        cores = Set.copyOf(cores);
        settings = List.copyOf(settings);
        if (cores.isEmpty() || settings.isEmpty()) {
            throw new IllegalArgumentException("Select at least one core type and one setting for page: " + id);
        }
        var keys = new HashSet<String>();
        for (var setting : settings) {
            if (!keys.add(setting.key())) {
                throw new IllegalArgumentException("Duplicate core setting " + setting.key() + " on page: " + id);
            }
        }
    }

    public @Nullable CoreSetting setting(String key) {
        for (var setting : settings) {
            if (setting.key().equals(key)) return setting;
        }
        return null;
    }
}
