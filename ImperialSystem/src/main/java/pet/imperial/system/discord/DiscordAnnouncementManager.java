package pet.imperial.system.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.model.PendingAction.ActionType;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.database.model.SuccessionRecord.SuccessionMethod;
import pet.imperial.system.location.LocationReporter.LocationSnapshot;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.MessageFormatter;
import pet.imperial.system.util.TimeUtil;

import java.awt.Color;
import java.util.logging.Logger;

public class DiscordAnnouncementManager {

    private static final int IMPERIAL_GOLD = 0xD4AF37;
    private static final int SUCCESSION_CRIMSON = 0x9B2226;
    private static final int SLATE_GRAY = 0x6C757D;

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final Logger logger;

    public DiscordAnnouncementManager(ImperialSystem plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.logger = plugin.getLogger();
    }

    public void sendRankChangeAnnouncement(PlayerRecord target, Rank previousRank, Rank newRank, int tsarGeneration, String actionLabel, String actorTag) {
        sendRankChangeAnnouncement(target, previousRank, newRank, tsarGeneration, actionLabel, actorTag, false);
    }

    public void sendRankChangeAnnouncement(PlayerRecord target, Rank previousRank, Rank newRank, int tsarGeneration, String actionLabel, String actorTag, boolean throneBecameVacant) {
        String mention = target.discordId() != null ? "<@" + target.discordId() + ">" : target.minecraftName();
        String newTitle = MessageFormatter.formatRankTitle(newRank, tsarGeneration);
        String oldTitle = previousRank != null ? previousRank.getDisplayName() : "없음";
        String nowText = TimeUtil.formatDateTime(TimeUtil.nowEpochMillis(), configManager.getTimezone());

        StringBuilder desc = new StringBuilder();
        desc.append("대상: ").append(mention).append(" (`").append(target.minecraftName()).append("`)\n")
                .append("변동: ").append(oldTitle).append(" → **").append(newTitle).append("**\n")
                .append("구분: ").append(actionLabel).append("\n")
                .append("처리자: ").append(actorTag).append("\n")
                .append("시각: ").append(nowText);
        if (throneBecameVacant) {
            desc.append("\n\n왕위가 공석으로 전환되었습니다.");
        }

        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(newRank).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "계급 변동", desc.toString(), color);
    }

    public void sendTsarAppointedAnnouncement(PlayerRecord tsar, int generation, String reason) {
        sendTsarAppointedAnnouncement(tsar, generation, reason, null);
    }

    public void sendTsarAppointedAnnouncement(PlayerRecord tsar, int generation, String reason, PlayerRecord displacedTsar) {
        String mention = tsar.discordId() != null ? "<@" + tsar.discordId() + ">" : tsar.minecraftName();
        StringBuilder desc = new StringBuilder();
        desc.append(mention).append(" (`").append(tsar.minecraftName()).append("`) → **제").append(generation).append("대 차르**\n")
                .append("사유: ").append(reason);
        if (displacedTsar != null) {
            String prevMention = displacedTsar.discordId() != null ? "<@" + displacedTsar.discordId() + ">" : displacedTsar.minecraftName();
            desc.append("\n기존 차르: ").append(prevMention).append(" (`").append(displacedTsar.minecraftName())
                    .append("`) → **").append(displacedTsar.rank().getDisplayName()).append("**");
        }
        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "제" + generation + "대 차르 임명", desc.toString(), color);
    }

    public void sendSuccessionAnnouncement(int previousGen,
                                           int newGen,
                                           PlayerRecord newTsar,
                                           String causeDescription,
                                           SuccessionMethod method,
                                           String killerName) {
        String mention = newTsar.discordId() != null ? "<@" + newTsar.discordId() + ">" : newTsar.minecraftName();
        String prevLabel = previousGen > 0 ? "제" + previousGen + "대 차르" : "기존 차르";

        StringBuilder body = new StringBuilder();
        switch (method) {
            case PLAYER_KILL -> body.append(prevLabel).append(" 사망: **").append(causeDescription).append("**\n")
                    .append("새 차르: ").append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **제").append(newGen).append("대 차르**");
            case RANDOM_AFTER_KILLER_UNVERIFIED -> body.append(prevLabel).append(" 사망: **").append(causeDescription).append("**\n")
                    .append("처치자(`").append(killerName != null ? killerName : "미상").append("`) 미연동 → 무작위 선정\n")
                    .append("새 차르: ").append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **제").append(newGen).append("대 차르**");
            case VACANCY_FILLED_ON_JOIN -> body.append("공석 복구 (적격자 접속 → 무작위 선정)\n")
                    .append("새 차르: ").append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **제").append(newGen).append("대 차르**");
            default -> body.append(prevLabel).append(" 사망: **").append(causeDescription).append("**\n")
                    .append("무작위 선정 → 새 차르: ").append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **제").append(newGen).append("대 차르**");
        }

        sendOrQueue("succession", ActionType.SEND_SUCCESSION, "왕위 계승", body.toString(), SUCCESSION_CRIMSON);
    }

    public void sendVacancyAnnouncement(int previousGen, String causeDescription, boolean killerUnverified) {
        String prevLabel = previousGen > 0 ? "제" + previousGen + "대 차르" : "기존 차르";
        StringBuilder body = new StringBuilder();
        body.append(prevLabel).append(" 사망: **").append(causeDescription).append("**\n");
        if (killerUnverified) {
            body.append("처치자 미연동 · ");
        }
        body.append("적격 후보자 없음 → **왕위 공석**\n")
                .append("적격자 접속 시 자동으로 선출됩니다.");

        sendOrQueue("succession", ActionType.SEND_SUCCESSION, "왕위 공석", body.toString(), SLATE_GRAY);
    }

    public void sendLocationReport(LocationSnapshot snapshot) {
        String mention = snapshot.discordId() != null ? "<@" + snapshot.discordId() + ">" : snapshot.minecraftName();
        String desc = "군주: " + mention + " (`" + snapshot.minecraftName() + "`)\n"
                + "좌표: X `" + snapshot.x() + "` / Y `" + snapshot.y() + "` / Z `" + snapshot.z() + "`\n"
                + "차원: **" + snapshot.dimension() + "**\n"
                + "시각: " + snapshot.formattedTime();

        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "차르 위치", desc, color);
    }

    public void sendResetAnnouncement(String actorTag, int affectedCount) {
        String nowText = TimeUtil.formatDateTime(TimeUtil.nowEpochMillis(), configManager.getTimezone());
        String desc = "차르 대수가 초기화되었으며 인증된 모든 인원(" + affectedCount + "명)이 **신민**으로 변경되었습니다.\n"
                + "처리자: " + actorTag + "\n"
                + "시각: " + nowText + "\n"
                + "다음 차르 임명 시 **제1대 차르**부터 시작합니다.";
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "초기화", desc, SLATE_GRAY);
    }

    private void sendOrQueue(String channelType, ActionType actionType, String title, String description, int colorRgb) {
        if (!sendRawEmbedNow(channelType, title, description, colorRgb)) {
            if (plugin.getPendingActionManager() != null) {
                plugin.getPendingActionManager().enqueueAnnouncement(actionType, channelType, title, description, colorRgb);
            }
        }
    }

    public boolean sendRawEmbedNow(String channelType, String title, String description, int colorRgb) {
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady()) {
            return false;
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return false;
        }
        String channelId = "succession".equalsIgnoreCase(channelType)
                ? configManager.getSuccessionChannelId()
                : configManager.getAnnouncementChannelId();
        if (!ConfigManager.isValidSnowflake(channelId)) {
            logger.warning("[DiscordAnnouncement] 채널 ID가 유효하지 않습니다: " + channelType);
            return false;
        }
        TextChannel channel = guild.getTextChannelById(channelId);
        if (channel == null) {
            logger.warning("[DiscordAnnouncement] 채널을 찾을 수 없습니다: " + channelType + " (" + channelId + ")");
            return false;
        }

        try {
            EmbedBuilder embed = new EmbedBuilder()
                    .setTitle(title)
                    .setDescription(description)
                    .setColor(new Color(colorRgb & 0xFFFFFF));
            channel.sendMessageEmbeds(embed.build()).complete();
            return true;
        } catch (Exception ex) {
            logger.warning("[DiscordAnnouncement] 공지 전송 실패 (" + channelType + "): " + ex.getMessage());
            return false;
        }
    }
}
