package persistence;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Manages flat, versioned snapshot folders without writing the live snapshot pointer. */
public final class BackupManager {
    private static final String MANIFEST = "manifest.properties";
    private static final String HASH_PREFIX = "sha256.";
    private static final DateTimeFormatter TIMESTAMP = new DateTimeFormatterBuilder().appendInstant(9).toFormatter();
    private static final Pattern BACKUP_NAME = Pattern.compile(
            "backup-\\d{4}-\\d{2}-\\d{2}T\\d{2}-\\d{2}-\\d{2}\\.\\d{9}Z-[a-f0-9-]{36}-([a-f0-9]{64})");

    /** FileDataStore's reader must check the schema and rebuild a fresh state from this directory only. */
    @FunctionalInterface
    public interface SnapshotLoader {
        AppState loadSnapshot(Path directory) throws IOException;
    }

    private final Path dataDirectory;
    private final Path backupDirectory;
    private final SnapshotLoader loader;

    public BackupManager(Path dataDirectory, Path backupDirectory, SnapshotLoader loader) {
        this.dataDirectory = dataDirectory.toAbsolutePath().normalize();
        this.backupDirectory = backupDirectory.toAbsolutePath().normalize();
        this.loader = Objects.requireNonNull(loader);
        if (this.backupDirectory.equals(this.dataDirectory)
                || this.backupDirectory.startsWith(this.dataDirectory.resolve("snapshots"))) {
            throw new IllegalArgumentException("Backups must be separate from active snapshots");
        }
    }

    /** Copies the published files, never serializes a possibly edited in-memory state. */
    public Path createBackup(AppState committed) throws IOException {
        long version = committed.getVersion();
        if (version != publishedVersion()) throw new IOException("State is not the published version");
        Path source = dataDirectory.resolve("snapshots").resolve(Long.toString(version));
        if (verify(source) != version) throw new IOException("Published manifest version mismatch");
        String manifestHash = sha256(source.resolve(MANIFEST));

        Files.createDirectories(backupDirectory);
        Path staging = Files.createTempDirectory(backupDirectory, ".pending-");
        try {
            try (var files = Files.newDirectoryStream(source)) {
                for (Path file : files) {
                    requireFile(file);
                    Path target = staging.resolve(file.getFileName());
                    if (file.getFileName().toString().equals(SnapshotTables.Table.EMPLOYEES.file)) {
                        Files.createFile(target);
                        PrivateFile.restrict(target);
                        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
                             var out = Files.newOutputStream(target)) {
                            in.transferTo(out);
                        }
                    } else {
                        Files.copy(file, target, LinkOption.NOFOLLOW_LINKS);
                    }
                }
            }
            if (verify(staging) != version || !manifestHash.equals(sha256(staging.resolve(MANIFEST)))) {
                throw new IOException("Snapshot changed during backup");
            }
            loadCandidate(staging, version);
            if (version != publishedVersion()) throw new IOException("Published version changed during backup");
            String time = TIMESTAMP.format(Instant.now()).replace(':', '-');
            Path destination = backupDirectory.resolve("backup-" + time + "-" + UUID.randomUUID() + "-" + manifestHash);
            return Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException failure) {
            try {
                try (var files = Files.newDirectoryStream(staging)) {
                    for (Path file : files) Files.delete(file);
                }
                Files.delete(staging);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /**
     * Deletes the oldest backups so at most {@code keep} remain. Names start with a sortable
     * time stamp. Folders that are not managed backups are left alone.
     */
    public void pruneBackups(int keep) {
        if (Files.notExists(backupDirectory)) return;
        List<Path> backups = new ArrayList<>();
        try (var entries = Files.newDirectoryStream(backupDirectory, "backup-*")) {
            for (Path entry : entries)
                if (BACKUP_NAME.matcher(entry.getFileName().toString()).matches()
                        && Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) backups.add(entry);
        } catch (IOException unreadable) {
            return;
        }
        backups.sort(null);
        for (int i = 0; i < backups.size() - keep; i++) {
            try {
                FileDataStore.deleteFlat(backups.get(i));
            } catch (IOException busy) {
                // Try again after the next save.
            }
        }
    }

    /** Returns a candidate only. Owner confirmation and publication belong to the coordinator. */
    public AppState restoreBackup(Path backup) throws IOException {
        Path directory = backup.toAbsolutePath().normalize();
        if (!backupDirectory.equals(directory.getParent()) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Not a managed backup: " + directory);
        }
        var name = BACKUP_NAME.matcher(directory.getFileName().toString());
        if (!name.matches() || !name.group(1).equals(sha256(directory.resolve(MANIFEST)))) {
            throw new IOException("Invalid backup name or changed manifest: " + directory);
        }
        return loadCandidate(directory, verify(directory));
    }

    /** Oldest first. Incomplete, corrupt and incompatible backups remain on disk for diagnosis. */
    public List<Path> listBackups() throws IOException {
        List<Path> valid = new ArrayList<>();
        if (Files.notExists(backupDirectory)) return List.of();
        try (var entries = Files.newDirectoryStream(backupDirectory, "backup-*")) {
            for (Path entry : entries) {
                try {
                    restoreBackup(entry);
                    valid.add(entry);
                } catch (IOException invalid) {
                    // One unreadable backup must not prevent recovery from another.
                }
            }
        }
        valid.sort(null);
        return List.copyOf(valid);
    }

    private AppState loadCandidate(Path directory, long version) throws IOException {
        try {
            AppState state = loader.loadSnapshot(directory);
            if (state == null || state.getVersion() != version || !state.validateReferences()) {
                throw new IOException("Invalid state in " + directory);
            }
            return state;
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid record in " + directory, malformed);
        }
    }

    private long publishedVersion() throws IOException {
        return versionOf(readProperties(dataDirectory.resolve("current_snapshot.properties")));
    }

    private static long versionOf(Properties properties) throws IOException {
        try {
            long version = Long.parseLong(properties.getProperty("snapshotVersion"));
            if (version >= 0) return version;
        } catch (NumberFormatException invalid) {
            throw new IOException("Missing or invalid snapshotVersion", invalid);
        }
        throw new IOException("Negative snapshotVersion");
    }

    /** Each payload file must have exactly one matching sha256.<filename> entry. */
    static long verify(Path directory) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Missing snapshot directory: " + directory);
        }
        Properties manifest = readProperties(directory.resolve(MANIFEST));
        if (manifest.getProperty("schemaVersion", "").isBlank()) throw new IOException("Missing schemaVersion");
        Set<String> expected = new HashSet<>();
        for (String key : manifest.stringPropertyNames()) {
            if (key.startsWith(HASH_PREFIX)) expected.add(key.substring(HASH_PREFIX.length()));
        }
        if (expected.isEmpty()) throw new IOException("Missing file checksums");
        try (var files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.equals(MANIFEST)) continue;
                requireFile(file);
                if (!expected.remove(name) || !sha256(file).equalsIgnoreCase(manifest.getProperty(HASH_PREFIX + name))) {
                    throw new IOException("Unexpected file or checksum mismatch: " + name);
                }
            }
        }
        if (!expected.isEmpty()) throw new IOException("Missing snapshot files: " + expected);
        return versionOf(manifest);
    }

    private static void requireFile(Path file) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) throw new NoSuchFileException(file.toString());
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected regular file: " + file);
    }

    static Properties readProperties(Path file) throws IOException {
        requireFile(file);
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Malformed properties: " + file, malformed);
        }
        return properties;
    }

    static String sha256(Path file) throws IOException {
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
