package dev.sablelife.module;

/** Display order shared by the module picker and server configuration only. */
public enum ModuleCatalog {
    SIGNAL, WEAPON, FUNCTION;

    public static ModuleCatalog group(String type) {
        var addon = ModuleTypes.find(type);
        if (addon != null) return valueOf(addon.category().name());
        return switch (type) {
            case "summoned_weapon", "surface_field", "sensor_mine", "sphere_blast", "slash", "melee", "flame", "arrow", "gun", "mortar", "energy_orb", "homing", "laser", "ground_strike", "quake", "pull", "freeze", "grab", "pulse" -> WEAPON;
            case "move_set", "health_phase","signal_logic","target_state_sensor","chat_sensor","combat_event", "hit_counter", "damage_accumulation", "sequence", "wireless_redstone", "command", "sensor", "navigation", "contact_sensor","velocity_sensor","sound_sensor" -> SIGNAL;
            default -> FUNCTION;
        };
    }

    public static int catalogOrder(String type){
        // Keep related modules together without changing their capability bits.
        String neighbor = switch (type) {
            case "relative_follow" -> "auto_facing";
            case "target_state_sensor" -> "sensor";
            case "chat_sensor" -> "combat_event";
            case "change_owner" -> "message_display";
            case VirtualModule.MOB_MODEL -> "item_display";
            case VirtualModule.STEP_ASSIST, "ender_dodge" -> "linear_movement";
            case VirtualModule.ALTITUDE -> "hover_anchor";
            case "contact_sensor","velocity_sensor","sound_sensor" -> "sensor";
            case VirtualModule.SENSOR_MINE -> "mortar";
            case "energy_orb" -> "homing";
            case VirtualModule.ENTITY_PASS_THROUGH -> "armor";
            case VirtualModule.LIGHT_SOURCE -> "particles";
            default -> type;
        };
        int index = VirtualModule.AVAILABLE_TYPES.indexOf(neighbor);
        return index < 0 ? Integer.MAX_VALUE : index * 2 + (type.equals(neighbor) ? 0 : 1);
    }
}
