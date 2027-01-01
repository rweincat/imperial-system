package pet.imperial.system.ranks;

import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.PlayerRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

public class RankCapacityManager {

    private final ConfigManager configManager;
    private final PlayerRepository playerRepository;

    public RankCapacityManager(ConfigManager configManager, PlayerRepository playerRepository) {
        this.configManager = configManager;
        this.playerRepository = playerRepository;
    }

    public int getMaxMembers(Rank rank) {
        return configManager.getMaxMembers(rank);
    }

    public boolean hasCapacity(Connection conn, Rank targetRank, UUID targetUuid, Rank currentRank) throws SQLException {
        // Tsar replaces previous Tsar automatically, and Subject is unlimited.
        if (targetRank == Rank.TSAR) {
            return true;
        }
        int max = getMaxMembers(targetRank);
        if (max < 0) {
            return true;
        }
        if (currentRank == targetRank) {
            return true;
        }
        int count = playerRepository.countVerifiedByRank(conn, targetRank);
        return count < max;
    }

    public String describeCapacity(Rank rank, int currentCount) {
        int max = getMaxMembers(rank);
        if (max < 0) {
            return currentCount + "명 (무제한)";
        }
        return currentCount + "/" + max + "명";
    }
}
