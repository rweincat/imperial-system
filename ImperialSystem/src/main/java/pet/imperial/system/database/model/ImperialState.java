package pet.imperial.system.database.model;

import java.util.UUID;

public record ImperialState(
        UUID currentTsarUuid,
        int tsarGeneration,
        ThroneStatus throneStatus,
        VacancyReason vacancyReason,
        String registryChannelId,
        String registryMessageId,
        long lastLocationReport
) {
    public enum ThroneStatus {
        OCCUPIED,
        VACANT
    }

    public enum VacancyReason {
        NONE,
        NO_CANDIDATE_AFTER_DEATH,
        ADMIN_REMOVAL
    }

    public static ImperialState initial(int firstGeneration) {
        return new ImperialState(null, Math.max(0, firstGeneration - 1), ThroneStatus.VACANT, VacancyReason.NONE, null, null, 0L);
    }
}
