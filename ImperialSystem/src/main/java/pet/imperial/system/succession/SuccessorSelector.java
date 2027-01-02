package pet.imperial.system.succession;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.PlayerRecord;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class SuccessorSelector {

    private final ImperialSystem plugin;
    private final PlayerRepository playerRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public SuccessorSelector(ImperialSystem plugin, PlayerRepository playerRepository) {
        this.plugin = plugin;
        this.playerRepository = playerRepository;
    }

    /**
     * Collects eligible online player UUIDs on the main thread, then selects uniformly at random
     * among those verified in the database and present in the configured Discord guild.
     */
    public Optional<PlayerRecord> selectRandomOnlineCandidate(List<UUID> onlinePlayerUuids, UUID excludeUuid) {
        List<PlayerRecord> eligible = new ArrayList<>();
        for (UUID uuid : onlinePlayerUuids) {
            if (excludeUuid != null && excludeUuid.equals(uuid)) {
                continue;
            }
            Optional<PlayerRecord> recOpt = playerRepository.findByUuid(uuid);
            if (recOpt.isEmpty()) {
                continue;
            }
            PlayerRecord rec = recOpt.get();
            if (!rec.verified() || rec.discordId() == null || rec.discordId().isBlank()) {
                continue;
            }
            if (plugin.getDiscordManager() != null && plugin.getDiscordManager().isReady()) {
                if (!plugin.getDiscordManager().isGuildMember(rec.discordId())) {
                    continue;
                }
            }
            eligible.add(rec);
        }

        if (eligible.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(eligible.get(secureRandom.nextInt(eligible.size())));
    }

    public List<UUID> snapshotOnlinePlayerUuids() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("snapshotOnlinePlayerUuids must be called on the Paper main thread.");
        }
        List<UUID> list = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            list.add(player.getUniqueId());
        }
        return list;
    }
}
