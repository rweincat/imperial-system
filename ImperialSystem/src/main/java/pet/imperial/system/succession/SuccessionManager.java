package pet.imperial.system.succession;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.DatabaseManager;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.ImperialState.ThroneStatus;
import pet.imperial.system.database.model.ImperialState.VacancyReason;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.database.model.SuccessionRecord.SuccessionMethod;
import pet.imperial.system.history.ImperialHistoryManager;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.TimeUtil;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class SuccessionManager {

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final DatabaseManager databaseManager;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;
    private final ImperialHistoryManager historyManager;
    private final SuccessorSelector successorSelector;
    private final Logger logger;

    // Guards against duplicate death-event processing within a short window
    private final Set<UUID> activeDeathLocks = ConcurrentHashMap.newKeySet();

    public SuccessionManager(ImperialSystem plugin,
                             ConfigManager configManager,
                             DatabaseManager databaseManager,
                             PlayerRepository playerRepository,
                             ImperialRepository imperialRepository,
                             ImperialHistoryManager historyManager,
                             SuccessorSelector successorSelector) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.databaseManager = databaseManager;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
        this.historyManager = historyManager;
        this.successorSelector = successorSelector;
        this.logger = plugin.getLogger();
    }

    public void handleTsarDeath(UUID victimUuid, DeathCauseResolver.Resolution resolution, List<UUID> onlineSnapshot) {
        if (!configManager.isSuccessionEnabled()) {
            return;
        }
        if (!activeDeathLocks.add(victimUuid)) {
            logger.info("[Succession] Ignored duplicate Tsar death event for: " + victimUuid);
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                processTsarDeathAsync(victimUuid, resolution, onlineSnapshot);
            } finally {
                // Keep lock briefly (2 seconds) so secondary death hooks can't double-fire
                Bukkit.getScheduler().runTaskLaterAsynchronously(plugin,
                        () -> activeDeathLocks.remove(victimUuid), 40L);
            }
        });
    }

    private void processTsarDeathAsync(UUID victimUuid,
                                       DeathCauseResolver.Resolution resolution,
                                       List<UUID> onlineSnapshot) {
        ImperialState currentState = imperialRepository.getState();
        if (currentState.throneStatus() != ThroneStatus.OCCUPIED
                || currentState.currentTsarUuid() == null
                || !currentState.currentTsarUuid().equals(victimUuid)) {
            return;
        }

        long now = TimeUtil.nowEpochMillis();
        Optional<PlayerRecord> chosenOpt = Optional.empty();
        SuccessionMethod method;
        boolean killerUnverifiedNote = false;

        if (resolution.killedByPlayer() && resolution.killerPlayerUuid() != null) {
            Optional<PlayerRecord> killerOpt = playerRepository.findByUuid(resolution.killerPlayerUuid());
            boolean killerGuildOk = killerOpt.isPresent()
                    && killerOpt.get().verified()
                    && killerOpt.get().discordId() != null
                    && (plugin.getDiscordManager() == null
                    || !plugin.getDiscordManager().isReady()
                    || plugin.getDiscordManager().isGuildMember(killerOpt.get().discordId()));

            if (killerGuildOk) {
                chosenOpt = killerOpt;
                method = SuccessionMethod.PLAYER_KILL;
            } else {
                killerUnverifiedNote = true;
                chosenOpt = successorSelector.selectRandomOnlineCandidate(onlineSnapshot, victimUuid);
                method = SuccessionMethod.RANDOM_AFTER_KILLER_UNVERIFIED;
            }
        } else {
            chosenOpt = successorSelector.selectRandomOnlineCandidate(onlineSnapshot, victimUuid);
            method = SuccessionMethod.RANDOM_NON_PLAYER_DEATH;
        }

        final Optional<PlayerRecord> finalSuccessorOpt = chosenOpt;
        final SuccessionMethod finalMethod = method;
        final boolean finalKillerUnverified = killerUnverifiedNote;

        record Outcome(
                boolean processed,
                int previousGen,
                int newGen,
                PlayerRecord formerTsar,
                PlayerRecord newTsar,
                boolean vacant
        ) {
        }

        Outcome outcome = databaseManager.transaction(conn -> {
            ImperialState state = imperialRepository.getState(conn);
            if (state.throneStatus() != ThroneStatus.OCCUPIED
                    || state.currentTsarUuid() == null
                    || !state.currentTsarUuid().equals(victimUuid)) {
                return new Outcome(false, state.tsarGeneration(), state.tsarGeneration(), null, null, false);
            }

            PlayerRecord former = playerRepository.findByUuid(conn, victimUuid).orElse(null);
            playerRepository.updateRank(conn, victimUuid, configManager.getFormerTsarRank(), now);
            PlayerRecord updatedFormer = playerRepository.findByUuid(conn, victimUuid).orElse(former);

            if (finalSuccessorOpt.isEmpty()) {
                imperialRepository.updateThroneVacant(conn, VacancyReason.NO_CANDIDATE_AFTER_DEATH);
                historyManager.record(
                        conn,
                        state.tsarGeneration(),
                        victimUuid,
                        null,
                        resolution.causeDescription(),
                        finalMethod,
                        resolution.killerPlayerUuid(),
                        now,
                        finalKillerUnverified
                                ? I18n.text("Killer unverified; throne vacant due to no candidates", "처치자 미연동, 후보자 없음으로 공석")
                                : I18n.text("Throne vacant due to no eligible candidates", "후보자 없음으로 공석")
                );
                return new Outcome(true, state.tsarGeneration(), state.tsarGeneration(), updatedFormer, null, true);
            }

            PlayerRecord successor = finalSuccessorOpt.get();
            int nextGen = plugin.getRankManager().computeNextGeneration(state);
            playerRepository.updateRank(conn, successor.uuid(), Rank.TSAR, now);
            imperialRepository.updateThroneOccupied(conn, successor.uuid(), nextGen);

            String note = finalKillerUnverified
                    ? I18n.text("Random successor chosen because killer (" + resolution.killerPlayerName() + ") is unverified",
                            "처치자(" + resolution.killerPlayerName() + ") 미연동으로 무작위 후계자 선정")
                    : null;
            historyManager.record(
                    conn,
                    nextGen,
                    victimUuid,
                    successor.uuid(),
                    resolution.causeDescription(),
                    finalMethod,
                    resolution.killerPlayerUuid(),
                    now,
                    note
            );

            PlayerRecord updatedSuccessor = playerRepository.findByUuid(conn, successor.uuid()).orElse(successor);
            return new Outcome(true, state.tsarGeneration(), nextGen, updatedFormer, updatedSuccessor, false);
        });

        if (!outcome.processed()) {
            return;
        }

        // Sync former Tsar
        if (outcome.formerTsar() != null) {
            plugin.getRankEffectManager().applyRankEffects(outcome.formerTsar().uuid(), outcome.formerTsar().rank());
            if (plugin.getNametagManager() != null) {
                plugin.getNametagManager().updatePlayer(outcome.formerTsar().uuid());
            }
            if (plugin.getDiscordRoleManager() != null && outcome.formerTsar().discordId() != null) {
                plugin.getDiscordRoleManager().syncMemberRank(
                        outcome.formerTsar().discordId(), outcome.formerTsar().rank(), outcome.newGen());
            }
        }

        if (outcome.vacant()) {
            if (plugin.getDiscordAnnouncementManager() != null) {
                plugin.getDiscordAnnouncementManager().sendVacancyAnnouncement(
                        outcome.previousGen(), resolution.causeDescription(), finalKillerUnverified);
            }
        } else if (outcome.newTsar() != null) {
            PlayerRecord newTsar = outcome.newTsar();
            plugin.getRankEffectManager().applyRankEffects(newTsar.uuid(), Rank.TSAR);
            if (plugin.getNametagManager() != null) {
                plugin.getNametagManager().updatePlayer(newTsar.uuid());
            }
            if (plugin.getDiscordRoleManager() != null) {
                if (newTsar.discordId() != null) {
                    plugin.getDiscordRoleManager().syncMemberRank(newTsar.discordId(), Rank.TSAR, outcome.newGen());
                }
                plugin.getDiscordRoleManager().renameTsarRole(outcome.newGen());
            }
            if (plugin.getDiscordAnnouncementManager() != null) {
                plugin.getDiscordAnnouncementManager().sendSuccessionAnnouncement(
                        outcome.previousGen(),
                        outcome.newGen(),
                        newTsar,
                        resolution.causeDescription(),
                        finalMethod,
                        resolution.killerPlayerName()
                );
                plugin.getDiscordAnnouncementManager().sendTsarAppointedAnnouncement(
                        newTsar, outcome.newGen(), I18n.text("Imperial Succession", "왕위 계승"));
            }
            if (plugin.getLocationReporter() != null) {
                plugin.resetLocationSchedule();
                plugin.getLocationReporter().reportIfOnline(newTsar.uuid());
            }
        }

        if (plugin.getDiscordRegistryManager() != null && configManager.isRegistryUpdateImmediately()) {
            plugin.getDiscordRegistryManager().requestRefresh("succession");
        }
    }

    public void tryFillVacancyIfEligible(UUID joiningUuid) {
        if (!configManager.isSuccessionEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<UUID> onlineSnapshot = successorSelector.snapshotOnlinePlayerUuids();
            if (!onlineSnapshot.contains(joiningUuid)) {
                return;
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> fillVacancyAsync(onlineSnapshot));
        });
    }

    private void fillVacancyAsync(List<UUID> onlineSnapshot) {
        ImperialState state = imperialRepository.getState();
        if (state.throneStatus() != ThroneStatus.VACANT
                || state.vacancyReason() != VacancyReason.NO_CANDIDATE_AFTER_DEATH) {
            return;
        }

        Optional<PlayerRecord> chosenOpt = successorSelector.selectRandomOnlineCandidate(onlineSnapshot, null);
        if (chosenOpt.isEmpty()) {
            return;
        }

        long now = TimeUtil.nowEpochMillis();
        PlayerRecord candidate = chosenOpt.get();

        Integer appointedGen = databaseManager.transaction(conn -> {
            ImperialState latest = imperialRepository.getState(conn);
            if (latest.throneStatus() != ThroneStatus.VACANT
                    || latest.vacancyReason() != VacancyReason.NO_CANDIDATE_AFTER_DEATH) {
                return null;
            }
            int nextGen = plugin.getRankManager().computeNextGeneration(latest);
            playerRepository.updateRank(conn, candidate.uuid(), Rank.TSAR, now);
            imperialRepository.updateThroneOccupied(conn, candidate.uuid(), nextGen);
            historyManager.record(
                    conn,
                    nextGen,
                    null,
                    candidate.uuid(),
                    I18n.text("Vacancy filled (eligible player joined)", "공석 복구 (적격자 접속)"),
                    SuccessionMethod.VACANCY_FILLED_ON_JOIN,
                    null,
                    now,
                    I18n.text("Recovered from post-death vacancy", "사망 후 후보자 부족 공석 복구")
            );
            return nextGen;
        });

        if (appointedGen == null) {
            return;
        }

        PlayerRecord updated = playerRepository.findByUuid(candidate.uuid()).orElse(candidate);
        plugin.getRankEffectManager().applyRankEffects(updated.uuid(), Rank.TSAR);
        if (plugin.getNametagManager() != null) {
            plugin.getNametagManager().updatePlayer(updated.uuid());
        }
        if (plugin.getDiscordRoleManager() != null) {
            if (updated.discordId() != null) {
                plugin.getDiscordRoleManager().syncMemberRank(updated.discordId(), Rank.TSAR, appointedGen);
            }
            plugin.getDiscordRoleManager().renameTsarRole(appointedGen);
        }
        if (plugin.getDiscordAnnouncementManager() != null) {
            plugin.getDiscordAnnouncementManager().sendSuccessionAnnouncement(
                    appointedGen - 1, appointedGen, updated, I18n.text("Vacancy filled", "공석 복구"),
                    SuccessionMethod.VACANCY_FILLED_ON_JOIN, null);
        }
        if (plugin.getLocationReporter() != null) {
            plugin.resetLocationSchedule();
            plugin.getLocationReporter().reportIfOnline(updated.uuid());
        }
        if (plugin.getDiscordRegistryManager() != null && configManager.isRegistryUpdateImmediately()) {
            plugin.getDiscordRegistryManager().requestRefresh("vacancy-filled");
        }
    }

    public boolean isCurrentTsarOnline() {
        ImperialState state = imperialRepository.getState();
        if (state.currentTsarUuid() == null) {
            return false;
        }
        Player p = Bukkit.getPlayer(state.currentTsarUuid());
        return p != null && p.isOnline();
    }
}
