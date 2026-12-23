package cn.rosidis.echoes;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

class PublicLayoutTest {
    @TempDir Path plugins;

    Path home() {
        return plugins.resolve("rosidis/public");
    }

    Path open() throws IOException {
        return PublicLayout.open(plugins.resolve("RosiEchoes"));
    }

    Path old(String rel) throws IOException {
        return write(plugins.resolve("RosiEchoes").resolve(rel), "legacy\n");
    }

    Path write(Path path, String data) throws IOException {
        Files.createDirectories(path.getParent());
        return Files.writeString(path, data);
    }

    Path receipt() {
        return home().resolve("system/migration/echoes-v1.done");
    }

    Path target() {
        return home().resolve("config/echoes.yml");
    }

    Path backup() {
        return home().resolve("backups/echoes-v1");
    }

    @Test
    void cleanStartAndSafeDefault() throws Exception {
        assertEquals(home(), open());
        assertFalse(Files.exists(backup()));
        PublicLayout.installDefault(
                target(), new ByteArrayInputStream("new".getBytes(StandardCharsets.UTF_8)));
        old("config.yml");
        open();
        PublicLayout.installDefault(target(), new ByteArrayInputStream(new byte[0]));
        assertEquals("new", Files.readString(target()));
    }

    @Test
    void copiesOnceAndIgnoresUnrelatedFiles() throws Exception {
        Path legacy = old("config.yml");
        Path ignored = old("unrelated.dat");
        assertEquals(home(), open());
        assertEquals(-1L, Files.mismatch(legacy, target()));
        assertEquals("legacy\n", Files.readString(backup().resolve("files/config/echoes.yml")));
        String manifest = Files.readString(backup().resolve("SHA256SUMS"));
        assertTrue(manifest.matches("[a-f0-9]{64}  files/config/echoes.yml\n"));
        assertFalse(manifest.contains("unrelated"));
        assertTrue(Files.exists(ignored));
        Files.writeString(target(), "edited");
        Files.writeString(legacy, "old edit");
        open();
        assertEquals("edited", Files.readString(target()));
        assertEquals("legacy\n", Files.readString(backup().resolve("files/config/echoes.yml")));
    }

    @Test
    void conflictsStopBeforeCompletionAndCanResume() throws Exception {
        Path legacy = old("config.yml");
        write(target(), "changed");
        assertThrows(IOException.class, this::open);
        assertFalse(Files.exists(receipt()));
        assertEquals("changed", Files.readString(target()));
        assertEquals("legacy\n", Files.readString(legacy));
        Files.delete(target());
        open();
        assertEquals(-1L, Files.mismatch(legacy, target()));
        Files.delete(receipt());
        open();
        assertTrue(Files.isRegularFile(receipt()));
    }

    @Test
    void interruptedMigrationRejectsTamperedCopyAndSourceDrift() throws Exception {
        Path legacy = old("config.yml");
        open();
        Files.delete(receipt());
        Files.delete(target());
        Files.writeString(legacy, "new source");
        assertThrows(IOException.class, this::open);
        Files.writeString(legacy, "legacy\n");
        Files.writeString(backup().resolve("files/config/echoes.yml"), "bad data");
        assertThrows(IOException.class, this::open);
        assertFalse(Files.exists(target()));
        assertFalse(Files.exists(receipt()));
    }

    @Test
    void rejectsBrokenReceipt() throws Exception {
        open();
        Files.writeString(receipt(), "");
        assertThrows(IOException.class, this::open);
    }

    @Test
    void doesNotFollowLinks() throws Exception {
        Path source = old("config.yml"), other = old("other.yml");
        Files.delete(source);
        try {
            Files.createSymbolicLink(source, other);
        } catch (UnsupportedOperationException | FileSystemException e) {
            org.junit.jupiter.api.Assumptions.abort("Symbolic links unavailable");
        }
        assertThrows(IOException.class, this::open);
        Files.delete(source);
        old("config.yml");
        open();
        Files.delete(target());
        Files.createSymbolicLink(target(), other);
        assertThrows(IOException.class, this::open);
    }

    @Test
    void onlyMovesConfiguration() throws Exception {
        old("config.yml");
        old("points.dat");
        write(plugins.resolve("rosidis/public/config/codex.yml"), "other module");
        open();
        assertEquals("other module", Files.readString(home().resolve("config/codex.yml")));
        assertFalse(Files.exists(home().resolve("points.dat")));
        assertEquals(1, Files.readAllLines(backup().resolve("SHA256SUMS")).size());
    }
}
