package pet.imperial.system.verification;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.DatabaseManager;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.VerificationRepository;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.database.model.VerificationCode;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.MessageFormatter;
import pet.imperial.system.util.TimeUtil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class VerificationManager {

    public record IssueResult(boolean success, String codeOrError, int expirationMinutes) {
    }

    public record VerifyResult(boolean success, String message, PlayerRecord linkedPlayer) {
        public static VerifyResult fail(String message) {
            return new VerifyResult(false, message, null);
        }
    }

    private record OnlinePlayerSnapshot(UUID uuid, String name) {
    }

    private static class RateLimitState {
        int failedAttempts;
        long lockedUntil;
    }

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final DatabaseManager databaseManager;
    private final PlayerRepository playerRepository;
    private final VerificationRepository verificationRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, RateLimitState> discordRateLimits = new ConcurrentHashMap<>();
    private final Logger logger;

    public VerificationManager(ImperialSystem plugin,
                               ConfigManager configManager,
                               DatabaseManager databaseManager,
                               PlayerRepository playerRepository,
                               VerificationRepository verificationRepository) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.databaseManager = databaseManager;
        this.playerRepository = playerRepository;
        this.verificationRepository = verificationRepository;
        this.logger = plugin.getLogger();
    }

    public IssueResult issueCode(UUID uuid, String minecraftName) {
        if (!configManager.isVerificationEnabled()) {
            return new IssueResult(false, "현재 계정 인증 기능이 비활성화되어 있습니다.", 0);
        }

        long now = TimeUtil.nowEpochMillis();
        PlayerRecord record = playerRepository.upsertJoin(uuid, minecraftName, now);
        if (record.verified() && record.discordId() != null) {
            return new IssueResult(false, "이미 Discord 계정과 연동이 완료된 계정입니다.", 0);
        }

        String rawCode = String.format("%06d", secureRandom.nextInt(1_000_000));
        byte[] saltBytes = new byte[16];
        secureRandom.nextBytes(saltBytes);
        String salt = Base64.getEncoder().encodeToString(saltBytes);
        String hash = sha256Hex(salt + ":" + rawCode);

        int expirationMinutes = configManager.getCodeExpirationMinutes();
        long expiresAt = now + (expirationMinutes * 60_000L);

        // Save replaces any existing active code for this UUID. Never log rawCode!
        verificationRepository.saveCode(uuid, hash, salt, expiresAt);
        return new IssueResult(true, rawCode, expirationMinutes);
    }

    public VerifyResult verifyFromDiscord(String discordId, String minecraftName, String rawCodeInput) {
        if (!configManager.isVerificationEnabled()) {
            return VerifyResult.fail("현재 계정 인증 기능이 비활성화되어 있습니다.");
        }
        if (rawCodeInput == null || !rawCodeInput.matches("\\d{6,}")) {
            return VerifyResult.fail("인증 코드는 6자리 이상의 숫자여야 합니다.");
        }

        long now = TimeUtil.nowEpochMillis();
        if (isLockedOut(discordId, now)) {
            return VerifyResult.fail("인증 실패 횟수를 초과하여 잠시 제한되었습니다. 잠시 후 다시 시도해주세요.");
        }

        VerifyResult result = databaseManager.transaction(conn -> {
            Optional<PlayerRecord> existingByDiscord = playerRepository.findByDiscordId(conn, discordId);
            if (existingByDiscord.isPresent()) {
                return VerifyResult.fail("이미 다른 Minecraft 계정(" + existingByDiscord.get().minecraftName() + ")과 연결된 Discord 계정입니다.");
            }

            Optional<PlayerRecord> targetOpt = playerRepository.findByMinecraftName(conn, minecraftName);
            if (targetOpt.isEmpty()) {
                return VerifyResult.fail("서버 접속 기록에서 `" + minecraftName + "` 닉네임을 찾을 수 없습니다. 먼저 서버에 접속한 뒤 `/제국 인증`을 실행하세요.");
            }

            PlayerRecord target = targetOpt.get();
            if (target.verified() || target.discordId() != null) {
                return VerifyResult.fail("해당 Minecraft 계정은 이미 다른 Discord 사용자와 연결되어 있습니다.");
            }

            Optional<VerificationCode> codeOpt = verificationRepository.findByUuid(conn, target.uuid());
            if (codeOpt.isEmpty()) {
                return VerifyResult.fail("활성화된 인증 코드가 없습니다. 게임 내에서 `/제국 인증`을 먼저 실행하세요.");
            }

            VerificationCode stored = codeOpt.get();
            if (stored.isUsed()) {
                return VerifyResult.fail("이미 사용된 인증 코드입니다. 게임 내에서 새 코드를 발급하세요.");
            }
            if (stored.isExpired(now)) {
                verificationRepository.markUsedAndDelete(conn, target.uuid(), now);
                return VerifyResult.fail("인증 코드가 만료되었습니다. 게임 내에서 `/제국 인증`으로 다시 발급하세요.");
            }

            String candidateHash = sha256Hex(stored.salt() + ":" + rawCodeInput.trim());
            if (!MessageDigest.isEqual(
                    candidateHash.getBytes(StandardCharsets.UTF_8),
                    stored.codeHash().getBytes(StandardCharsets.UTF_8))) {
                verificationRepository.incrementAttempt(conn, target.uuid());
                return VerifyResult.fail("인증 코드가 일치하지 않습니다.");
            }

            Rank initialRank = configManager.getDefaultRank();
            verificationRepository.markUsedAndDelete(conn, target.uuid(), now);
            playerRepository.linkDiscordAccount(conn, target.uuid(), discordId, initialRank, now);
            PlayerRecord linked = playerRepository.findByUuid(conn, target.uuid()).orElseThrow();
            return new VerifyResult(true,
                    linked.minecraftName() + " 계정과 성공적으로 연동되었습니다. 기본 계급 **" + initialRank.getDisplayName() + "**이(가) 부여되었습니다.",
                    linked);
        });

        if (result.success()) {
            discordRateLimits.remove(discordId);
            PlayerRecord linked = result.linkedPlayer();
            if (linked != null) {
                String warn = applyPostVerificationSync(linked);
                if (warn != null) {
                    return new VerifyResult(true, result.message() + "\n⚠️ Discord 역할 지급 실패: " + warn, linked);
                }
            }
        } else {
            recordFailedAttempt(discordId, now);
        }
        return result;
    }

    public VerifyResult verifyOnlineWithoutCode(String discordId, String minecraftName) {
        if (!configManager.isVerificationEnabled()) {
            return VerifyResult.fail("현재 계정 인증 기능이 비활성화되어 있습니다.");
        }
        if (minecraftName == null || minecraftName.isBlank()) {
            return VerifyResult.fail("연동할 Minecraft 닉네임을 입력하세요.");
        }

        Optional<OnlinePlayerSnapshot> onlineOpt = findOnlinePlayerSafely(minecraftName.trim());
        if (onlineOpt.isEmpty()) {
            return VerifyResult.fail("현재 서버에 접속 중인 `" + minecraftName.trim()
                    + "` 플레이어를 찾을 수 없습니다. 먼저 마인크래프트 서버에 접속한 뒤 다시 `!마크 " + minecraftName.trim() + "`를 입력하세요.");
        }

        OnlinePlayerSnapshot online = onlineOpt.get();
        long now = TimeUtil.nowEpochMillis();

        // Ensure player row exists before opening the atomic linking transaction
        playerRepository.upsertJoin(online.uuid(), online.name(), now);

        VerifyResult result = databaseManager.transaction(conn -> {
            Optional<PlayerRecord> existingByDiscord = playerRepository.findByDiscordId(conn, discordId);
            if (existingByDiscord.isPresent()) {
                return VerifyResult.fail("이미 다른 Minecraft 계정(" + existingByDiscord.get().minecraftName() + ")과 연결된 Discord 계정입니다.");
            }

            Optional<PlayerRecord> targetOpt = playerRepository.findByUuid(conn, online.uuid());
            if (targetOpt.isEmpty()) {
                return VerifyResult.fail("플레이어 정보를 불러오지 못했습니다. 잠시 후 다시 시도하세요.");
            }

            PlayerRecord target = targetOpt.get();
            if (target.verified() || target.discordId() != null) {
                return VerifyResult.fail("해당 Minecraft 계정은 이미 다른 Discord 사용자와 연결되어 있습니다.");
            }

            Rank initialRank = configManager.getDefaultRank();
            verificationRepository.markUsedAndDelete(conn, target.uuid(), now);
            playerRepository.linkDiscordAccount(conn, target.uuid(), discordId, initialRank, now);
            PlayerRecord linked = playerRepository.findByUuid(conn, target.uuid()).orElseThrow();
            return new VerifyResult(true,
                    linked.minecraftName() + " 계정과 성공적으로 연동되었습니다. 기본 계급 **" + initialRank.getDisplayName() + "**이(가) 부여되었습니다.",
                    linked);
        });

        if (result.success()) {
            discordRateLimits.remove(discordId);
            PlayerRecord linked = result.linkedPlayer();
            if (linked != null) {
                String warn = applyPostVerificationSync(linked);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player p = Bukkit.getPlayer(linked.uuid());
                    if (p != null && p.isOnline()) {
                        p.sendMessage(MessageFormatter.success(
                                "Discord 계정과 연동되었습니다. 계급: " + linked.rank().getDisplayName()));
                    }
                });
                if (warn != null) {
                    return new VerifyResult(true, result.message() + "\n⚠️ Discord 역할 지급 실패: " + warn, linked);
                }
            }
        }
        return result;
    }

    private Optional<OnlinePlayerSnapshot> findOnlinePlayerSafely(String targetName) {
        if (Bukkit.isPrimaryThread()) {
            return lookupOnlineSnapshot(targetName);
        }
        try {
            return Bukkit.getScheduler().callSyncMethod(plugin, () -> lookupOnlineSnapshot(targetName))
                    .get(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logger.warning("[Verify] 온라인 플레이어 확인 중 인터럽트 발생");
            return Optional.empty();
        } catch (Exception ex) {
            logger.warning("[Verify] 온라인 플레이어 확인 중 예외: " + ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<OnlinePlayerSnapshot> lookupOnlineSnapshot(String targetName) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().equalsIgnoreCase(targetName)) {
                return Optional.of(new OnlinePlayerSnapshot(player.getUniqueId(), player.getName()));
            }
        }
        return Optional.empty();
    }

    private String applyPostVerificationSync(PlayerRecord linked) {
        String roleWarning = null;
        try {
            plugin.getRankEffectManager().applyRankEffects(linked.uuid(), linked.rank());
            if (plugin.getNametagManager() != null) {
                plugin.getNametagManager().updatePlayer(linked.uuid());
            }
            if (plugin.getDiscordRoleManager() != null && linked.discordId() != null) {
                int gen = plugin.getImperialRepository().getState().tsarGeneration();
                var roleResult = plugin.getDiscordRoleManager().syncMemberRank(linked.discordId(), linked.rank(), gen);
                if (!roleResult.success()) {
                    roleWarning = roleResult.errorMessage();
                }
            }
            if (plugin.getDiscordRegistryManager() != null && configManager.isRegistryUpdateImmediately()) {
                plugin.getDiscordRegistryManager().requestRefresh("verification");
            }
            if (plugin.getSuccessionManager() != null) {
                plugin.getSuccessionManager().tryFillVacancyIfEligible(linked.uuid());
            }
        } catch (Exception ex) {
            logger.warning("[Verify] 인증 후 동기화 처리 중 예외: " + ex.getMessage());
        }
        return roleWarning;
    }

    public int purgeExpiredCodes() {
        return verificationRepository.deleteExpiredOrUsed(TimeUtil.nowEpochMillis());
    }

    public void discardAllPendingCodes() {
        try {
            verificationRepository.clearAll();
        } catch (Exception ex) {
            logger.warning("[Verify] 종료 시 임시 인증 코드 정리 실패: " + ex.getMessage());
        }
    }

    private boolean isLockedOut(String discordId, long now) {
        RateLimitState state = discordRateLimits.get(discordId);
        if (state == null) {
            return false;
        }
        if (state.lockedUntil > now) {
            return true;
        }
        if (state.lockedUntil > 0 && state.lockedUntil <= now) {
            discordRateLimits.remove(discordId);
        }
        return false;
    }

    private void recordFailedAttempt(String discordId, long now) {
        RateLimitState state = discordRateLimits.computeIfAbsent(discordId, k -> new RateLimitState());
        synchronized (state) {
            state.failedAttempts++;
            if (state.failedAttempts >= configManager.getMaxFailedAttempts()) {
                state.lockedUntil = now + (configManager.getLockoutMinutes() * 60_000L);
                state.failedAttempts = 0;
            }
        }
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 알고리즘을 사용할 수 없습니다.", ex);
        }
    }
}
