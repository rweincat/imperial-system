package pet.imperial.system.database.model;

import java.util.UUID;

public record VerificationCode(
        UUID uuid,
        String codeHash,
        String salt,
        long expiresAt,
        Long usedAt,
        int attemptCount
) {
    public boolean isUsed() {
        return usedAt != null && usedAt > 0;
    }

    public boolean isExpired(long nowMillis) {
        return expiresAt <= nowMillis;
    }
}
