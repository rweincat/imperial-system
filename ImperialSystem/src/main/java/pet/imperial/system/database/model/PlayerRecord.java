package pet.imperial.system.database.model;

import pet.imperial.system.ranks.Rank;

import java.util.UUID;

public record PlayerRecord(
        UUID uuid,
        String minecraftName,
        String discordId,
        Rank rank,
        boolean verified,
        long firstJoin,
        long lastJoin,
        long updatedAt
) {
}
