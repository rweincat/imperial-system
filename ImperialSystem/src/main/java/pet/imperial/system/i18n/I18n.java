package pet.imperial.system.i18n;

import org.bukkit.World;
import pet.imperial.system.ranks.Rank;

/**
 * Runtime localization helper backed by the persisted server language in SQLite.
 * Defaults to English for fresh installs while migrated existing databases preserve Korean.
 */
public final class I18n {

    private static volatile Language current = Language.EN;

    private I18n() {
    }

    public static Language get() {
        return current;
    }

    public static void set(Language language) {
        current = language == null ? Language.EN : language;
    }

    public static boolean isKorean() {
        return current == Language.KO;
    }

    public static String text(String en, String ko) {
        return isKorean() ? ko : en;
    }

    public static String prefix() {
        return isKorean() ? "[제국] " : "[Imperial] ";
    }

    public static String rankName(Rank rank) {
        if (rank == null) {
            return text("None", "없음");
        }
        return switch (rank) {
            case TSAR -> isKorean() ? "차르" : "Tsar";
            case NOBLE -> isKorean() ? "귀족" : "Noble";
            case SUBJECT -> isKorean() ? "신민" : "Subject";
            case SERF -> isKorean() ? "농노" : "Serf";
        };
    }

    public static String tsarTitle(int generation) {
        int safeGen = Math.max(1, generation);
        return isKorean() ? "(" + safeGen + "대)차르" : "(Gen " + safeGen + ") Tsar";
    }

    public static String tsarOrdinal(int generation) {
        int safeGen = Math.max(1, generation);
        return isKorean() ? "제" + safeGen + "대 차르" : "Gen " + safeGen + " Tsar";
    }

    public static String rankTitle(Rank rank, int generation) {
        if (rank == Rank.TSAR) {
            return tsarTitle(generation);
        }
        return rankName(rank);
    }

    public static String dimensionName(World world) {
        if (world == null) {
            return text("Unknown", "알 수 없음");
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> isKorean() ? "오버월드" : "Overworld";
            case NETHER -> isKorean() ? "네더" : "Nether";
            case THE_END -> isKorean() ? "엔드" : "End";
            default -> world.getName();
        };
    }

    public static String capacityText(int currentCount, int max) {
        if (max < 0) {
            return isKorean() ? currentCount + "명 (무제한)" : currentCount + " (unlimited)";
        }
        return isKorean() ? currentCount + "/" + max + "명" : currentCount + "/" + max;
    }

    public static String none() {
        return text("None", "없음");
    }

    public static String unknown() {
        return text("Unknown", "알 수 없음");
    }
}
