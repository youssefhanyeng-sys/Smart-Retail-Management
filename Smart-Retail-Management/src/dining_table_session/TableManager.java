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
        this(Path.of(System.getProperty("user.home"), "Library", "Application Support",
                "SmartCoffee", "table-availability.tsv"), Clock.systemUTC());
    }

    public TableManager(Path cameraFile, Clock clock) {
        this.cameraFile = Objects.requireNonNull(cameraFile);
        this.clock = Objects.requireNonNull(clock);
    }

    public enum CameraStatus {
        AVAILABLE, OCCUPIED, CHECKING
    }

    public record Availability(Map<Integer, CameraStatus> tables, boolean live) {
        public Availability {
            var sorted = new TreeMap<>(tables);
            if (!live) {
                sorted.replaceAll((number, status) -> CameraStatus.CHECKING);
            }
            tables = Collections.unmodifiableMap(sorted);
        }

        public long availableCount() {
            return tables.values().stream().filter(status -> status == CameraStatus.AVAILABLE).count();
        }
    }

    public Availability getAvailability() {
        try (BufferedReader reader = Files.newBufferedReader(cameraFile)) {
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
        } catch (IOException | IllegalArgumentException e) {
            return new Availability(Map.of(), false);
        }
    }

    public long getAvailableTableCount() {
        return getAvailability().availableCount();
    }
}
