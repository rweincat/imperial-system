package pet.imperial.system.database.model;

import java.util.UUID;

public record SuccessionRecord(
        long historyId,
        int generation,
        UUID previousTsarUuid,
        UUID newTsarUuid,
        String deathCause,
        SuccessionMethod successionMethod,
        UUID killerUuid,
        long createdAt,
        String notes
) {
    public enum SuccessionMethod {
        ADMIN_APPOINT,
        ADMIN_REMOVAL,
        PLAYER_KILL,
        RANDOM_AFTER_KILLER_UNVERIFIED,
        RANDOM_NON_PLAYER_DEATH,
        VACANCY_FILLED_ON_JOIN
    }
}
