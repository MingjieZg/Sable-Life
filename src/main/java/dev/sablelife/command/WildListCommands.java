package dev.sablelife.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import dev.sablelife.ownership.WildEncounters;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;

import java.io.*;
import java.nio.file.*;
import java.util.regex.Pattern;

final class WildListCommands {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_-]{1,48}");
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
        if (!NAME.matcher(name).matches()) return fail(source, "name");
        try {
            var root = source.getServer().getServerDirectory().toRealPath().resolve("SableLife-WildLists");
            if (export) Files.createDirectories(root);
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) || !root.toRealPath().equals(root))
                return fail(source, "directory");
            var path = root.resolve("wild-" + name + ".nbt");
            var data = WildEncounters.get(source.getServer());
            if (export) {
                var tag = data.exportList();
                int count = tag.getList("Rules", 10).size();
                if (count == 0) return fail(source, "empty");
                write(path, tag);
                source.sendSuccess(() -> Component.translatable(KEY + "exported", count, path.getFileName().toString()), false);
            } else {
                var result = data.importList(source.getServer(), read(path));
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

    private static void write(Path path, CompoundTag tag) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), ".wild-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                NbtIo.write(tag, out);
            }
            if (Files.size(temp) > MAX_BYTES) throw new IOException("Wild list exceeds size limit");
            Files.move(temp, path);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static CompoundTag read(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) throw new NoSuchFileException(path.toString());
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_BYTES)
            throw new IOException("Invalid wild list file");
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)))) {
            var result = NbtIo.read(in, NbtAccounter.create(16L * 1024 * 1024));
            if (in.read() != -1) throw new IOException("Trailing data in wild list");
            return result;
        }
    }

    private WildListCommands() {}
}
