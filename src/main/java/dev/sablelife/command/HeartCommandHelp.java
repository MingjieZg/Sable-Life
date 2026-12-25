package dev.sablelife.command;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

public final class HeartCommandHelp {
    public static int show(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("command.sablelife.help.title")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        line(source, "/sablelife help", "help");
        line(source, "/sablelife inspect <x> <y> <z>", "inspect");
        line(source, "/sablelife damage <x> <y> <z> <amount>", "damage");
        line(source, "/sablelife blueprint spawn <name> <true|false> [x y z]", "blueprint");
        line(source, "/sablelife cleanup scan all", "scan");
        line(source, "/sablelife cleanup scan radius <blocks>", "scan_radius");
        line(source, "/sablelife cleanup apply all", "cleanup");
        line(source, "/sablelife cleanup apply radius <blocks>", "cleanup_radius");
        line(source, "/sablelife_respawn cancel", "respawn");
        if (source.hasPermission(2)) {
            CoreProfileCommands.help(source);
            if (WildListCommands.allowed(source)) {
                line(source, "/sablelife wild export <name>", "wild_export");
                line(source, "/sablelife wild import <name>", "wild_import");
            }
            line(source, "/sablelife clipboard status [owner UUID|legacy]", "clipboard_status");
            line(source, "/sablelife clipboard archive <owner UUID|legacy> <digest>", "clipboard_archive");
            line(source, "/sablelife clipboard restore <owner UUID|legacy> <digest>", "clipboard_restore");
        }
        return 1;
    }
    private static void line(CommandSourceStack source, String syntax, String key) {
        line(source, syntax, Component.translatable("command.sablelife.help." + key));
    }

    static void line(CommandSourceStack source, String syntax, Component description) {
        source.sendSuccess(() -> {
            // Everything from the first argument onward is the parameter legend.
            String[] parts = syntax.split(" (?=<|\\[)", 2);
            var message = Component.empty().append(Component.literal(parts[0]).withStyle(ChatFormatting.AQUA));
            if (parts.length == 2) {
                message.append(Component.literal(" " + parts[1]).withStyle(ChatFormatting.YELLOW));
            }
            return message.append(Component.literal(" — ").withStyle(ChatFormatting.GRAY)).append(description);
        }, false);
    }
    private HeartCommandHelp() {}
}
