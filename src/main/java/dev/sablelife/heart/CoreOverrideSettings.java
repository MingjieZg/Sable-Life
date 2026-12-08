package dev.sablelife.heart;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/** The authored settings survive placement and reload. The active Override lease is server runtime state. */
public record CoreOverrideSettings(boolean enabled, int chargeSeconds, int durationSeconds, int cooldownSeconds) {
    public static final String TAG = "OverrideSettings";
    public static final String ENABLED = "overrideEnabled";
    public static final String CHARGE = "overrideCharge";
    public static final String DURATION = "overrideDuration";
    public static final String COOLDOWN = "overrideCooldown";
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 120;
    public static final CoreOverrideSettings DEFAULTS = new CoreOverrideSettings(false, 5, 15, 45);

    public CoreOverrideSettings {
        if (!validSeconds(chargeSeconds) || !validSeconds(durationSeconds) || !validSeconds(cooldownSeconds))
            throw new IllegalArgumentException("Override time outside supported range");
    }

    public static boolean validSeconds(double seconds) {
        return seconds >= MIN_SECONDS && seconds <= MAX_SECONDS && seconds == Math.rint(seconds);
    }

    static boolean editableKey(String key) {
        return switch (key) {
            case ENABLED, CHARGE, DURATION, COOLDOWN -> true;
            default -> false;
        };
    }

    @Nullable CoreOverrideSettings edit(String key, double value) {
        if (key.equals(ENABLED)) {
            if (value != 0 && value != 1) return null;
            return new CoreOverrideSettings(value == 1, chargeSeconds, durationSeconds, cooldownSeconds);
        }
        if (!enabled || !validSeconds(value)) return null;
        int seconds = (int) value;
        return switch (key) {
            case CHARGE -> new CoreOverrideSettings(true, seconds, durationSeconds, cooldownSeconds);
            case DURATION -> new CoreOverrideSettings(true, chargeSeconds, seconds, cooldownSeconds);
            case COOLDOWN -> new CoreOverrideSettings(true, chargeSeconds, durationSeconds, seconds);
            default -> null;
        };
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled);
        tag.putInt("Charge", chargeSeconds);
        tag.putInt("Duration", durationSeconds);
        tag.putInt("Cooldown", cooldownSeconds);
        return tag;
    }

    public static CoreOverrideSettings load(CompoundTag tag) {
        if (tag.isEmpty()) return DEFAULTS;
        boolean enabled = tag.contains("Enabled", Tag.TAG_BYTE) && tag.getByte("Enabled") == 1;
        return new CoreOverrideSettings(enabled, readSeconds(tag, "Charge", DEFAULTS.chargeSeconds),
                readSeconds(tag, "Duration", DEFAULTS.durationSeconds),
                readSeconds(tag, "Cooldown", DEFAULTS.cooldownSeconds));
    }

    private static int readSeconds(CompoundTag tag, String key, int fallback) {
        if (!tag.contains(key, Tag.TAG_INT)) return fallback;
        int seconds = tag.getInt(key);
        return validSeconds(seconds) ? seconds : fallback;
    }
}
