package pet.imperial.system.ranks;

import pet.imperial.system.i18n.I18n;

import java.util.Locale;
import java.util.Optional;

public enum Rank {
    TSAR("Tsar", "Царь", 1, 1),
    NOBLE("Noble", "Дворяне", 2, 2),
    SUBJECT("Subject", "Подданные", 3, -1),
    SERF("Serf", "Крепостные", 4, 2);

    private final String defaultDisplayName;
    private final String russianName;
    private final int priority;
    private final int defaultMaxMembers;

    Rank(String defaultDisplayName, String russianName, int priority, int defaultMaxMembers) {
        this.defaultDisplayName = defaultDisplayName;
        this.russianName = russianName;
        this.priority = priority;
        this.defaultMaxMembers = defaultMaxMembers;
    }

    public String getDisplayName() {
        return I18n.rankName(this);
    }

    public String getDefaultDisplayName() {
        return defaultDisplayName;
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
