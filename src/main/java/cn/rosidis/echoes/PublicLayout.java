package cn.rosidis.echoes;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;

/** One migration per plugin. No server API, shared class loader or cross-plugin startup order. */
final class PublicLayout {
    private static final String ID = "echoes-v1";
    private static final List<String> SOURCES = List.of("RosiEchoes");
    private static final List<String> PROTECTED = List.of();

    private record Entry(String from, String to, boolean tree) {}

    private static final List<Entry> ITEMS =
            List.of(new Entry("config.yml", "config/echoes.yml", false));

    private PublicLayout() {}

    static Path open(Path pluginDirectory) throws IOException {
        Path plugins = pluginDirectory.toAbsolutePath().normalize().getParent();
        Path home = plugins.resolve("rosidis/public");
        // Validate each component before creating descendants, including the shared parent.
        directory(plugins);
        directory(plugins.resolve("rosidis"));
        directory(home);
        Path state = home.resolve("system/migration");
        ensure(home, state);
        Path mutex = state.resolve(ID + ".lock");
        try (FileChannel channel = FileChannel.open(mutex, CREATE, WRITE, NOFOLLOW_LINKS);
                var lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Migration in progress: " + ID);
            Path done = state.resolve(ID + ".done");
            if (present(done)) {
                verifyReceipt(home, done);
                prepare(home);
                return home;
            }
            var plan = scan(plugins);
            prepare(home);
            String digest = "-";
            if (!plan.isEmpty() || present(home.resolve("backups").resolve(ID))) {
                Path backup = home.resolve("backups").resolve(ID);
                String manifest = manifest(plan);
                publishBackup(backup, plan, manifest);
                Path snapshot = backup.resolve("files");
                // Reject conflicts across the entire plan before publishing a single active file.
                for (var item : plan.entrySet()) {
                    Path copy = snapshot.resolve(item.getKey()),
                            target = home.resolve(item.getKey());
                    checkPath(snapshot, copy, false);
                    same(item.getValue(), copy);
                    checkPath(home, target, true);
                    if (present(target)) same(copy, target);
                }
                for (String key : plan.keySet()) {
                    Path copy = snapshot.resolve(key), target = home.resolve(key);
                    if (!present(target)) {
                        ensure(home, target.getParent());
                        try (var in = Files.newInputStream(copy, NOFOLLOW_LINKS)) {
                            install(target, in, state);
                        }
                    }
                    same(copy, target);
                }
                digest = hash(backup.resolve("SHA256SUMS"));
            }
            StringBuilder receipt = new StringBuilder(ID + "\n" + digest + "\n");
            for (String file : PROTECTED)
                if (present(home.resolve(file))) receipt.append(file).append('\n');
            writeNew(done, receipt.append("complete\n").toString());
            return home;
        }
    }

    static void prepare(Path home) throws IOException {
        directory(home);
        ensure(home, home.resolve("system"));

        directory(home.resolve("backups"));
        for (Entry item : ITEMS) {
            Path dest = home.resolve(item.to());
            ensure(home, item.tree() ? dest : dest.getParent());
            if (!item.tree() && present(dest)) regular(dest);
        }
    }

    private static void verifyReceipt(Path home, Path done) throws IOException {
        regular(done);
        if (Files.size(done) > 1024) throw new IOException("Invalid migration record: " + done);
        var lines = Files.readAllLines(done);
        if (lines.size() < 3
                || !"complete".equals(lines.getLast())
                || !ID.equals(lines.getFirst())
                || !lines.get(1).matches("-|[0-9a-f]{64}"))
            throw new IOException("Invalid migration record: " + done);
        for (String name : lines.subList(2, lines.size() - 1)) {
            if (!PROTECTED.contains(name)) throw new IOException("Unexpected path in " + done);
            checkPath(home, home.resolve(name), false);
        }
    }

    private static SortedMap<String, Path> scan(Path plugins) throws IOException {
        SortedMap<String, Path> plan = new TreeMap<>();
        Path previous = null;
        for (String name : SOURCES) {
            Path old = plugins.resolve(name);
            if (!present(old)) continue;
            folder(old);

            for (Entry item : ITEMS) {
                Path path = old.resolve(item.from());
                if (!checkPath(old, path, true)) continue;
                int before = plan.size();
                if (item.tree()) {
                    folder(path);
                    try (var paths = Files.walk(path)) {
                        for (var it = paths.iterator(); it.hasNext(); ) {
                            Path child = it.next();
                            if (Files.isDirectory(child, NOFOLLOW_LINKS)) continue;
                            String tail =
                                    path.relativize(child)
                                            .toString()
                                            .replace(File.separatorChar, '/');
                            add(plan, item.to() + "/" + tail, child);
                        }
                    } catch (UncheckedIOException ex) {
                        throw ex.getCause();
                    }
                } else add(plan, item.to(), path);
                if (before != plan.size()) {
                    if (previous != null && !previous.equals(old))
                        throw new IOException(
                                "Multiple legacy folders: " + previous + " and " + old);
                    previous = old;
                }
            }
        }
        return plan;
    }

    private static void add(Map<String, Path> plan, String name, Path from) throws IOException {
        regular(from);
        if (name.contains("\\")
                || name.contains(":")
                || name.chars().anyMatch(Character::isISOControl))
            throw new IOException("Invalid migration path: " + from);
        Path other = plan.putIfAbsent(name, from);
        if (other != null)
            throw new IOException("Conflicting legacy files: " + other + " and " + from);
    }

    private static String manifest(Map<String, Path> plan) throws IOException {
        var text = new StringBuilder();
        for (var e : plan.entrySet())
            text.append(hash(e.getValue())).append("  files/").append(e.getKey()).append('\n');
        return text.toString();
    }

    private static void publishBackup(Path backup, Map<String, Path> plan, String manifest)
            throws IOException {
        if (!present(backup)) {
            Path stage = Files.createTempDirectory(backup.getParent(), "." + ID + "-");
            Path files = Files.createDirectory(stage.resolve("files"));
            var snapshot = new TreeMap<String, Path>();
            for (var e : plan.entrySet()) {
                Path target = files.resolve(e.getKey());
                ensure(files, target.getParent());
                Files.copy(e.getValue(), target, NOFOLLOW_LINKS);
                regular(target);
                snapshot.put(e.getKey(), target);
            }
            if (!manifest.equals(manifest(snapshot)))
                throw new IOException("Source changed during backup: " + stage);
            Files.writeString(stage.resolve("SHA256SUMS"), manifest, CREATE_NEW);
            Files.move(stage, backup);
        }
        folder(backup);
        folder(backup.resolve("files"));
        Path sums = backup.resolve("SHA256SUMS");
        regular(sums);
        if (plan.isEmpty() || !Files.readString(sums).equals(manifest))
            throw new IOException("Backup does not match legacy files: " + backup);
    }

    private static void same(Path source, Path target) throws IOException {
        regular(source);
        regular(target);
        if (Files.mismatch(source, target) != -1)
            throw new IOException("Migration conflict: " + source + " and " + target);
    }

    private static String hash(Path file) throws IOException {
        try {
            var sha = MessageDigest.getInstance("SHA-256");
            try (var in = new DigestInputStream(Files.newInputStream(file, NOFOLLOW_LINKS), sha)) {
                in.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }
    }

    // Treat an unreadable path as an error, never as an empty installation.
    private static boolean present(Path p) throws IOException {
        try {
            var attrs = Files.readAttributes(p, BasicFileAttributes.class, NOFOLLOW_LINKS);
            if (attrs.isSymbolicLink()) throw new IOException("Symbolic link: " + p);
            return true;
        } catch (NoSuchFileException absent) {
            return false;
        }
    }

    private static void regular(Path file) throws IOException {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS))
            throw new IOException("Expected regular file: " + file);
    }

    private static void folder(Path dir) throws IOException {
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS))
            throw new IOException("Expected directory: " + dir);
    }

    private static void directory(Path dir) throws IOException {
        if (!present(dir)) {
            try {
                Files.createDirectory(dir);
            } catch (FileAlreadyExistsException concurrent) {
                /* recheck below */
            }
        }
        folder(dir);
    }

    private static void ensure(Path root, Path dir) throws IOException {
        Path step = root;
        for (Path part : root.relativize(dir)) directory(step = step.resolve(part));
    }

    private static boolean checkPath(Path root, Path file, boolean optional) throws IOException {
        Path step = root;
        for (Path part : root.relativize(file)) {
            step = step.resolve(part);
            if (!present(step)) {
                if (optional) return false;
                throw new IOException("Missing file or folder: " + step);
            }
            if (!step.equals(file)) folder(step);
        }
        if (!optional) regular(file);
        return true;
    }

    static void installDefault(Path file, InputStream resource) throws IOException {
        try (var in = resource) {
            if (present(file)) {
                regular(file);
                return;
            }
            if (in == null) throw new IOException("Missing default for " + file);
            install(file, in, file.getParent());
        }
    }

    private static void writeNew(Path file, String contents) throws IOException {
        try (var in =
                new ByteArrayInputStream(
                        contents.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            install(file, in, file.getParent());
        }
    }

    private static void install(Path file, InputStream in, Path scratch) throws IOException {
        Path temp = Files.createTempFile(scratch, "." + ID + "-", ".tmp");
        try {
            try (var out = Files.newOutputStream(temp, WRITE, NOFOLLOW_LINKS)) {
                in.transferTo(out);
            }
            // Never request REPLACE_EXISTING, even during recovery from an interrupted copy.
            Files.move(temp, file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
