package pet.imperial.system.ranks;

import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.DatabaseManager;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.ImperialState.VacancyReason;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.database.model.SuccessionRecord.SuccessionMethod;
import pet.imperial.system.history.ImperialHistoryManager;
import pet.imperial.system.util.TimeUtil;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

public class RankManager {

    public record RankChangeResult(
            boolean success,
            boolean unchanged,
            String message,
            Rank previousRank,
            Rank newRank,
            PlayerRecord targetRecord,
            PlayerRecord displacedTsar,
            int tsarGeneration,
            boolean throneBecameVacant
    ) {
        public static RankChangeResult failure(String message) {
            return new RankChangeResult(false, false, message, null, null, null, null, 0, false);
        }
    }

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final DatabaseManager databaseManager;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;
    private final RankCapacityManager capacityManager;
    private final RankEffectManager effectManager;
    private final ImperialHistoryManager historyManager;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Logger logger;

    public RankManager(ImperialSystem plugin,
                       ConfigManager configManager,
                       DatabaseManager databaseManager,
                       PlayerRepository playerRepository,
                       ImperialRepository imperialRepository,
                       RankCapacityManager capacityManager,
                       RankEffectManager effectManager,
                       ImperialHistoryManager historyManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.databaseManager = databaseManager;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
        this.capacityManager = capacityManager;
        this.effectManager = effectManager;
        this.historyManager = historyManager;
        this.logger = plugin.getLogger();
    }

    public RankChangeResult appointByDiscord(String targetDiscordId, Rank newRank, String actorTag) {
        long now = TimeUtil.nowEpochMillis();
        RankChangeResult result = databaseManager.transaction(conn -> {
            Optional<PlayerRecord> targetOpt = playerRepository.findByDiscordId(conn, targetDiscordId);
            if (targetOpt.isEmpty() || !targetOpt.get().verified()) {
                return RankChangeResult.failure("대상 사용자의 Minecraft 계정이 연동되어 있지 않습니다.");
            }
            PlayerRecord target = targetOpt.get();
            Rank oldRank = target.rank();
            ImperialState state = imperialRepository.getState(conn);

            if (newRank == Rank.TSAR) {
                if (oldRank == Rank.TSAR && target.uuid().equals(state.currentTsarUuid())) {
                    return new RankChangeResult(true, true,
                            target.minecraftName() + "님은 이미 현재 차르입니다. 세대 번호는 유지됩니다.",
                            oldRank, Rank.TSAR, target, null, state.tsarGeneration(), false);
                }

                PlayerRecord displaced = null;
                if (state.currentTsarUuid() != null && !state.currentTsarUuid().equals(target.uuid())) {
                    Optional<PlayerRecord> prevOpt = playerRepository.findByUuid(conn, state.currentTsarUuid());
                    if (prevOpt.isPresent()) {
                        displaced = prevOpt.get();
                        playerRepository.updateRank(conn, displaced.uuid(), configManager.getFormerTsarRank(), now);
                    }
                }

                int nextGen = computeNextGeneration(state);
                playerRepository.updateRank(conn, target.uuid(), Rank.TSAR, now);
                imperialRepository.updateThroneOccupied(conn, target.uuid(), nextGen);
                historyManager.record(
                        conn,
                        nextGen,
                        displaced != null ? displaced.uuid() : null,
                        target.uuid(),
                        "관리자 임명",
                        SuccessionMethod.ADMIN_APPOINT,
                        null,
                        now,
                        "임명자: " + actorTag
                );

                PlayerRecord updatedTarget = playerRepository.findByUuid(conn, target.uuid()).orElseThrow();
                PlayerRecord updatedDisplaced = displaced == null ? null : playerRepository.findByUuid(conn, displaced.uuid()).orElse(null);
                return new RankChangeResult(true, false,
                        updatedTarget.minecraftName() + "님이 제" + nextGen + "대 차르로 임명되었습니다.",
                        oldRank, Rank.TSAR, updatedTarget, updatedDisplaced, nextGen, false);
            }

            if (oldRank == newRank) {
                return new RankChangeResult(true, true,
                        target.minecraftName() + "님은 이미 " + newRank.getDisplayName() + " 계급입니다.",
                        oldRank, newRank, target, null, state.tsarGeneration(), false);
            }

            if (!capacityManager.hasCapacity(conn, newRank, target.uuid(), oldRank)) {
                int max = capacityManager.getMaxMembers(newRank);
                return RankChangeResult.failure(newRank.getDisplayName() + " 계급의 정원(" + max + "명)이 가득 찼습니다.");
            }

            boolean becameVacant = false;
            if (oldRank == Rank.TSAR && target.uuid().equals(state.currentTsarUuid())) {
                imperialRepository.updateThroneVacant(conn, VacancyReason.ADMIN_REMOVAL);
                historyManager.record(
                        conn,
                        state.tsarGeneration(),
                        target.uuid(),
                        null,
                        "관리자 계급 변경",
                        SuccessionMethod.ADMIN_REMOVAL,
                        null,
                        now,
                        "변경자: " + actorTag + ", 변경 계급: " + newRank.name()
                );
                becameVacant = true;
            }

            playerRepository.updateRank(conn, target.uuid(), newRank, now);
            PlayerRecord updatedTarget = playerRepository.findByUuid(conn, target.uuid()).orElseThrow();
            return new RankChangeResult(true, false,
                    updatedTarget.minecraftName() + "님의 계급이 " + newRank.getDisplayName() + "(으)로 변경되었습니다.",
                    oldRank, newRank, updatedTarget, null, state.tsarGeneration(), becameVacant);
        });

        if (result.success() && !result.unchanged()) {
            String warn = applyPostChangeSideEffects(result, actorTag);
            if (warn != null) {
                return new RankChangeResult(true, false, result.message() + "\n⚠️ Discord 역할 지급 실패: " + warn,
                        result.previousRank(), result.newRank(), result.targetRecord(), result.displacedTsar(),
                        result.tsarGeneration(), result.throneBecameVacant());
            }
        }
        return result;
    }

    public RankChangeResult appointRandomTsar(String actorTag) {
        List<PlayerRecord> verifiedAll = playerRepository.findAllVerified();
        List<PlayerRecord> guildEligible = new ArrayList<>();
        for (PlayerRecord rec : verifiedAll) {
            if (!rec.verified() || rec.discordId() == null || rec.discordId().isBlank()) {
                continue;
            }
            if (plugin.getDiscordManager() != null && plugin.getDiscordManager().isReady()) {
                if (!plugin.getDiscordManager().isGuildMember(rec.discordId())) {
                    continue;
                }
            }
            guildEligible.add(rec);
        }

        if (guildEligible.isEmpty()) {
            return RankChangeResult.failure("무작위로 선출할 인증된 플레이어가 없습니다.");
        }

        long now = TimeUtil.nowEpochMillis();
        RankChangeResult result = databaseManager.transaction(conn -> {
            ImperialState state = imperialRepository.getState(conn);
            UUID currentTsarUuid = state.currentTsarUuid();

            List<PlayerRecord> pool = new ArrayList<>();
            for (PlayerRecord rec : guildEligible) {
                if (currentTsarUuid != null && currentTsarUuid.equals(rec.uuid())) {
                    continue;
                }
                Optional<PlayerRecord> fresh = playerRepository.findByUuid(conn, rec.uuid());
                if (fresh.isPresent() && fresh.get().verified() && fresh.get().discordId() != null) {
                    pool.add(fresh.get());
                }
            }

            if (pool.isEmpty()) {
                String msg = currentTsarUuid != null
                        ? "기존 차르를 제외하고 선출할 다른 인증된 플레이어가 없습니다."
                        : "무작위로 선출할 인증된 플레이어가 없습니다.";
                return RankChangeResult.failure(msg);
            }

            PlayerRecord target = pool.get(secureRandom.nextInt(pool.size()));
            Rank oldRank = target.rank();

            PlayerRecord displaced = null;
            if (currentTsarUuid != null) {
                Optional<PlayerRecord> prevOpt = playerRepository.findByUuid(conn, currentTsarUuid);
                if (prevOpt.isPresent()) {
                    displaced = prevOpt.get();
                    playerRepository.updateRank(conn, displaced.uuid(), configManager.getFormerTsarRank(), now);
                }
            }

            int nextGen = computeNextGeneration(state);
            playerRepository.updateRank(conn, target.uuid(), Rank.TSAR, now);
            imperialRepository.updateThroneOccupied(conn, target.uuid(), nextGen);
            historyManager.record(
                    conn,
                    nextGen,
                    displaced != null ? displaced.uuid() : null,
                    target.uuid(),
                    "관리자 무작위 임명",
                    SuccessionMethod.ADMIN_APPOINT,
                    null,
                    now,
                    "임명자: " + actorTag
            );

            PlayerRecord updatedTarget = playerRepository.findByUuid(conn, target.uuid()).orElseThrow();
            PlayerRecord updatedDisplaced = displaced == null ? null : playerRepository.findByUuid(conn, displaced.uuid()).orElse(null);
            return new RankChangeResult(true, false,
                    updatedTarget.minecraftName() + "님이 무작위로 제" + nextGen + "대 차르에 임명되었습니다.",
                    oldRank, Rank.TSAR, updatedTarget, updatedDisplaced, nextGen, false);
        });

        if (result.success() && !result.unchanged()) {
            String warn = applyPostChangeSideEffects(result, actorTag);
            if (warn != null) {
                return new RankChangeResult(true, false, result.message() + "\n⚠️ Discord 역할 지급 실패: " + warn,
                        result.previousRank(), result.newRank(), result.targetRecord(), result.displacedTsar(),
                        result.tsarGeneration(), result.throneBecameVacant());
            }
        }
        return result;
    }

    public RankChangeResult revokeByDiscord(String targetDiscordId, Rank expectedRank, String actorTag) {
        if (expectedRank == Rank.SUBJECT) {
            return RankChangeResult.failure("신민은 기본 계급이므로 박탈할 수 없습니다. 다른 계급으로 변경하려면 `!임명`을 사용하세요.");
        }

        long now = TimeUtil.nowEpochMillis();
        RankChangeResult result = databaseManager.transaction(conn -> {
            Optional<PlayerRecord> targetOpt = playerRepository.findByDiscordId(conn, targetDiscordId);
            if (targetOpt.isEmpty() || !targetOpt.get().verified()) {
                return RankChangeResult.failure("대상 사용자의 Minecraft 계정이 연동되어 있지 않습니다.");
            }
            PlayerRecord target = targetOpt.get();
            if (target.rank() != expectedRank) {
                return RankChangeResult.failure(
                        target.minecraftName() + "님의 현재 계급은 " + target.rank().getDisplayName()
                                + "이므로 " + expectedRank.getDisplayName() + " 계급을 박탈할 수 없습니다."
                );
            }

            ImperialState state = imperialRepository.getState(conn);
            Rank fallback = configManager.getFormerTsarRank();
            boolean becameVacant = false;

            if (expectedRank == Rank.TSAR) {
                imperialRepository.updateThroneVacant(conn, VacancyReason.ADMIN_REMOVAL);
                historyManager.record(
                        conn,
                        state.tsarGeneration(),
                        target.uuid(),
                        null,
                        "관리자 박탈",
                        SuccessionMethod.ADMIN_REMOVAL,
                        null,
                        now,
                        "박탈자: " + actorTag
                );
                becameVacant = true;
            }

            playerRepository.updateRank(conn, target.uuid(), fallback, now);
            PlayerRecord updatedTarget = playerRepository.findByUuid(conn, target.uuid()).orElseThrow();
            String msg = expectedRank == Rank.TSAR
                    ? updatedTarget.minecraftName() + "님의 차르 계급이 박탈되었습니다. 왕위는 공석으로 유지됩니다."
                    : updatedTarget.minecraftName() + "님의 " + expectedRank.getDisplayName() + " 계급이 박탈되어 " + fallback.getDisplayName() + "(으)로 변경되었습니다.";
            return new RankChangeResult(true, false, msg, expectedRank, fallback, updatedTarget, null, state.tsarGeneration(), becameVacant);
        });

        if (result.success() && !result.unchanged()) {
            String warn = applyPostChangeSideEffects(result, actorTag);
            if (warn != null) {
                return new RankChangeResult(true, false, result.message() + "\n⚠️ Discord 역할 지급 실패: " + warn,
                        result.previousRank(), result.newRank(), result.targetRecord(), result.displacedTsar(),
                        result.tsarGeneration(), result.throneBecameVacant());
            }
        }
        return result;
    }

    public int computeNextGeneration(ImperialState state) {
        if (state.tsarGeneration() < configManager.getFirstGeneration()) {
            return configManager.getFirstGeneration();
        }
        return configManager.isIncrementOnEveryNewTsar()
                ? state.tsarGeneration() + 1
                : state.tsarGeneration();
    }

    public String applyPostChangeSideEffects(RankChangeResult result, String actorTag) {
        String roleWarning = null;
        try {
            if (result.displacedTsar() != null) {
                PlayerRecord displaced = result.displacedTsar();
                effectManager.applyRankEffects(displaced.uuid(), displaced.rank());
                if (plugin.getNametagManager() != null) {
                    plugin.getNametagManager().updatePlayer(displaced.uuid());
                }
                if (plugin.getDiscordRoleManager() != null && displaced.discordId() != null) {
                    var displacedRes = plugin.getDiscordRoleManager().syncMemberRank(
                            displaced.discordId(), displaced.rank(), result.tsarGeneration());
                    if (!displacedRes.success()) {
                        roleWarning = displacedRes.errorMessage();
                    }
                }
            }

            PlayerRecord target = result.targetRecord();
            if (target != null) {
                effectManager.applyRankEffects(target.uuid(), target.rank());
                if (plugin.getNametagManager() != null) {
                    plugin.getNametagManager().updatePlayer(target.uuid());
                }
                if (plugin.getDiscordRoleManager() != null && target.discordId() != null) {
                    var targetRes = plugin.getDiscordRoleManager().syncMemberRank(
                            target.discordId(), target.rank(), result.tsarGeneration());
                    if (!targetRes.success()) {
                        roleWarning = targetRes.errorMessage();
                    }
                }
            }

            if (result.newRank() == Rank.TSAR && plugin.getDiscordRoleManager() != null) {
                plugin.getDiscordRoleManager().renameTsarRole(result.tsarGeneration());
            }

            if (result.newRank() == Rank.TSAR) {
                plugin.resetLocationSchedule();
                if (target != null && plugin.getLocationReporter() != null) {
                    plugin.getLocationReporter().reportIfOnline(target.uuid());
                }
            }

            if (plugin.getDiscordRegistryManager() != null && configManager.isRegistryUpdateImmediately()) {
                plugin.getDiscordRegistryManager().requestRefresh("rank-change:" + actorTag);
            }
        } catch (Exception ex) {
            logger.warning("[Rank] 계급 변경 후 부가 동기화 처리 중 예외: " + ex.getMessage());
        }
        return roleWarning;
    }
}
