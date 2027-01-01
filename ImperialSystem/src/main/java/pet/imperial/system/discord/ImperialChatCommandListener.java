package pet.imperial.system.discord;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.ImperialState.ThroneStatus;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.database.model.SuccessionRecord;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.ranks.RankManager.RankChangeResult;
import pet.imperial.system.util.MessageFormatter;
import pet.imperial.system.util.TimeUtil;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Lets players and admins run the same '!' commands directly from Minecraft chat.
 * Admin commands require OP or the 'imperial.admin' permission.
 */
public class ImperialChatCommandListener implements Listener {

    private static final Set<String> HANDLED_COMMANDS = Set.of(
            "!임명", "!박탈", "!초기화",
            "!계급", "!계급목록", "!왕실", "!왕위공석", "!연대기",
            "!리스트", "!역할점검", "!도움말", "!명령어"
    );

    private final ImperialSystem plugin;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;

    public ImperialChatCommandListener(ImperialSystem plugin,
                                       PlayerRepository playerRepository,
                                       ImperialRepository imperialRepository) {
        this.plugin = plugin;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String raw = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (!raw.startsWith("!")) {
            return;
        }
        String[] parts = raw.split("\\s+");
        String cmd = parts[0];
        if (!HANDLED_COMMANDS.contains(cmd)) {
            return;
        }

        event.setCancelled(true);
        Player sender = event.getPlayer();
        boolean isAdmin = sender.isOp() || sender.hasPermission("imperial.admin");
        String actorTag = "인게임:" + sender.getName();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            switch (cmd) {
                case "!임명" -> handleAppoint(sender, isAdmin, actorTag, parts);
                case "!박탈" -> handleRevoke(sender, isAdmin, actorTag, parts);
                case "!초기화" -> handleReset(sender, isAdmin, actorTag);
                case "!계급" -> handleRankLookup(sender, parts);
                case "!계급목록" -> handleRankList(sender);
                case "!왕실" -> handleRoyal(sender);
                case "!왕위공석" -> handleVacancy(sender);
                case "!연대기" -> handleHistory(sender);
                case "!리스트" -> handleRegistry(sender, isAdmin);
                case "!역할점검" -> handleRoleCheck(sender, isAdmin);
                case "!도움말", "!명령어" -> sendHelp(sender);
                default -> {
                    // Handled above
                }
            }
        });
    }

    private void handleAppoint(Player sender, boolean isAdmin, String actorTag, String[] parts) {
        boolean isTsar = isTsar(sender);
        if (!isAdmin && !isTsar) {
            sendError(sender, "이 명령어는 차르 또는 서버 관리자만 사용할 수 있습니다.");
            return;
        }
        if (parts.length == 1) {
            if (!isAdmin) {
                sendError(sender, "무작위 차르 선출은 서버 관리자만 사용할 수 있습니다. (차르는 귀족·신민·농노 임명 가능)");
                return;
            }
            RankChangeResult result = plugin.getRankManager().appointRandomTsar(actorTag);
            if (!result.success()) {
                sendError(sender, result.message());
                return;
            }
            sendSuccess(sender, stripMarkdown(result.message()));
            if (plugin.getDiscordAnnouncementManager() != null) {
                plugin.getDiscordAnnouncementManager().sendTsarAppointedAnnouncement(
                        result.targetRecord(), result.tsarGeneration(),
                        "관리자 무작위 임명 (" + actorTag + ")", result.displacedTsar());
            }
            return;
        }
        if (parts.length < 3) {
            sendInfo(sender, "사용법: !임명 <귀족|신민|농노> <닉네임> (관리자: !임명, !임명 차르 <닉네임>)");
            return;
        }
        Optional<Rank> rankOpt = Rank.fromKoreanOrCode(parts[1]);
        if (rankOpt.isEmpty()) {
            sendError(sender, "올바르지 않은 계급입니다. (차르, 귀족, 신민, 농노)");
            return;
        }
        if (rankOpt.get() == Rank.TSAR && !isAdmin) {
            sendError(sender, "차르 임명은 서버 관리자만 사용할 수 있습니다. (차르는 귀족·신민·농노 임명 가능)");
            return;
        }
        String targetName = parts[2].trim();
        Optional<PlayerRecord> targetOpt = playerRepository.findByMinecraftName(targetName);
        if (targetOpt.isEmpty() || !targetOpt.get().verified() || targetOpt.get().discordId() == null) {
            sendError(sender, targetName + " 플레이어는 아직 Discord 연동이 되어 있지 않습니다.");
            return;
        }
        if (!isAdmin && targetOpt.get().rank() == Rank.TSAR) {
            sendError(sender, "차르 계급 변경은 서버 관리자만 사용할 수 있습니다.");
            return;
        }
        RankChangeResult result = plugin.getRankManager().appointByDiscord(
                targetOpt.get().discordId(), rankOpt.get(), actorTag);
        if (!result.success()) {
            sendError(sender, result.message());
            return;
        }
        sendSuccess(sender, stripMarkdown(result.message()));
        if (!result.unchanged() && plugin.getDiscordAnnouncementManager() != null) {
            if (result.newRank() == Rank.TSAR) {
                plugin.getDiscordAnnouncementManager().sendTsarAppointedAnnouncement(
                        result.targetRecord(), result.tsarGeneration(),
                        "관리자 임명 (" + actorTag + ")", result.displacedTsar());
            } else {
                plugin.getDiscordAnnouncementManager().sendRankChangeAnnouncement(
                        result.targetRecord(), result.previousRank(), result.newRank(),
                        result.tsarGeneration(), isAdmin ? "임명" : "차르 임명", actorTag, result.throneBecameVacant());
            }
        }
    }

    private void handleRevoke(Player sender, boolean isAdmin, String actorTag, String[] parts) {
        boolean isTsar = isTsar(sender);
        if (!isAdmin && !isTsar) {
            sendError(sender, "이 명령어는 차르 또는 서버 관리자만 사용할 수 있습니다.");
            return;
        }
        if (parts.length < 3) {
            sendInfo(sender, "사용법: !박탈 <귀족|농노> <닉네임> (관리자: !박탈 차르 <닉네임>)");
            return;
        }
        Optional<Rank> rankOpt = Rank.fromKoreanOrCode(parts[1]);
        if (rankOpt.isEmpty()) {
            sendError(sender, "올바르지 않은 계급입니다. (차르, 귀족, 신민, 농노)");
            return;
        }
        if (rankOpt.get() == Rank.TSAR && !isAdmin) {
            sendError(sender, "차르 박탈은 서버 관리자만 사용할 수 있습니다. (차르는 귀족·농노 박탈 가능)");
            return;
        }
        String targetName = parts[2].trim();
        Optional<PlayerRecord> targetOpt = playerRepository.findByMinecraftName(targetName);
        if (targetOpt.isEmpty() || !targetOpt.get().verified() || targetOpt.get().discordId() == null) {
            sendError(sender, targetName + " 플레이어는 아직 Discord 연동이 되어 있지 않습니다.");
            return;
        }
        RankChangeResult result = plugin.getRankManager().revokeByDiscord(
                targetOpt.get().discordId(), rankOpt.get(), actorTag);
        if (!result.success()) {
            sendError(sender, result.message());
            return;
        }
        sendSuccess(sender, stripMarkdown(result.message()));
        if (plugin.getDiscordAnnouncementManager() != null) {
            plugin.getDiscordAnnouncementManager().sendRankChangeAnnouncement(
                    result.targetRecord(), result.previousRank(), result.newRank(),
                    result.tsarGeneration(), "박탈", actorTag, result.throneBecameVacant());
        }
    }

    private void handleReset(Player sender, boolean isAdmin, String actorTag) {
        if (!isAdmin) {
            sendError(sender, "이 명령어는 서버 관리자만 사용할 수 있습니다.");
            return;
        }
        RankChangeResult result = plugin.getRankManager().resetEmpire(actorTag);
        if (result.success()) {
            sendSuccess(sender, stripMarkdown(result.message()));
        } else {
            sendError(sender, result.message());
        }
    }

    private void handleRankLookup(Player sender, String[] parts) {
        Optional<PlayerRecord> recOpt = parts.length >= 2
                ? playerRepository.findByMinecraftName(parts[1].trim())
                : playerRepository.findByUuid(sender.getUniqueId());
        if (recOpt.isEmpty() || !recOpt.get().verified()) {
            sendInfo(sender, "아직 Discord 계정과 연동되지 않은 플레이어입니다.");
            return;
        }
        PlayerRecord rec = recOpt.get();
        ImperialState state = imperialRepository.getState();
        String title = MessageFormatter.formatRankTitle(rec.rank(), state.tsarGeneration());
        sendInfo(sender, rec.minecraftName() + " 님의 현재 계급: " + title);
    }

    private void handleRankList(Player sender) {
        ImperialState state = imperialRepository.getState();
        StringBuilder sb = new StringBuilder("계급목록\n");
        for (Rank rank : Rank.values()) {
            List<PlayerRecord> group = playerRepository.findVerifiedByRank(rank);
            String capText = plugin.getRankCapacityManager().describeCapacity(rank, group.size());
            sb.append("• ").append(rank.getDisplayName()).append(" (").append(capText).append("): ");
            if (group.isEmpty()) {
                sb.append("없음\n");
            } else {
                sb.append(String.join(", ", group.stream().map(PlayerRecord::minecraftName).toList())).append("\n");
            }
        }
        sendInfo(sender, sb.toString().trim());
    }

    private void handleRoyal(Player sender) {
        ImperialState state = imperialRepository.getState();
        String tsarLine;
        if (state.throneStatus() == ThroneStatus.OCCUPIED && state.currentTsarUuid() != null) {
            tsarLine = playerRepository.findByUuid(state.currentTsarUuid())
                    .map(t -> t.minecraftName() + " (" + MessageFormatter.formatTsarRoleName(state.tsarGeneration()) + ")")
                    .orElse("확인 불가");
        } else {
            tsarLine = "공석";
        }
        List<PlayerRecord> nobles = playerRepository.findVerifiedByRank(Rank.NOBLE);
        String nobleLine = nobles.isEmpty()
                ? "없음"
                : String.join(", ", nobles.stream().map(PlayerRecord::minecraftName).toList());
        sendInfo(sender, "왕실 현황 | 차르: " + tsarLine + " | 귀족: " + nobleLine);
    }

    private void handleVacancy(Player sender) {
        ImperialState state = imperialRepository.getState();
        if (state.throneStatus() == ThroneStatus.OCCUPIED && state.currentTsarUuid() != null) {
            String name = playerRepository.findByUuid(state.currentTsarUuid())
                    .map(PlayerRecord::minecraftName).orElse("알 수 없음");
            sendInfo(sender, "현재 왕위는 재위 중입니다. (" + MessageFormatter.formatTsarRoleName(state.tsarGeneration()) + " — " + name + ")");
            return;
        }
        sendWarn(sender, "현재 왕위는 공석입니다.");
    }

    private void handleHistory(Player sender) {
        List<SuccessionRecord> records = plugin.getImperialHistoryManager().getRecentHistory(5);
        if (records.isEmpty()) {
            sendInfo(sender, "아직 기록된 왕위 계승 연대기가 없습니다.");
            return;
        }
        StringBuilder sb = new StringBuilder("최근 연대기\n");
        for (SuccessionRecord rec : records) {
            String name = rec.newTsarUuid() == null
                    ? "공석"
                    : playerRepository.findByUuid(rec.newTsarUuid())
                            .map(PlayerRecord::minecraftName).orElse("알 수 없음");
            String time = TimeUtil.formatDateTime(rec.createdAt(), plugin.getConfigManager().getTimezone());
            String genLabel = rec.generation() > 0 ? MessageFormatter.formatTsarRoleName(rec.generation()) : "초기화";
            sb.append("• ").append(genLabel).append(" — ").append(name)
                    .append(" (").append(rec.deathCause()).append(", ").append(time).append(")\n");
        }
        sendInfo(sender, sb.toString().trim());
    }

    private void handleRegistry(Player sender, boolean isAdmin) {
        if (!isAdmin) {
            sendError(sender, "이 명령어는 서버 관리자만 사용할 수 있습니다.");
            return;
        }
        if (plugin.getDiscordRegistryManager() == null) {
            sendError(sender, "인원 명부 관리자가 초기화되지 않았습니다.");
            return;
        }
        var result = plugin.getDiscordRegistryManager().refreshRegistry(true, "ingame-command");
        if (result.success()) {
            sendSuccess(sender, result.message());
        } else {
            sendError(sender, result.message());
        }
    }

    private void handleRoleCheck(Player sender, boolean isAdmin) {
        if (!isAdmin) {
            sendError(sender, "이 명령어는 서버 관리자만 사용할 수 있습니다.");
            return;
        }
        if (plugin.getDiscordRoleManager() == null) {
            sendError(sender, "역할 관리자가 초기화되지 않았습니다.");
            return;
        }
        String report = stripMarkdown(plugin.getDiscordRoleManager().buildRoleDiagnosticReport());
        sendInfo(sender, "역할 점검\n" + report);
    }

    private void sendHelp(Player sender) {
        String help = """
                인게임 '!' 명령어
                • !계급 [닉네임] | !계급목록 | !왕실 | !왕위공석 | !연대기
                • [차르/관리자] !임명 <귀족|신민|농노> <닉네임> | !박탈 <귀족|농노> <닉네임>
                • [관리자] !임명 (무작위 차르) | !임명/박탈 차르 <닉네임> | !초기화 | !리스트 | !역할점검""";
        sendInfo(sender, help);
    }

    private boolean isTsar(Player player) {
        return playerRepository.findByUuid(player.getUniqueId())
                .map(rec -> rec.verified() && rec.rank() == Rank.TSAR)
                .orElse(false);
    }

    private String stripMarkdown(String text) {
        return text == null ? "" : text.replace("**", "").replace("`", "");
    }

    private void sendInfo(Player player, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.sendMessage(MessageFormatter.info(message));
            }
        });
    }

    private void sendSuccess(Player player, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.sendMessage(MessageFormatter.success(message));
            }
        });
    }

    private void sendWarn(Player player, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.sendMessage(MessageFormatter.warn(message));
            }
        });
    }

    private void sendError(Player player, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.sendMessage(MessageFormatter.error(message));
            }
        });
    }
}
