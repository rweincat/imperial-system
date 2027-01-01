package pet.imperial.system.sync;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.ranks.Rank;

import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Reconciles external Discord roles and online Minecraft states against SQLite (single source of truth).
 */
public class SynchronizationManager {

    private final ImperialSystem plugin;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;
    private final Logger logger;

    public SynchronizationManager(ImperialSystem plugin,
                                  PlayerRepository playerRepository,
                                  ImperialRepository imperialRepository) {
        this.plugin = plugin;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
        this.logger = plugin.getLogger();
    }

    public void syncAllWithDiscord() {
        if (plugin.getDiscordManager() == null || !plugin.getDiscordManager().isReady()) {
            return;
        }
        ImperialState state = imperialRepository.getState();

        // Sync role colors first so Minecraft nametags receive accurate RGB values
        if (plugin.getRoleColorManager() != null) {
            plugin.getRoleColorManager().refreshAllColors(plugin.getDiscordManager().getGuild());
        }

        // Ensure Tsar role name matches current generation
        if (state.tsarGeneration() > 0 && plugin.getDiscordRoleManager() != null) {
            plugin.getDiscordRoleManager().renameTsarRole(state.tsarGeneration());
        }

        List<PlayerRecord> verifiedPlayers = playerRepository.findAllVerified();
        int synced = 0;
        for (PlayerRecord record : verifiedPlayers) {
            if (record.discordId() == null) {
                continue;
            }
            if (plugin.getDiscordRoleManager() != null) {
                plugin.getDiscordRoleManager().syncMemberRank(record.discordId(), record.rank(), state.tsarGeneration());
                synced++;
            }
        }
        logger.info("[Sync] Discord 역할과 DB 동기화 요청 완료: " + synced + "명");

        if (plugin.getNametagManager() != null) {
            plugin.getNametagManager().updateAllOnline();
        }
    }

    public void restoreOnlinePlayers() {
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                var uuid = player.getUniqueId();
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    Optional<PlayerRecord> recOpt = playerRepository.findByUuid(uuid);
                    recOpt.ifPresent(rec -> {
                        if (rec.verified()) {
                            plugin.getRankEffectManager().applyRankEffects(uuid, rec.rank());
                        }
                        if (plugin.getNametagManager() != null) {
                            plugin.getNametagManager().updatePlayer(uuid);
                        }
                    });
                });
            }
        });
    }

    public void enforceDbRankForDiscordMember(String discordId) {
        if (discordId == null || plugin.getDiscordRoleManager() == null) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Optional<PlayerRecord> recOpt = playerRepository.findByDiscordId(discordId);
            if (recOpt.isEmpty() || !recOpt.get().verified()) {
                plugin.getDiscordRoleManager().stripManagedRoles(discordId);
                return;
            }
            PlayerRecord rec = recOpt.get();
            Rank dbRank = rec.rank();
            int gen = imperialRepository.getState().tsarGeneration();
            plugin.getDiscordRoleManager().syncMemberRank(discordId, dbRank, gen);
        });
    }

    /**
     * Handles manual rank role additions in Discord:
     * - Unverified user: removes the added rank role(s).
     * - Tsar: accepts promotion, automatically demoting the previous Tsar to formerTsarRank.
     * - Noble / Serf: accepts if capacity allows; if full, strips the newly added role and restores DB rank.
     * - Subject: transitions the verified player to Subject (if Tsar, throne becomes vacant).
     */
    public void handleManualRoleAdd(String discordId, Rank addedRank) {
        if (discordId == null || addedRank == null || plugin.getDiscordRoleManager() == null) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Optional<PlayerRecord> recOpt = playerRepository.findByDiscordId(discordId);
            if (recOpt.isEmpty() || !recOpt.get().verified()) {
                plugin.getDiscordRoleManager().stripManagedRoles(discordId);
                logger.info("[Sync] 미연동 Discord 사용자(" + discordId + ")에게 수동 부여된 계급 역할(" + addedRank.getDisplayName() + ")을 회수했습니다.");
                return;
            }

            PlayerRecord rec = recOpt.get();
            String actor = "Discord 수동 역할 부여";
            var result = plugin.getRankManager().appointByDiscord(discordId, addedRank, actor);

            if (!result.success()) {
                // Capacity full (e.g., Noble/Serf max reached) -> remove newly added role & keep DB rank
                int gen = imperialRepository.getState().tsarGeneration();
                plugin.getDiscordRoleManager().syncMemberRank(discordId, rec.rank(), gen);
                logger.info("[Sync] 정원 초과/거부로 수동 부여 역할(" + addedRank.getDisplayName() + ") 회수: " + discordId + " (" + result.message() + ")");
                return;
            }

            if (result.unchanged()) {
                // Ensure no duplicate rank roles remain
                plugin.getDiscordRoleManager().syncMemberRank(discordId, result.newRank(), result.tsarGeneration());
                return;
            }

            if (plugin.getDiscordAnnouncementManager() != null) {
                if (result.newRank() == Rank.TSAR) {
                    plugin.getDiscordAnnouncementManager().sendTsarAppointedAnnouncement(
                            result.targetRecord(), result.tsarGeneration(), actor, result.displacedTsar());
                } else {
                    plugin.getDiscordAnnouncementManager().sendRankChangeAnnouncement(
                            result.targetRecord(), result.previousRank(), result.newRank(),
                            result.tsarGeneration(), "수동 역할 임명", actor, result.throneBecameVacant());
                }
            }
        });
    }
}
