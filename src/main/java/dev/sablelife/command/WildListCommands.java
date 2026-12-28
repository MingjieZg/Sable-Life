package dev.sablelife.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import dev.sablelife.ownership.WildEncounters;
import dev.sablelife.ownership.WildListFiles;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.io.*;
import java.nio.file.*;

final class WildListCommands {
    private static final String KEY = "command.sablelife.wild.";

    static boolean allowed(CommandSourceStack source) {
        return source.hasPermission(2) && (source.isPlayer() || source.hasPermission(4));
    }

    static LiteralArgumentBuilder<CommandSourceStack> branch() {
        return Commands.literal("wild").requires(WildListCommands::allowed)
                .then(action("export", true)).then(action("import", false));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String verb, boolean export) {
        return Commands.literal(verb).then(Commands.argument("name", StringArgumentType.word())
                .executes(ctx -> run(ctx.getSource(), StringArgumentType.getString(ctx, "name"), export)));
    }

    private static int run(CommandSourceStack source, String name, boolean export) {
        if (!allowed(source)) return 0;
        if (!WildListFiles.validName(name)) return fail(source, "name");
        try {
            var root = WildListFiles.directory(source.getServer(), export);
            if (root == null) return fail(source, "directory");
            var path = root.resolve("wild-" + name + ".nbt");
            var data = WildEncounters.get(source.getServer());
            if (export) {
                var tag = data.exportList();
                int count = tag.getList("Rules", 10).size();
                if (count == 0) return fail(source, "empty");
                WildListFiles.write(path, tag, false);
                source.sendSuccess(() -> Component.translatable(KEY + "exported", count, path.getFileName().toString()), false);
            } else {
                var result = data.importList(source.getServer(), WildListFiles.read(path));
                if (!result.error().isEmpty()) return fail(source, result.error(), result.file());
                source.sendSuccess(() -> Component.translatable(KEY + "imported", result.added(), result.skipped()), false);
            }
            return 1;
        } catch (FileAlreadyExistsException e) {
            return fail(source, "exists");
        } catch (NoSuchFileException e) {
            return fail(source, "missing");
        } catch (IOException | RuntimeException | LinkageError e) {
            LogUtils.getLogger().warn("Wild list {} failed for {}", export ? "export" : "import", name, e);
            return fail(source, export ? "write" : "invalid");
        }
    }

    private static int fail(CommandSourceStack source, String key, Object... args) {
        source.sendFailure(Component.translatable(KEY + key, args));
        return 0;
    }

    private WildListCommands() {}
}
