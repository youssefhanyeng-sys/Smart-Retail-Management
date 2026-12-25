package dining_table_session;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public class TableManager {
    private static final long MAX_SNAPSHOT_AGE_MS = 3_000;
    private static final long MAX_FUTURE_SKEW_MS = 1_000;

    private final Path cameraFile;
    private final Clock clock;

    public TableManager() {
        this(defaultCameraFile(), Clock.systemUTC());
    }

    /** Resolves the shared TSV snapshot path for macOS (Joe's Table Camera), Windows, and Linux. */
    public static Path defaultCameraFile() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        Path home = Path.of(System.getProperty("user.home"));
        if (os.contains("mac")) {
            return home.resolve("Library").resolve("Application Support")
                    .resolve("SmartCoffee").resolve("table-availability.tsv");
        }
        if (os.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            Path base = (localAppData != null && !localAppData.isBlank())
                    ? Path.of(localAppData) : home.resolve("AppData").resolve("Local");
            return base.resolve("SmartCoffee").resolve("table-availability.tsv");
        }
        return home.resolve(".local").resolve("share")
                .resolve("SmartCoffee").resolve("table-availability.tsv");
    }

    public Path getCameraFile() {
        return cameraFile;
    }

    /**
     * Atomically writes a table-availability snapshot using Joe's TSV protocol
     * ({@code SMART_COFFEE_TABLES\t1\t<epoch_ms>\t<LIVE|CHECKING>}).
     */
    public void writeAvailability(Map<Integer, CameraStatus> tables, boolean live) throws IOException {
        Objects.requireNonNull(tables);
        Path parent = cameraFile.getParent();
        if (parent != null) Files.createDirectories(parent);
        StringBuilder content = new StringBuilder();
        content.append("SMART_COFFEE_TABLES\t1\t")
                .append(clock.millis()).append('\t')
                .append(live ? "LIVE" : "CHECKING").append('\n');
        TreeMap<Integer, CameraStatus> sorted = new TreeMap<>(tables);
        for (Map.Entry<Integer, CameraStatus> entry : sorted.entrySet()) {
            if (entry.getKey() == null || entry.getKey() <= 0 || entry.getValue() == null) continue;
            content.append(entry.getKey()).append('\t').append(entry.getValue().name()).append('\n');
        }
        Path temp = cameraFile.resolveSibling(cameraFile.getFileName() + ".tmp");
        Files.writeString(temp, content.toString(), java.nio.charset.StandardCharsets.UTF_8);
        try {
            Files.move(temp, cameraFile,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException fallback) {
            Files.move(temp, cameraFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public TableManager(Path cameraFile, Clock clock) {
        this.cameraFile = Objects.requireNonNull(cameraFile);
        this.clock = Objects.requireNonNull(clock);
    }

    public enum CameraStatus {
        AVAILABLE, OCCUPIED, CHECKING
    }

    public static class Availability {
        private final Map<Integer, CameraStatus> tables;
        private final boolean live;

        public Availability(Map<Integer, CameraStatus> tables, boolean live) {
            TreeMap<Integer, CameraStatus> sorted = new TreeMap<>(tables);
            if (!live) {
                for (Integer number : tables.keySet()) {
                    sorted.put(number, CameraStatus.CHECKING);
                }
            }
            tables = Collections.unmodifiableMap(sorted);
            this.tables = tables;
            this.live = live;
        }

        public Map<Integer, CameraStatus> getTables() {
            return tables;
        }

        public boolean isLive() {
            return live;
        }

        public long availableCount() {
            long count = 0;
            for (CameraStatus status : tables.values()) {
                if (status == CameraStatus.AVAILABLE) {
                    count++;
                }
            }
            return count;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof Availability)) {
                return false;
            }
            Availability other = (Availability) object;
            return Objects.equals(tables, other.tables)
                    && live == other.live;
        }

        @Override
        public int hashCode() {
            return Objects.hash(tables, live);
        }
    }

    public Availability getAvailability() {
        try {
            BufferedReader reader = Files.newBufferedReader(cameraFile);
            try {
                String firstLine = reader.readLine();
                String[] header = firstLine == null ? new String[0] : firstLine.split("\t", -1);
                if (header.length != 4 || !header[0].equals("SMART_COFFEE_TABLES") || !header[1].equals("1")
                        || (!header[3].equals("LIVE") && !header[3].equals("CHECKING"))) {
                    return new Availability(Map.of(), false);
                }

                long timestamp = Long.parseLong(header[2]);
                long now = clock.millis();
                boolean live = header[3].equals("LIVE")
                        && timestamp >= now - MAX_SNAPSHOT_AGE_MS && timestamp <= now + MAX_FUTURE_SKEW_MS;
                Map<Integer, CameraStatus> tables = new TreeMap<>();

                String line;
                while ((line = reader.readLine()) != null) {
                    String[] fields = line.split("\t", -1);
                    if (fields.length != 2) {
                        return new Availability(Map.of(), false);
                    }
                    int number = Integer.parseInt(fields[0]);
                    if (number <= 0 || tables.putIfAbsent(number, CameraStatus.valueOf(fields[1])) != null) {
                        return new Availability(Map.of(), false);
                    }
                }

                return new Availability(tables, live);
            } finally {
                reader.close();
            }
        } catch (IOException e) {
            return new Availability(Map.of(), false);
        } catch (IllegalArgumentException e) {
            return new Availability(Map.of(), false);
        }
    }

    public long getAvailableTableCount() {
        return getAvailability().availableCount();
    }
}
