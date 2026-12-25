package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;

/** One dashboard action per edit. The server supplies all module, row and player identities. */
public final class ChatAuthoring {
    public static final String ACTION = "chat_action";
    public static final int TEXT_LIMIT = 160;

    private ChatAuthoring() {}

    static UUID id(String value) {
        if (value.length() != 36) return null;
        try {
            var id = UUID.fromString(value);
            return id.toString().equals(value) ? id : null;
        } catch (IllegalArgumentException malformed) { return null; }
    }

    static VirtualModule sensor(HeartBlockEntity heart, UUID id) {
        var target = id == null ? null : heart.modules().find(id);
        return target != null && target.type().equals("chat_sensor") && ModuleAvailability.enabled(heart, target)
                ? target : null;
    }

    static void snapshot(CompoundTag tag, HeartBlockEntity heart, VirtualModule selected, UUID inspected) {
        if (selected == null) return;
        if (selected.type().equals("chat_sensor")) {
            tag.putString("ChatName", heart.creatureName());
            return;
        }
        if (!selected.type().equals("change_owner") || !ChatControl.visible(selected, "chatBinding")) return;
        var binding = selected.chatRules();
        var bound = sensor(heart, binding.sensorId());
        tag.putBoolean("ChatLinked", bound != null && bound.chatRules().find(binding.ruleId()) != null);
        // Even on compact dashboards, provide just the requested sensor's rule labels.
        var source = sensor(heart, inspected);
        if (source == null) return;
        tag.putUUID("ChatPicker", inspected);
        var choices = new ListTag();
        for (var row : source.chatRules().rows()) {
            var entry = new CompoundTag();
            entry.putUUID("Id", row.id());
            entry.putString("Name", row.name());
            entry.putString("Keyword", row.keyword());
            choices.add(entry);
        }
        tag.put("ChatChoices", choices);
    }

    static boolean apply(HeartBlockEntity heart, VirtualModule module, String key, String text) {
        if (module == null || !ChatControl.supports(module.type()) || text.length() > TEXT_LIMIT) return false;
        var data = module.chatRules();
        if (module.type().equals("change_owner")) {
            if (!ChatControl.visible(module, "chatBinding")) return false;
            if (key.equals("unbind") && text.isEmpty() && data.sensorId() != null) {
                data.bind(null, null);
                return true;
            }
            if (!key.equals("bind") || text.length() != 73 || text.charAt(36) != '|') return false;
            var source = sensor(heart, id(text.substring(0, 36)));
            UUID rule = id(text.substring(37));
            if (source == null || source.chatRules().find(rule) == null) return false;
            data.bind(source.id(), rule);
            return true;
        }
        if (key.equals("invite") || key.equals("drop")) {
            if (!ChatControl.visible(module,"chatPlayers") || !ChatRules.validName(text)) return false;
            if (key.equals("drop")) return data.removePlayer(text);
            ServerPlayer player = heart.getLevel().getServer().getPlayerList().getPlayerByName(text);
            if (player == null) return data.addPlayer(text, null);
            if (player instanceof FakePlayer || player.connection == null) return false;
            return data.addPlayer(player.getGameProfile().getName(), player.getUUID());
        }
        return switch (key) {
            case "copy" -> data.copy(id(text)) != null;
            case "remove" -> data.remove(id(text));
            case "up" -> data.move(id(text), -1);
            case "down" -> data.move(id(text), 1);
            case "add" -> data.submit(null, text);
            default -> {
                var row = id(key);
                yield row != null && data.submit(row, text);
            }
        };
    }
}
