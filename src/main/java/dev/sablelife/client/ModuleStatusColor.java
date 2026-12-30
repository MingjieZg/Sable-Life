package dev.sablelife.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

enum ModuleStatusColor {
    ACTIVE(0x7BE3AA), IDLE(0xBDA5D0), WARNING(0xFFD66B), ERROR(0xFF7777);

    final int rgb;

    ModuleStatusColor(int rgb) { this.rgb = rgb; }

    static ModuleStatusColor classify(Component label, boolean running) {
        // A label may start with a measurement and carry the actual state after it.
        var result = running ? ACTIVE : IDLE;
        if (label.getContents() instanceof TranslatableContents text) {
            String key = text.getKey();
            String state = key.substring(key.lastIndexOf('.') + 1);
            result = switch (state) {
                case "status_destroyed", "status_disconnected", "status_unknown", "contact_runtime_error",
                        "model_missing", "oversized_model", "duplicate" -> ERROR;
                case "status_unmarked", "status_unloaded", "status_command_locked", "status_blueprint_compat",
                        "status_survival_cast_blocked", "status_server_disabled", "unassembled",
                        "summon_no_item", "summon_no_attack", "gyro_state_uncalibrated", "gyro_state_front_invalid",
                        "gyro_state_axes_off", "gyro_state_blocked", "contact_runtime_limited",
                        "phase_channel_unbound", "phase_channel_missing", "phase_channel_disabled",
                        "phase_channel_frequency", "phase_channel_mode", "accum_no_output",
                        "alt_state_missing", "alt_state_unavailable", "alt_state_medium",
                        "facing_state_axes_off", "facing_state_front_invalid", "facing_state_offset_unreachable",
                        "facing_state_blocked", "facing_state_vertical_blocked", "move_runtime_blocked",
                        "turn_state_blocked", "turn_state_partial", "turn_state_no_speed" -> WARNING;
                case "status_disabled", "paused", "waiting", "runtime_move_wait", "runtime_pulse_armed",
                        "runtime_bgm_range", "runtime_arena_dormant", "runtime_arena_signal",
                        "runtime_arena_no_players", "runtime_arena_standby", "display_hidden",
                        "move_runtime_cancelled", "move_runtime_close", "turn_state_no_input",
                        "turn_state_random_done", "summon_finished", "accum_paused", "alt_state_paused" -> IDLE;
                default -> state.endsWith("_waiting") || state.endsWith("_idle") || state.endsWith("_busy")
                        || state.endsWith("_budget") || state.endsWith("_no_target") ? IDLE : result;
            };
        }
        for (Component part : label.getSiblings()) {
            var next = classify(part, running);
            if (next.ordinal() > result.ordinal()) result = next;
        }
        return result;
    }
}
