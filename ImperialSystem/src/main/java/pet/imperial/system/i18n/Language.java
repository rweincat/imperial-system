package pet.imperial.system.i18n;

import java.util.Locale;
import java.util.Optional;

public enum Language {
    EN("en", "English"),
    KO("ko", "한국어");

    private final String code;
    private final String nativeName;

    Language(String code, String nativeName) {
        this.code = code;
        this.nativeName = nativeName;
    }

    public String getCode() {
        return code;
    }

    public String getNativeName() {
        return nativeName;
    }

    public static Optional<Language> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "en", "eng", "english", "영어" -> Optional.of(EN);
            case "ko", "kr", "kor", "korean", "한국어", "한글" -> Optional.of(KO);
            default -> Optional.empty();
        };
    }

    public static Language parseOrDefault(String raw, Language fallback) {
        return parse(raw).orElse(fallback);
    }
}
