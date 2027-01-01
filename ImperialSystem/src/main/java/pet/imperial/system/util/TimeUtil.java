package pet.imperial.system.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class TimeUtil {

    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIME_ONLY_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private TimeUtil() {
    }

    public static long nowEpochMillis() {
        return System.currentTimeMillis();
    }

    public static String formatDateTime(long epochMillis, ZoneId zoneId) {
        return DATE_TIME_FORMAT.withZone(zoneId).format(Instant.ofEpochMilli(epochMillis));
    }

    public static String formatTimeOnly(long epochMillis, ZoneId zoneId) {
        return TIME_ONLY_FORMAT.withZone(zoneId).format(Instant.ofEpochMilli(epochMillis));
    }

    public static ZoneId safeZoneId(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.of("Asia/Seoul");
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (Exception ignored) {
            return ZoneId.of("Asia/Seoul");
        }
    }
}
