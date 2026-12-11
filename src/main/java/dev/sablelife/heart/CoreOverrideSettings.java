package dev.sablelife.heart;

import dev.sablelife.module.HeartModules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The authored settings survive placement and reload. The active Override lease is server runtime state. */
public record CoreOverrideSettings(boolean enabled, int chargeSeconds, int durationSeconds, int cooldownSeconds,
                                   int outputChannel, Set<UUID> protectedModules) {
    public static final String TAG = "OverrideSettings";
    public static final String ENABLED = "overrideEnabled";
    public static final String CHARGE = "overrideCharge";
    public static final String DURATION = "overrideDuration";
    public static final String COOLDOWN = "overrideCooldown";
    public static final String OUTPUT_CHANNEL = "overrideChannel";
    public static final String PROTECT_MODULE = "overrideGuardModule";
    public static final String PROTECTION_VIEW = "overrideGuardView";
    public static final int MODULE_ID_LENGTH = 36;
    private static final String PROTECTED_MODULES_TAG = "ProtectedModules";
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 120;
    public static final CoreOverrideSettings DEFAULTS = new CoreOverrideSettings(false, 5, 15, 45);

    public CoreOverrideSettings {
        if (!validSeconds(chargeSeconds) || !validSeconds(durationSeconds) || !validSeconds(cooldownSeconds))
            throw new IllegalArgumentException("Override time outside supported range");
        if (!validChannel(outputChannel)) throw new IllegalArgumentException("Override output channel outside supported range");
        if (protectedModules.size() > HeartModules.LIMIT) throw new IllegalArgumentException("Too many protected modules");
        protectedModules = Set.copyOf(protectedModules);
    }

    public CoreOverrideSettings(boolean enabled, int chargeSeconds, int durationSeconds, int cooldownSeconds, int outputChannel) {
        this(enabled, chargeSeconds, durationSeconds, cooldownSeconds, outputChannel, Set.of());
    }

    public CoreOverrideSettings(boolean enabled, int chargeSeconds, int durationSeconds, int cooldownSeconds) {
        this(enabled, chargeSeconds, durationSeconds, cooldownSeconds, 0);
    }

    public static boolean validSeconds(double seconds) {
        return seconds >= MIN_SECONDS && seconds <= MAX_SECONDS && seconds == Math.rint(seconds);
    }

    static boolean editableKey(String key) {
        return switch (key) {
            case ENABLED, CHARGE, DURATION, COOLDOWN, OUTPUT_CHANNEL -> true;
            default -> false;
        };
    }

    @Nullable CoreOverrideSettings edit(String key, double value) {
        if (key.equals(ENABLED)) {
            if (value != 0 && value != 1) return null;
            return new CoreOverrideSettings(value == 1, chargeSeconds, durationSeconds, cooldownSeconds, outputChannel, protectedModules);
        }
        if (key.equals(OUTPUT_CHANNEL))
            return enabled && validChannel(value) ? withChannel((int)value) : null;
        if (!enabled || !validSeconds(value)) return null;
        int seconds = (int) value;
        return switch (key) {
            case CHARGE -> new CoreOverrideSettings(true, seconds, durationSeconds, cooldownSeconds, outputChannel, protectedModules);
            case DURATION -> new CoreOverrideSettings(true, chargeSeconds, seconds, cooldownSeconds, outputChannel, protectedModules);
            case COOLDOWN -> new CoreOverrideSettings(true, chargeSeconds, durationSeconds, seconds, outputChannel, protectedModules);
            default -> null;
        };
    }

    private static boolean validChannel(double value) {
        return value >= 0 && value <= HeartWireless.CHANNELS && value == Math.rint(value);
    }

    private CoreOverrideSettings withChannel(int channel) {
        return new CoreOverrideSettings(enabled, chargeSeconds, durationSeconds, cooldownSeconds, channel, protectedModules);
    }

    CoreOverrideSettings channelDeleted(int deletedIndex) {
        int deletedChannel = deletedIndex + 1;
        if (outputChannel == deletedChannel) return withChannel(0);
        return outputChannel > deletedChannel ? withChannel(outputChannel - 1) : this;
    }

    CoreOverrideSettings protect(UUID module, boolean protectedModule) {
        if (protectedModules.contains(module) == protectedModule) return this;
        var updated = new HashSet<>(protectedModules);
        if (protectedModule) updated.add(module);
        else updated.remove(module);
        return withProtection(updated);
    }

    CoreOverrideSettings remapProtection(Map<UUID, UUID> copiedIds) {
        if (protectedModules.isEmpty()) return this;
        var updated = new HashSet<UUID>();
        for (var source : protectedModules) {
            var copy = copiedIds.get(source);
            if (copy != null) updated.add(copy);
        }
        return withProtection(updated);
    }

    private CoreOverrideSettings withProtection(Set<UUID> modules) {
        return new CoreOverrideSettings(enabled, chargeSeconds, durationSeconds, cooldownSeconds, outputChannel, modules);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled);
        tag.putInt("Charge", chargeSeconds);
        tag.putInt("Duration", durationSeconds);
        tag.putInt("Cooldown", cooldownSeconds);
        if (outputChannel != 0) tag.putInt("OutputChannel", outputChannel);
        if (!protectedModules.isEmpty()) {
            var modules = new ListTag();
            protectedModules.stream().sorted().forEach(id -> modules.add(NbtUtils.createUUID(id)));
            tag.put(PROTECTED_MODULES_TAG, modules);
        }
        return tag;
    }

    public static CoreOverrideSettings load(CompoundTag tag) {
        if (tag.isEmpty()) return DEFAULTS;
        boolean enabled = tag.contains("Enabled", Tag.TAG_BYTE) && tag.getByte("Enabled") == 1;
        int channel = tag.contains("OutputChannel", Tag.TAG_INT) ? tag.getInt("OutputChannel") : 0;
        return new CoreOverrideSettings(enabled, readSeconds(tag, "Charge", DEFAULTS.chargeSeconds),
                readSeconds(tag, "Duration", DEFAULTS.durationSeconds),
                readSeconds(tag, "Cooldown", DEFAULTS.cooldownSeconds), validChannel(channel) ? channel : 0,
                loadProtection(tag));
    }

    private static Set<UUID> loadProtection(CompoundTag tag) {
        var modules = tag.getList(PROTECTED_MODULES_TAG, Tag.TAG_INT_ARRAY);
        var ids = new HashSet<UUID>();
        for (int index = 0; index < Math.min(modules.size(), HeartModules.LIMIT); index++) {
            if (modules.get(index) instanceof IntArrayTag entry && entry.size() == 4) ids.add(NbtUtils.loadUUID(entry));
        }
        return ids;
    }

    private static int readSeconds(CompoundTag tag, String key, int fallback) {
        if (!tag.contains(key, Tag.TAG_INT)) return fallback;
        int seconds = tag.getInt(key);
        return validSeconds(seconds) ? seconds : fallback;
    }
}
