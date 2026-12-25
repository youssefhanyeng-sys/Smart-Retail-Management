package persistence;

import Setup.CoffeeShop;
import Setup.StoreSettings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

public class FileDataStore implements DataStore {
    private static final String SCHEMA = "4";
    private static final String MANIFEST = "manifest.properties";
    private static final String BUSINESS = "business.properties";
    private final Path dataDirectory;
    private final Path snapshots;
    private final Path pointer;
    private final CsvFileHandler csv = new CsvFileHandler();
    private final SettingsFileHandler settings = new SettingsFileHandler();
    private final BackupManager backups;

    public FileDataStore() {
        this(Path.of("data"));
    }

    public FileDataStore(Path dataDirectory) {
        this(dataDirectory, dataDirectory.resolve("backups"));
    }

    public FileDataStore(Path dataDirectory, Path backupDirectory) {
        this.dataDirectory = dataDirectory.toAbsolutePath().normalize();
        snapshots = this.dataDirectory.resolve("snapshots");
        pointer = this.dataDirectory.resolve("current_snapshot.properties");
        backups = new BackupManager(this.dataDirectory, backupDirectory, path -> loadSnapshot(path));
    }

    public BackupManager getBackupManager() {
        return backups;
    }

    /** The coordinator owns version increments. Never replace an already published version. */
    @Override
    public void save(AppState state) throws IOException {
        save(state, false);
    }

    /** Publish a complete initial store only if another launcher hasn't already created it. */
    public boolean saveIfAbsent(AppState state) throws IOException {
        return save(state, true);
    }

    private boolean save(AppState state, boolean initialOnly) throws IOException {
        Objects.requireNonNull(state);
        Files.createDirectories(snapshots);
        try {
            FileChannel channel = FileChannel.open(dataDirectory.resolve(".writer.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            try {
                FileLock lock = channel.tryLock();
                if (lock == null) throw new IOException("Another writer is saving");
                try {
                    return saveLocked(state, initialOnly);
                } finally {
                    lock.close();
                }
            } finally {
                channel.close();
            }
        } catch (RuntimeException failure) {
            throw new IOException("Could not save snapshot " + state.getVersion(), failure);
        }
    }

    /** Checks and publishes the state while this launcher holds the writer lock. */
    private boolean saveLocked(AppState state, boolean initialOnly) throws IOException {
        AppState previous = hasPublication() ? loadPublished() : null;
        if (initialOnly && previous != null) return false;
        if (previous != null && state.getVersion() <= previous.getVersion()) {
            throw new IOException("Snapshot version must advance beyond " + previous.getVersion());
        }
        if (!state.validateReferences()) throw new IOException("Invalid state");
        AppState candidate = state.createSnapshot();
        publish(candidate, previous);
        return true;
    }

    private void publish(AppState state, AppState previous) throws IOException {
        long version = state.getVersion();
        Path destination = snapshots.resolve(Long.toString(version));
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Snapshot directory already exists: " + destination);
        }
        Path staging = Files.createTempDirectory(snapshots, ".pending-");
        Path temporaryPointer = null;
        Path unpublished = staging;
        try {
            writeSnapshot(staging, state);
            AppState verified = loadSnapshot(staging);
            if (verified.getVersion() != version) throw new IOException("Incorrect staged version");
            if (previous != null) backups.createBackup(previous);

            Properties publication = new Properties();
            publication.setProperty("snapshotVersion", Long.toString(version));
            publication.setProperty("manifestHash", BackupManager.sha256(staging.resolve(MANIFEST)));
            temporaryPointer = Files.createTempFile(dataDirectory, ".pointer-", ".tmp");
            writeProperties(temporaryPointer, publication);
            Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE);
            unpublished = destination;
            Files.move(temporaryPointer, pointer, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            cleanUp(temporaryPointer, unpublished, failure);
            throw failure;
        } catch (RuntimeException failure) {
            cleanUp(temporaryPointer, unpublished, failure);
            throw failure;
        }
        pruneSnapshots(version);
        backups.pruneBackups(KEEP_BACKUPS);
    }

    /** Only removes the files created for a failed save. Never removes a committed snapshot. */
    private static void cleanUp(Path temporaryPointer, Path unpublished, Exception failure) {
        try {
            if (temporaryPointer != null) Files.deleteIfExists(temporaryPointer);
            deleteFlat(unpublished);
        } catch (IOException cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    /** Published snapshots kept besides backups; older ones are recoverable from backups/. */
    static final int KEEP_SNAPSHOTS = 3;
    /** Verified backups kept; each save adds one. */
    static final int KEEP_BACKUPS = 30;

    /**
     * Removes published snapshots older than the newest {@link #KEEP_SNAPSHOTS}. Only plain
     * numbered folders are touched; a failed delete is left for the next save.
     */
    private void pruneSnapshots(long current) {
        try {
            DirectoryStream<Path> entries = Files.newDirectoryStream(snapshots);
            try {
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    if (!name.matches("0|[1-9][0-9]{0,18}") || Long.parseLong(name) > current - KEEP_SNAPSHOTS) continue;
                    if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                    deleteFlat(entry);
                }
            } finally {
                entries.close();
            }
        } catch (IOException ignored) {
            // Pruning is housekeeping. The new snapshot is already published.
        } catch (RuntimeException ignored) {
            // Pruning is housekeeping. The new snapshot is already published.
        }
    }

    static void deleteFlat(Path directory) throws IOException {
        DirectoryStream<Path> files = Files.newDirectoryStream(directory);
        try {
            for (Path file : files) Files.delete(file);
        } finally {
            files.close();
        }
        Files.delete(directory);
    }

    private void writeSnapshot(Path directory, AppState state) throws IOException {
        Properties manifest = new Properties();
        manifest.setProperty("schemaVersion", SCHEMA);
        manifest.setProperty("snapshotVersion", Long.toString(state.getVersion()));
        CoffeeShop shop = state.getCoffeeShop();
        StoreSettings rules = shop == null ? null : shop.getSettings();
        Properties business = new Properties();
        business.setProperty("shopPresent", Boolean.toString(shop != null));
        business.setProperty("settingsPresent", Boolean.toString(rules != null));
        Path file = directory.resolve(BUSINESS);
        if (shop != null && shop.getBusinessId() != null) {
            business.setProperty("businessId", shop.getBusinessId());
            business.setProperty("name", shop.getName());
            business.setProperty("address", shop.getAddress());
            business.setProperty("phone", shop.getPhone());
            business.setProperty("email", shop.getEmail());
            business.setProperty("logoPath", shop.getLogoPath());
        }
        writeProperties(file, business);
        if (rules != null) settings.saveSettings(file, rules);
        manifest.setProperty("sha256." + BUSINESS, BackupManager.sha256(file));
        SnapshotWriter.encode(state).write(directory, csv, manifest);
        writeProperties(directory.resolve(MANIFEST), manifest);
    }

    private static void writeProperties(Path path, Properties properties) throws IOException {
        Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
        try {
            properties.store(writer, "Smart Coffee snapshot");
        } finally {
            writer.close();
        }
    }

    @Override
    public AppState load() throws IOException {
        if (!hasPublication()) throw new NoSuchFileException(pointer.toString());
        return loadPublished();
    }

    /** Load and validate just once when opening the coordinator. */
    @Override
    public AppState loadOrEmpty() throws IOException {
        return hasPublication() ? loadPublished() : new AppState();
    }

    private AppState loadPublished() throws IOException {
        try {
            Properties publication = BackupManager.readProperties(pointer);
            String version = publication.getProperty("snapshotVersion", "");
            if (!version.matches("0|[1-9][0-9]{0,18}")) throw new IOException("Invalid snapshot pointer");
            Path directory = snapshots.resolve(version);
            if (!BackupManager.sha256(directory.resolve(MANIFEST)).equals(publication.getProperty("manifestHash"))) {
                throw new IOException("Published manifest checksum mismatch");
            }
            AppState result = loadSnapshot(directory);
            if (!Long.toString(result.getVersion()).equals(version)) throw new IOException("Wrong published version");
            return result;
        } catch (NoSuchFileException missing) {
            throw new IOException("Published snapshot is incomplete", missing);
        }
    }

    private AppState loadSnapshot(Path directory) throws IOException {
        try {
            long version = BackupManager.verify(directory);
            Properties manifest = BackupManager.readProperties(directory.resolve(MANIFEST));
            String schema = manifest.getProperty("schemaVersion");
            boolean legacy = "1".equals(schema);
            if (schema == null || !schema.matches("[1-4]")) throw new IOException("Unsupported schema");
            // verify() checks every file against the manifest. Reject even checksummed
            // extensions we could silently discard on the next save.
            long fileCount = 0;
            for (String text : manifest.stringPropertyNames()) {
                if (text.startsWith("sha256.")) {
                    fileCount++;
                }
            }
            int expected = SnapshotTables.Table.countIn(Integer.parseInt(schema)) + 1 - (legacy ? 1 : 0);
            if (fileCount != expected) throw new IOException("Unexpected snapshot files");
            Path file = directory.resolve(BUSINESS);
            Properties business = BackupManager.readProperties(file);
            boolean shopPresent = flag(business, "shopPresent");
            boolean settingsPresent = flag(business, "settingsPresent");
            if (settingsPresent && !shopPresent) throw new IOException("Settings without a shop");
            CoffeeShop shop = shopPresent ? new CoffeeShop() : null;
            if (business.containsKey("businessId")) {
                if (!settingsPresent) throw new IOException("Shop details require settings");
                shop = new CoffeeShop(business.getProperty("businessId"), business.getProperty("name"),
                        business.getProperty("address"), business.getProperty("phone"),
                        business.getProperty("email"), business.getProperty("logoPath"),
                        settings.loadSettings(file));
            } else if (settingsPresent) {
                shop.setSettings(settings.loadSettings(file));
            }
            SnapshotTables tables = SnapshotTables.read(directory, csv, manifest);
            AppState state = new SnapshotReader(tables).decode(version);
            if (shop != null) state.setCoffeeShop(shop);
            if (!state.validateReferences()) throw new IOException("Broken references or balances");
            tables.verifyRoundTrip(SnapshotWriter.encode(state));
            return state;
        } catch (RuntimeException invalid) {
            throw new IOException("Cannot reconstruct snapshot " + directory, invalid);
        }
    }

    private static boolean flag(Properties values, String key) throws IOException {
        switch (values.getProperty(key, "")) {
            case "true":
                return true;
            case "false":
                return false;
            default:
                throw new IOException("Invalid " + key);
        }
    }

    private boolean hasPublication() throws IOException {
        if (!Files.notExists(pointer, LinkOption.NOFOLLOW_LINKS)) return true;
        if (!Files.notExists(snapshots)) {
            DirectoryStream<Path> entries = Files.newDirectoryStream(snapshots);
            try {
                for (Path entry : entries) {
                    if (!entry.getFileName().toString().startsWith(".pending-")) {
                        throw new IOException("Snapshot pointer missing from existing store");
                    }
                }
            } finally {
                entries.close();
            }
        }
        return false;
    }

    /** DataStore.exists has no checked exception: corruption must never trigger first-run setup. */
    @Override
    public boolean exists() {
        try {
            if (!hasPublication()) return false;
            loadPublished();
            return true;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public boolean validateFiles(Path snapshot) {
        try {
            loadSnapshot(snapshot);
            return true;
        } catch (IOException invalid) {
            return false;
        }
    }

    /** Returns an unpublished candidate. Owner approval is required before replacing live data. */
    public AppState recoverLastValidSnapshot() throws IOException {
        List<Path> valid = backups.listBackups();
        if (valid.isEmpty()) throw new IOException("No verified backup available");
        return backups.restoreBackup(valid.get(valid.size() - 1));
    }
}
