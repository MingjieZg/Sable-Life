package dev.sablelife.module;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Read pre-549 single-condition modules. New saves only write the canonical ID and rows. */
final class TargetHealthSensor {
    static String canonical(String type) {
        return "target_health_sensor".equals(type) ? StateConditions.TYPE : type;
    }
    static void migrate(VirtualModule module, CompoundTag settings) {
        for (var field : StateConditions.FIELDS) {
            String key = field.key();
            if (settings.contains(key, Tag.TAG_ANY_NUMERIC))
                module.signalRules().editFirst(key, settings.getDouble(key));
        }
    }
    private TargetHealthSensor() {}
}
