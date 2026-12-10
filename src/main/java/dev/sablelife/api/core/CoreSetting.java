package dev.sablelife.api.core;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** A field managed by the Core Settings screen. */
public record CoreSetting(String key, String nameKey, Kind kind, double minimum, double maximum,
                          double initial, double step, String descriptionKey, String initialChoice,
                          List<Choice> choices) {
    public static final int MAX_KEY_LENGTH = 58;
    public static final int MAX_CHOICE_ID_LENGTH = 58;

    public CoreSetting(String key, String nameKey, Kind kind, double minimum, double maximum,
                       double initial, double step) {
        this(key, nameKey, kind, minimum, maximum, initial, step, "", "", List.of());
    }

    public CoreSetting {
        if (!validId(key, MAX_KEY_LENGTH)) {
            throw new IllegalArgumentException("Invalid core setting key: " + key);
        }
        if (nameKey == null || nameKey.isBlank()) {
            throw new IllegalArgumentException("A core setting needs a translation key: " + key);
        }
        Objects.requireNonNull(kind);
        Objects.requireNonNull(descriptionKey);
        if (!descriptionKey.isEmpty() && descriptionKey.isBlank()) {
            throw new IllegalArgumentException("Invalid description translation key for core setting: " + key);
        }
        Objects.requireNonNull(initialChoice);
        choices = List.copyOf(choices);
        if (kind == Kind.CHOICE) {
            var ids = new HashSet<String>();
            for (var choice : choices) {
                if (!ids.add(choice.id())) throw new IllegalArgumentException("Duplicate choice ID: " + choice.id());
            }
            if (!ids.contains(initialChoice)) {
                throw new IllegalArgumentException("Default choice must be declared for core setting: " + key);
            }
        } else if (!initialChoice.isEmpty() || !choices.isEmpty()) {
            throw new IllegalArgumentException("Only choice core settings may declare choices: " + key);
        }
        if (!Double.isFinite(minimum) || !Double.isFinite(maximum) || !Double.isFinite(initial)
                || !Double.isFinite(step) || minimum > initial || initial > maximum || step <= 0) {
            throw new IllegalArgumentException("Invalid bounds or wheel step for core setting: " + key);
        }
        if (kind == Kind.INTEGER && (!integerValue(minimum) || !integerValue(maximum)
                || !integerValue(initial) || !integerValue(step))) {
            throw new IllegalArgumentException("An integer core setting requires int bounds, default and wheel step: " + key);
        }
        if (kind == Kind.TOGGLE && (minimum != 0 || maximum != 1 || step != 1 || initial != 0 && initial != 1)) {
            throw new IllegalArgumentException("A toggle core setting uses 0 and 1: " + key);
        }
    }

    public static CoreSetting toggle(String key, String nameKey, boolean initial) {
        return new CoreSetting(key, nameKey, Kind.TOGGLE, 0, 1, initial ? 1 : 0, 1);
    }

    public static CoreSetting integer(String key, String nameKey, int minimum, int maximum, int initial, int step) {
        return new CoreSetting(key, nameKey, Kind.INTEGER, minimum, maximum, initial, step);
    }

    public static CoreSetting decimal(String key, String nameKey, double minimum, double maximum, double initial, double step) {
        return new CoreSetting(key, nameKey, Kind.DECIMAL, minimum, maximum, initial, step);
    }

    public static CoreSetting choice(String key, String nameKey, String initialChoice, List<Choice> choices) {
        return new CoreSetting(key, nameKey, Kind.CHOICE, 0, 0, 0, 1, "", initialChoice, choices);
    }

    /** Returns a copy with an optional localized description for the field. */
    public CoreSetting withDescription(String descriptionKey) {
        return new CoreSetting(key, nameKey, kind, minimum, maximum, initial, step, descriptionKey, initialChoice, choices);
    }

    public boolean accepts(double value) {
        return kind != Kind.CHOICE && Double.isFinite(value) && value >= minimum && value <= maximum
                && (kind == Kind.DECIMAL || value == Math.rint(value));
    }

    public boolean accepts(String id) {
        return findChoice(id) != null;
    }

    public @Nullable Choice findChoice(String id) {
        for (var choice : choices) {
            if (choice.id().equals(id)) return choice;
        }
        return null;
    }

    private static boolean validId(String id, int maxLength) {
        return id != null && id.length() <= maxLength && id.matches("[a-z][a-z0-9_]*");
    }

    private static boolean integerValue(double value) {
        return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE && value == Math.rint(value);
    }

    public enum Kind { TOGGLE, INTEGER, DECIMAL, CHOICE }

    /** A persistent option ID and its display translation key. Keep the ID stable across releases. */
    public record Choice(String id, String nameKey) {
        public Choice {
            if (!validId(id, MAX_CHOICE_ID_LENGTH)) throw new IllegalArgumentException("Invalid choice ID: " + id);
            if (nameKey == null || nameKey.isBlank()) {
                throw new IllegalArgumentException("A choice needs a translation key: " + id);
            }
        }
    }
}
