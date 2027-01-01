package pet.imperial.system.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleRemoveEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.role.update.RoleUpdateColorsEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.NotNull;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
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
import pet.imperial.system.verification.VerificationManager.VerifyResult;

import java.awt.Color;
import java.util.List;
import java.util.Optional;

public class DiscordCommandHandler extends ListenerAdapter {

    private static final int IMPERIAL_GOLD = 0xD4AF37;

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;

    public DiscordCommandHandler(ImperialSystem plugin,
                                 ConfigManager configManager,
                                 PlayerRepository playerRepository,
                                 ImperialRepository imperialRepository) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
    }

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot()) {
            return;
        }
        String configuredGuildId = configManager.getDiscordGuildId();
        if (!event.getGuild().getId().equals(configuredGuildId)) {
            return;
        }

        String raw = event.getMessage().getContentRaw().trim();
        if (!raw.startsWith("!")) {
            return;
        }

        String[] parts = raw.split("\\s+");
        String cmd = parts[0];

        // Dispatch heavy DB/API logic off the JDA gateway thread
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            switch (cmd) {
                case "!마크" -> handleMark(event, parts);
                case "!임명" -> handleAppoint(event, parts);
                case "!박탈" -> handleRevoke(event, parts);
                case "!계급" -> handleRankLookup(event);
                case "!계급목록" -> handleRankList(event);
                case "!왕실" -> handleRoyal(event);
                case "!왕위공석" -> handleVacancy(event);
                case "!연대기" -> handleHistory(event);
                case "!리스트" -> handleRegistry(event);
                case "!역할점검" -> handleRoleCheck(event);
                case "!초기화" -> handleReset(event);
                case "!도움말", "!명령어" -> sendHelp(event);
                default -> {
                    // Ignore unrelated '!' messages from other bots/users
                }
            }
        });
    }

    @Override
    public void onRoleUpdateColors(@NotNull RoleUpdateColorsEvent event) {
        if (!event.getGuild().getId().equals(configManager.getDiscordGuildId())) {
            return;
        }
        if (plugin.getRoleColorManager() != null) {
            boolean changed = plugin.getRoleColorManager().updateFromRole(event.getRole());
            if (changed && plugin.getNametagManager() != null) {
                plugin.getNametagManager().updateAllOnline();
            }
        }
    }

    @Override
    public void onGuildMemberRoleAdd(@NotNull GuildMemberRoleAddEvent event) {
        if (!event.getGuild().getId().equals(configManager.getDiscordGuildId())) {
            return;
        }
        String memberId = event.getMember().getId();
        DiscordRoleManager roleManager = plugin.getDiscordRoleManager();
        if (roleManager == null || roleManager.isSelfModifying(memberId) || plugin.getSynchronizationManager() == null) {
            return;
        }
        event.getRoles().stream()
                .map(r -> roleManager.resolveRankByRoleId(r.getId()))
                .flatMap(Optional::stream)
                .min(java.util.Comparator.comparingInt(Rank::getPriority))
                .ifPresent(addedRank -> plugin.getSynchronizationManager().handleManualRoleAdd(memberId, addedRank));
    }

    @Override
    public void onGuildMemberRoleRemove(@NotNull GuildMemberRoleRemoveEvent event) {
        handleExternalRoleRemoval(event.getGuild().getId(), event.getMember().getId(), event.getRoles());
    }

    private void handleExternalRoleRemoval(String guildId, String memberId, List<Role> changedRoles) {
        if (!guildId.equals(configManager.getDiscordGuildId())) {
            return;
        }
        DiscordRoleManager roleManager = plugin.getDiscordRoleManager();
        if (roleManager == null || roleManager.isSelfModifying(memberId)) {
            return;
        }
        boolean touchesManagedRole = changedRoles.stream().anyMatch(r -> roleManager.isManagedRole(r.getId()));
        if (touchesManagedRole && plugin.getSynchronizationManager() != null) {
            plugin.getSynchronizationManager().enforceDbRankForDiscordMember(memberId);
        }
    }

    private void handleMark(MessageReceivedEvent event, String[] parts) {
        if (parts.length == 3) {
            String mcName = parts[1].trim();
            String code = parts[2].trim();
            String discordId = event.getAuthor().getId();
            VerifyResult result = plugin.getVerificationManager().verifyFromDiscord(discordId, mcName, code);
            if (result.success()) {
                reply(event, "✅ " + result.message());
            } else {
                reply(event, "❌ " + result.message());
            }
            return;
        }

        if (parts.length == 2) {
            String mcName = parts[1].trim();
            Optional<PlayerRecord> recOpt = playerRepository.findByMinecraftName(mcName);

            if (!configManager.isRequireGameCode() && (recOpt.isEmpty() || !recOpt.get().verified())) {
                VerifyResult result = plugin.getVerificationManager().verifyOnlineWithoutCode(event.getAuthor().getId(), mcName);
                if (result.success()) {
                    reply(event, "✅ " + result.message());
                } else {
                    reply(event, "❌ " + result.message());
                }
                return;
            }

            Member caller = event.getMember();
            boolean isAdmin = isAdmin(caller);

            if (recOpt.isEmpty()) {
                reply(event, "❌ `" + mcName + "` 플레이어 기록을 찾을 수 없습니다.");
                return;
            }
            PlayerRecord rec = recOpt.get();
            boolean isOwner = rec.discordId() != null && rec.discordId().equals(event.getAuthor().getId());

            if (!isAdmin && !isOwner) {
                reply(event, "⚠️ 다른 사용자의 계정 연결 상세 정보는 조회할 수 없습니다.");
                return;
            }

            ImperialState state = imperialRepository.getState();
            String rankText = rec.verified()
                    ? MessageFormatter.formatRankTitle(rec.rank(), state.tsarGeneration())
                    : "미인증";
            String uuidDisplay = isAdmin ? rec.uuid().toString() : MessageFormatter.maskUuid(rec.uuid().toString());
            boolean isTsar = rec.uuid().equals(state.currentTsarUuid());

            EmbedBuilder embed = new EmbedBuilder()
                    .setTitle("계정 인증 상태 조회")
                    .addField("Minecraft 닉네임", rec.minecraftName(), true)
                    .addField("UUID", uuidDisplay, true)
                    .addField("인증 여부", rec.verified() ? "완료" : "미인증", true)
                    .addField("Discord 연결", rec.discordId() != null ? "<@" + rec.discordId() + ">" : "미연결", true)
                    .addField("현재 계급", rankText, true)
                    .addField("현재 차르 여부", isTsar ? "예" : "아니오", true)
                    .setColor(new Color(IMPERIAL_GOLD));
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
            return;
        }

        String usage = configManager.isRequireGameCode()
                ? "사용법: `!마크 <마인크래프트닉네임> <인증코드>` 또는 `!마크 <마인크래프트닉네임>`"
                : "사용법: `!마크 <마인크래프트닉네임>` (서버 접속 중인 미인증 계정은 바로 연동됩니다)";
        reply(event, usage);
    }

    private void handleAppoint(MessageReceivedEvent event, String[] parts) {
        boolean isAdmin = isAdmin(event.getMember());
        boolean isTsar = isTsar(event.getMember());
        if (!isAdmin && !isTsar) {
            reply(event, "⛔ 이 명령어는 **차르** 또는 Discord 서버 관리자(Administrator)만 실행할 수 있습니다.");
            return;
        }
        String actorTag = event.getAuthor().getName();
        if (parts.length == 1) {
            if (!isAdmin) {
                reply(event, "⛔ 무작위 차르 선출은 서버 관리자(Administrator)만 실행할 수 있습니다. (차르는 `귀족` · `신민` · `농노`를 임명/박탈할 수 있습니다.)");
                return;
            }
            RankChangeResult result = plugin.getRankManager().appointRandomTsar(actorTag);
            if (!result.success()) {
                reply(event, "❌ " + result.message());
                return;
            }
            reply(event, "✅ " + result.message());
            if (plugin.getDiscordAnnouncementManager() != null) {
                plugin.getDiscordAnnouncementManager().sendTsarAppointedAnnouncement(
                        result.targetRecord(), result.tsarGeneration(),
                        "관리자 무작위 임명 (" + actorTag + ")", result.displacedTsar());
            }
            return;
        }
        if (parts.length < 3) {
            reply(event, "사용법: `!임명 <귀족|신민|농노> @사용자` (관리자: `!임명`, `!임명 차르 @사용자` 가능)");
            return;
        }
        Optional<Rank> rankOpt = Rank.fromKoreanOrCode(parts[1]);
        if (rankOpt.isEmpty()) {
            reply(event, "❌ 올바르지 않은 계급입니다. (`차르`, `귀족`, `신민`, `농노`)");
            return;
        }
        if (rankOpt.get() == Rank.TSAR && !isAdmin) {
            reply(event, "⛔ 차르 임명은 서버 관리자(Administrator)만 실행할 수 있습니다. (차르는 `귀족` · `신민` · `농노`를 임명/박탈할 수 있습니다.)");
            return;
        }
        List<User> mentionedUsers = event.getMessage().getMentions().getUsers();
        if (mentionedUsers.isEmpty()) {
            reply(event, "❌ 대상 사용자를 `@멘션`으로 지정하세요.");
            return;
        }
        User targetUser = mentionedUsers.get(0);
        Member targetMember = event.getGuild().getMemberById(targetUser.getId());
        if (targetMember == null) {
            try {
                targetMember = event.getGuild().retrieveMemberById(targetUser.getId()).complete();
            } catch (Exception ignored) {
                targetMember = null;
            }
        }
        if (targetMember == null) {
            reply(event, "❌ 대상 사용자가 현재 Discord 서버에 없습니다.");
            return;
        }

        if (!isAdmin) {
            Optional<PlayerRecord> existingTarget = playerRepository.findByDiscordId(targetUser.getId());
            if (existingTarget.isPresent() && existingTarget.get().rank() == Rank.TSAR) {
                reply(event, "⛔ 차르 계급 변경은 서버 관리자(Administrator)만 실행할 수 있습니다.");
                return;
            }
        }

        RankChangeResult result = plugin.getRankManager().appointByDiscord(targetUser.getId(), rankOpt.get(), actorTag);
        if (!result.success()) {
            reply(event, "❌ " + result.message());
            return;
        }
        reply(event, (result.unchanged() ? "ℹ️ " : "✅ ") + result.message());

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

    private void handleRevoke(MessageReceivedEvent event, String[] parts) {
        boolean isAdmin = isAdmin(event.getMember());
        boolean isTsar = isTsar(event.getMember());
        if (!isAdmin && !isTsar) {
            reply(event, "⛔ 이 명령어는 **차르** 또는 Discord 서버 관리자(Administrator)만 실행할 수 있습니다.");
            return;
        }
        if (parts.length < 3) {
            reply(event, "사용법: `!박탈 <귀족|농노> @사용자` (관리자: `!박탈 차르 @사용자` 가능)");
            return;
        }
        Optional<Rank> rankOpt = Rank.fromKoreanOrCode(parts[1]);
        if (rankOpt.isEmpty()) {
            reply(event, "❌ 올바르지 않은 계급입니다. (`차르`, `귀족`, `신민`, `농노`)");
            return;
        }
        if (rankOpt.get() == Rank.TSAR && !isAdmin) {
            reply(event, "⛔ 차르 박탈은 서버 관리자(Administrator)만 실행할 수 있습니다. (차르는 `귀족` · `농노`를 박탈할 수 있습니다.)");
            return;
        }
        List<User> mentionedUsers = event.getMessage().getMentions().getUsers();
        if (mentionedUsers.isEmpty()) {
            reply(event, "❌ 대상 사용자를 `@멘션`으로 지정하세요.");
            return;
        }
        User targetUser = mentionedUsers.get(0);
        String actorTag = event.getAuthor().getName();
        RankChangeResult result = plugin.getRankManager().revokeByDiscord(targetUser.getId(), rankOpt.get(), actorTag);
        if (!result.success()) {
            reply(event, "❌ " + result.message());
            return;
        }
        reply(event, "✅ " + result.message());

        if (plugin.getDiscordAnnouncementManager() != null) {
            plugin.getDiscordAnnouncementManager().sendRankChangeAnnouncement(
                    result.targetRecord(), result.previousRank(), result.newRank(),
                    result.tsarGeneration(), "박탈", actorTag, result.throneBecameVacant());
        }
    }

    private void handleRankLookup(MessageReceivedEvent event) {
        List<User> mentioned = event.getMessage().getMentions().getUsers();
        User target = mentioned.isEmpty() ? event.getAuthor() : mentioned.get(0);
        Optional<PlayerRecord> recOpt = playerRepository.findByDiscordId(target.getId());
        if (recOpt.isEmpty() || !recOpt.get().verified()) {
            reply(event, "ℹ️ <@" + target.getId() + "> 님은 아직 Minecraft 계정이 연동되어 있지 않습니다.");
            return;
        }
        PlayerRecord rec = recOpt.get();
        ImperialState state = imperialRepository.getState();
        String title = MessageFormatter.formatRankTitle(rec.rank(), state.tsarGeneration());
        reply(event, "**" + rec.minecraftName() + "** (<@" + target.getId() + ">) 님의 현재 계급: **" + title + "**");
    }

    private void handleRankList(MessageReceivedEvent event) {
        ImperialState state = imperialRepository.getState();
        StringBuilder sb = new StringBuilder();
        for (Rank rank : Rank.values()) {
            List<PlayerRecord> group = playerRepository.findVerifiedByRank(rank);
            String capText = plugin.getRankCapacityManager().describeCapacity(rank, group.size());
            sb.append("**").append(rank.getDisplayName()).append("** — ").append(capText).append("\n");
            if (!group.isEmpty()) {
                for (PlayerRecord rec : group) {
                    String title = MessageFormatter.formatRankTitle(rank, state.tsarGeneration());
                    sb.append("• ").append(rec.minecraftName()).append(" (").append(title).append(")\n");
                }
            }
            sb.append("\n");
        }
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("계급목록")
                .setDescription(sb.toString().trim())
                .setColor(new Color(IMPERIAL_GOLD));
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    private void handleRoyal(MessageReceivedEvent event) {
        ImperialState state = imperialRepository.getState();
        StringBuilder sb = new StringBuilder();
        sb.append("**차르**\n");
        if (state.throneStatus() == ThroneStatus.OCCUPIED && state.currentTsarUuid() != null) {
            Optional<PlayerRecord> tsarOpt = playerRepository.findByUuid(state.currentTsarUuid());
            if (tsarOpt.isPresent()) {
                PlayerRecord tsar = tsarOpt.get();
                sb.append("<@").append(tsar.discordId()).append("> - ").append(tsar.minecraftName())
                        .append(" (").append(MessageFormatter.formatTsarRoleName(state.tsarGeneration())).append(")\n");
            } else {
                sb.append("데이터 확인 불가\n");
            }
        } else {
            sb.append("현재 왕위가 공석입니다.\n");
        }

        sb.append("\n**귀족**\n");
        List<PlayerRecord> nobles = playerRepository.findVerifiedByRank(Rank.NOBLE);
        if (nobles.isEmpty()) {
            sb.append("없음\n");
        } else {
            for (PlayerRecord noble : nobles) {
                sb.append("<@").append(noble.discordId()).append("> - ").append(noble.minecraftName()).append("\n");
            }
        }

        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("왕실")
                .setDescription(sb.toString().trim())
                .setColor(new Color(IMPERIAL_GOLD));
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    private void handleVacancy(MessageReceivedEvent event) {
        ImperialState state = imperialRepository.getState();
        if (state.throneStatus() == ThroneStatus.OCCUPIED && state.currentTsarUuid() != null) {
            Optional<PlayerRecord> tsarOpt = playerRepository.findByUuid(state.currentTsarUuid());
            String name = tsarOpt.map(PlayerRecord::minecraftName).orElse("알 수 없음");
            reply(event, "👑 현재 왕위는 **재위 중**입니다. (" + MessageFormatter.formatTsarRoleName(state.tsarGeneration()) + " — " + name + ")");
            return;
        }
        String reasonText = switch (state.vacancyReason()) {
            case ADMIN_REMOVAL -> "관리자 박탈 (자동 선출 비활성)";
            case NO_CANDIDATE_AFTER_DEATH -> "차르 사망 후 후보자 부족 (적격자 접속 시 자동 선출)";
            default -> "최초 차르 임명 대기 중";
        };
        reply(event, "⚠️ 현재 왕위는 **공석**입니다. 사유: " + reasonText);
    }

    private void handleHistory(MessageReceivedEvent event) {
        List<SuccessionRecord> records = plugin.getImperialHistoryManager().getRecentHistory(10);
        if (records.isEmpty()) {
            reply(event, "ℹ️ 아직 기록된 왕위 계승 연대기가 없습니다.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (SuccessionRecord rec : records) {
            String newName = rec.newTsarUuid() == null
                    ? "공석"
                    : playerRepository.findByUuid(rec.newTsarUuid())
                            .map(PlayerRecord::minecraftName)
                            .orElse(MessageFormatter.maskUuid(rec.newTsarUuid().toString()));
            String time = TimeUtil.formatDateTime(rec.createdAt(), configManager.getTimezone());
            String genLabel = rec.generation() > 0 ? MessageFormatter.formatTsarRoleName(rec.generation()) : "초기화";
            sb.append("• **").append(genLabel).append("** — ")
                    .append(newName)
                    .append(" (").append(rec.deathCause()).append(", ").append(time).append(")\n");
        }
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("연대기")
                .setDescription(sb.toString().trim())
                .setColor(new Color(IMPERIAL_GOLD));
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    private void handleRegistry(MessageReceivedEvent event) {
        if (!requireAdmin(event)) {
            return;
        }
        DiscordRegistryManager registryManager = plugin.getDiscordRegistryManager();
        if (registryManager == null) {
            reply(event, "❌ 인원 명부 관리자가 초기화되지 않았습니다.");
            return;
        }
        DiscordRegistryManager.RefreshResult result = registryManager.refreshRegistry(true, "manual-command");
        if (result.success()) {
            String channelMention = result.channelId() != null ? " (<#" + result.channelId() + ">)" : "";
            reply(event, "✅ " + result.message() + channelMention);
        } else {
            reply(event, "❌ " + result.message());
        }
    }

    private void handleRoleCheck(MessageReceivedEvent event) {
        if (!requireAdmin(event)) {
            return;
        }
        if (plugin.getDiscordRoleManager() == null) {
            reply(event, "❌ 역할 관리자가 초기화되지 않았습니다.");
            return;
        }
        String report = plugin.getDiscordRoleManager().buildRoleDiagnosticReport();
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("역할 점검")
                .setDescription(report)
                .setColor(new Color(IMPERIAL_GOLD));
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    private void handleReset(MessageReceivedEvent event) {
        if (!requireAdmin(event)) {
            return;
        }
        String actorTag = event.getAuthor().getName();
        RankChangeResult result = plugin.getRankManager().resetEmpire(actorTag);
        if (result.success()) {
            reply(event, "✅ " + result.message());
        } else {
            reply(event, "❌ " + result.message());
        }
    }

    private void sendHelp(MessageReceivedEvent event) {
        String verifySection = configManager.isRequireGameCode()
                ? """
                • `!마크 <닉네임> <인증코드>` — Minecraft 계정 최초 연동
                • `!마크 <닉네임>` — 인증 여부 및 계급 조회
                """
                : """
                • `!마크 <닉네임>` — 접속 중인 미인증 계정 즉시 연동 / 인증된 계정 상태 조회
                """;
        String help = """
                **계정 인증**
                """ + verifySection + """
                
                **조회**
                • `!계급 @사용자` — 대상 계급 조회
                • `!계급목록` — 계급별 인원 현황
                • `!왕실` — 현재 차르 및 귀족 현황
                • `!왕위공석` — 왕위 공석 여부 확인
                • `!연대기` — 최근 왕위 계승 연대기 조회
                
                **차르 / 관리자**
                • `!임명 <귀족|신민|농노> @사용자`
                • `!박탈 <귀족|농노> @사용자`
                
                **관리자 전용**
                • `!임명` — 기존 차르 제외 인증된 인원 중 무작위 차르 선출
                • `!임명 차르 @사용자` / `!박탈 차르 @사용자`
                • `!리스트` — 인원 명부 채널 생성 및 즉시 갱신
                • `!역할점검` — Discord 역할 ID·권한·위치 점검
                • `!초기화` — 차르 대수 초기화 및 전원 신민 전환
                """;
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("명령어")
                .setDescription(help)
                .setColor(new Color(IMPERIAL_GOLD));
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    private boolean requireAdmin(MessageReceivedEvent event) {
        if (!isAdmin(event.getMember())) {
            reply(event, "⛔ 이 명령어는 Discord 서버 관리자(Administrator)만 실행할 수 있습니다.");
            return false;
        }
        return true;
    }

    private boolean isAdmin(Member member) {
        return member != null && member.hasPermission(Permission.ADMINISTRATOR);
    }

    private boolean isTsar(Member member) {
        if (member == null) {
            return false;
        }
        String tsarRoleId = configManager.getRoleId(Rank.TSAR);
        if (ConfigManager.isValidSnowflake(tsarRoleId)) {
            boolean hasRole = member.getRoles().stream().anyMatch(r -> r.getId().equals(tsarRoleId));
            if (hasRole) {
                return true;
            }
        }
        return playerRepository.findByDiscordId(member.getId())
                .map(rec -> rec.verified() && rec.rank() == Rank.TSAR)
                .orElse(false);
    }

    private void reply(MessageReceivedEvent event, String text) {
        event.getChannel().sendMessage(text).queue();
    }
}
