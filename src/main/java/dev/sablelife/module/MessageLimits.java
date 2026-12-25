package dev.sablelife.module;

import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.nbt.CompoundTag;

/** Keep server limits separate from the original blueprint values. */
public record MessageLimits(boolean global, int range, int ticks, boolean shared, boolean title) {
    public static final MessageLimits UNRESTRICTED = new MessageLimits(true, 256, 0, false, true);
    public static final MessageLimits DEFAULT = new MessageLimits(false, 64, 20, true, true);

    static MessageLimits of(HeartBlockEntity heart) {
        return SableLifeServerConfig.messageLimits(heart.isControlCore(), heart.isSurvivalCore());
    }

    void write(CompoundTag snapshot) {
        snapshot.putBoolean("MsgGlobal", global);
        snapshot.putInt("MsgRange", range);
        snapshot.putInt("MsgTicks", ticks);
        snapshot.putBoolean("MsgTitle", title);
        snapshot.putBoolean("MsgShared", shared);
    }

    public static MessageLimits read(CompoundTag snapshot) {
        if (!snapshot.contains("MsgRange")) return snapshot.getBoolean("SurvivalCore") || snapshot.getBoolean("ControlCore")
                ? DEFAULT : UNRESTRICTED;
        return new MessageLimits(snapshot.getBoolean("MsgGlobal"), snapshot.getInt("MsgRange"),
                snapshot.getInt("MsgTicks"), snapshot.getBoolean("MsgShared"), snapshot.getBoolean("MsgTitle"));
    }

    boolean accepts(String operation, String key, double value, String text) {
        if (operation.equals("edit")) return switch (key) {
            case "messageGlobal" -> global || value == 0;
            case "messageRadius" -> value >= 1 && value <= range;
            case "messageInterval" -> value >= ticks;
            default -> true;
        };
        if (!operation.equals("msg_row")) return true;
        try {
            return switch (key) {
                case "mode" -> title || Integer.parseInt(text) != MessageProgram.TITLE;
                case "subtitle", "duration" -> title;
                case "delay_after" -> ticks == 0 || !text.isEmpty() && Integer.parseInt(text) >= ticks;
                default -> true;
            };
        } catch (NumberFormatException invalid) {
            return false;
        }
    }
}
