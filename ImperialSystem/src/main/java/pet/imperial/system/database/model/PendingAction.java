package pet.imperial.system.database.model;

public record PendingAction(
        long actionId,
        ActionType actionType,
        String payload,
        Status status,
        int retryCount,
        long createdAt,
        long updatedAt
) {
    public enum ActionType {
        SYNC_DISCORD_ROLE,
        RENAME_TSAR_ROLE,
        REFRESH_REGISTRY,
        SEND_ANNOUNCEMENT,
        SEND_SUCCESSION
    }

    public enum Status {
        PENDING,
        PROCESSING,
        COMPLETED,
        FAILED
    }
}
