package dev.sablelife.ownership;

import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import java.io.*;
import java.nio.file.*;

/** Shared file boundary for named exports and the instance-wide encounter list. */
public final class WildListFiles {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private WildListFiles() {}

    private static final java.util.regex.Pattern NAME=java.util.regex.Pattern.compile("[a-zA-Z0-9_-]{1,48}");
    public static boolean validName(String name) { return NAME.matcher(name).matches(); }

    static Path named(MinecraftServer server,String name,boolean create) throws IOException {
        if (!validName(name)) throw new IOException("Invalid preset name");
        var root=directory(server,create);
        if (root==null) throw new NoSuchFileException(name);
        var path=root.resolve("wild-"+name+".nbt");
        if (!create && !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw new NoSuchFileException(name);
        return path;
    }

    static java.util.List<String> list(MinecraftServer server) throws IOException {
        var root=directory(server,false);
        if (root==null) return java.util.List.of();
        try (var files=Files.list(root)) {
            return files.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                    .map(p->p.getFileName().toString()).filter(n->n.startsWith("wild-") && n.endsWith(".nbt"))
                    .map(n->n.substring(5,n.length()-4)).filter(WildListFiles::validName)
                    .sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(java.util.Comparator.naturalOrder())).toList();
        }
    }

    static boolean references(MinecraftServer server,String file) throws IOException {
        var tag=global(server);
        return tag!=null && !tag.getBoolean("Disabled") && tag.getList("Rules",10).stream()
                .anyMatch(value->file.equals(((CompoundTag)value).getString("File")));
    }

    public static Path directory(MinecraftServer server, boolean create) throws IOException {
        var root = server.getServerDirectory().toRealPath().resolve("SableLife-WildLists");
        if (create) Files.createDirectories(root);
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) || !root.toRealPath().equals(root))
            throw new IOException("Unsafe wild list directory");
        return root;
    }

    static CompoundTag global(MinecraftServer server) throws IOException {
        var root = directory(server, false);
        if (root == null || Files.notExists(root.resolve("global.nbt"), LinkOption.NOFOLLOW_LINKS)) return null;
        return read(root.resolve("global.nbt"));
    }

    static void publish(MinecraftServer server, CompoundTag expected, CompoundTag next) throws IOException {
        if (!java.util.Objects.equals(expected, global(server)))
            throw new IOException("Automatic preset changed on disk.");
        write(directory(server, true).resolve("global.nbt"), next, true);
    }

    public static void write(Path path, CompoundTag tag, boolean replace) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), ".wild-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                NbtIo.write(tag, out);
            }
            if (Files.size(temp) > MAX_BYTES) throw new IOException("Wild list exceeds size limit");
            if (replace) Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(temp, path);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static CompoundTag read(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) throw new NoSuchFileException(path.toString());
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_BYTES)
            throw new IOException("Invalid wild list file");
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)))) {
            var result = NbtIo.read(in, NbtAccounter.create(16L * 1024 * 1024));
            if (in.read() != -1) throw new IOException("Trailing data in wild list");
            return result;
        }
    }

}
