package pet.imperial.system.ranks;

import java.util.Locale;
import java.util.Optional;

public enum Rank {
    TSAR("차르", "Царь", 1, 1),
    NOBLE("귀족", "Дворяне", 2, 2),
    SUBJECT("신민", "Подданные", 3, -1),
    SERF("농노", "Крепостные", 4, 2);

    private final String displayName;
    private final String russianName;
    private final int priority;
    private final int defaultMaxMembers;

    Rank(String displayName, String russianName, int priority, int defaultMaxMembers) {
        this.displayName = displayName;
        this.russianName = russianName;
        this.priority = priority;
        this.defaultMaxMembers = defaultMaxMembers;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRussianName() {
        return russianName;
    }

    public int getPriority() {
        return priority;
    }

    public int getDefaultMaxMembers() {
        return defaultMaxMembers;
    }

    public String getConfigKey() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Rank> fromKoreanOrCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        return switch (trimmed.toUpperCase(Locale.ROOT)) {
            case "TSAR", "차르" -> Optional.of(TSAR);
            case "NOBLE", "귀족" -> Optional.of(NOBLE);
            case "SUBJECT", "신민" -> Optional.of(SUBJECT);
            case "SERF", "농노" -> Optional.of(SERF);
            default -> Optional.empty();
        };
    }

    public static Rank parseOrDefault(String raw, Rank fallback) {
        return fromKoreanOrCode(raw).orElse(fallback);
    }
}
