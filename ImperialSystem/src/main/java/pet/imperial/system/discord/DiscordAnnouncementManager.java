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
        desc.append("**[황실 인사 공고]**\n\n")
                .append("대상: ").append(mention).append(" (`").append(target.minecraftName()).append("`)\n")
                .append("변동: ").append(oldTitle).append(" → **").append(newTitle).append("**\n")
                .append("구분: ").append(actionLabel).append("\n")
                .append("처리자: ").append(actorTag).append("\n")
                .append("시각: ").append(nowText).append("\n");
        if (throneBecameVacant) {
            desc.append("\n⚠️ 차르의 직위가 해제되어 **왕위가 공석**으로 유지됩니다. (관리자 박탈/변경 — 자동 선출 미실행)\n");
        }
        desc.append("\n제국 궁정 · 내무 기록관");

        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(newRank).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "제국 계급 변동 공지", desc.toString(), color);
    }

    public void sendTsarAppointedAnnouncement(PlayerRecord tsar, int generation, String reason) {
        sendTsarAppointedAnnouncement(tsar, generation, reason, null);
    }

    public void sendTsarAppointedAnnouncement(PlayerRecord tsar, int generation, String reason, PlayerRecord displacedTsar) {
        String mention = tsar.discordId() != null ? "<@" + tsar.discordId() + ">" : tsar.minecraftName();
        StringBuilder desc = new StringBuilder();
        desc.append("**[황실 칙령]**\n\n")
                .append(mention).append(" (`").append(tsar.minecraftName()).append("`) 님께서 **제").append(generation).append("대 차르**로 즉위하셨습니다.\n")
                .append("사유: ").append(reason).append("\n");
        if (displacedTsar != null) {
            String prevMention = displacedTsar.discordId() != null ? "<@" + displacedTsar.discordId() + ">" : displacedTsar.minecraftName();
            desc.append("선대 차르 ").append(prevMention).append(" (`").append(displacedTsar.minecraftName())
                    .append("`) 님은 **").append(displacedTsar.rank().getDisplayName()).append("**(으)로 전환되었습니다.\n");
        }
        desc.append("\n제국 궁정 · 왕위 계승 기록관");
        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "제" + generation + "대 차르 즉위", desc.toString(), color);
    }

    public void sendSuccessionAnnouncement(int previousGen,
                                           int newGen,
                                           PlayerRecord newTsar,
                                           String causeDescription,
                                           SuccessionMethod method,
                                           String killerName) {
        String mention = newTsar.discordId() != null ? "<@" + newTsar.discordId() + ">" : newTsar.minecraftName();
        String prevLabel = previousGen > 0 ? "제" + previousGen + "대 차르" : "선대 차르";

        StringBuilder body = new StringBuilder();
        body.append("**[황실 긴급 칙령]**\n\n");

        switch (method) {
            case PLAYER_KILL -> body.append("제국의 ").append(prevLabel).append("께서 **")
                    .append(causeDescription).append("**하셨음을 삼가 공표합니다.\n\n")
                    .append("이에 제국의 계승 절차에 따라 ").append(mention)
                    .append(" (`").append(newTsar.minecraftName()).append("`) 님을 **제")
                    .append(newGen).append("대 차르**로 선포합니다.\n\n");
            case RANDOM_AFTER_KILLER_UNVERIFIED -> body.append("제국의 ").append(prevLabel).append("께서 **")
                    .append(causeDescription).append("**하셨음을 삼가 공표합니다.\n\n")
                    .append("처치자(`").append(killerName != null ? killerName : "미상")
                    .append("`)의 Discord 계정이 연동되어 있지 않아 왕실 계승 절차에 따라 무작위 후계자를 선정하였으며, 이에 ")
                    .append(mention).append(" (`").append(newTsar.minecraftName()).append("`) 님을 **제")
                    .append(newGen).append("대 차르**로 선포합니다.\n\n");
            case VACANCY_FILLED_ON_JOIN -> body.append("공석이던 제국의 왕위에 적격 후보자가 접속하여 왕실 계승 절차에 따라 무작위 선정을 진행하였습니다.\n\n")
                    .append("이에 ").append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) 님을 **제").append(newGen).append("대 차르**로 선포합니다.\n\n");
            default -> body.append("제국의 ").append(prevLabel).append("께서 **")
                    .append(causeDescription).append("**(으)로 붕어하셨음을 삼가 공표합니다.\n\n")
                    .append("왕실의 계승 절차에 따라 새로운 군주를 선정하였으며, 이에 ")
                    .append(mention).append(" (`").append(newTsar.minecraftName()).append("`) 님을 **제")
                    .append(newGen).append("대 차르**로 선포합니다.\n\n");
        }

        body.append("새로운 군주의 만수무강과 제국의 영광을 기원합니다.\n\n제국 궁정 · 왕위 계승 기록관");

        sendOrQueue("succession", ActionType.SEND_SUCCESSION, "황실 왕위 계승 공표", body.toString(), SUCCESSION_CRIMSON);
    }

    public void sendVacancyAnnouncement(int previousGen, String causeDescription, boolean killerUnverified) {
        String prevLabel = previousGen > 0 ? "제" + previousGen + "대 차르" : "폐하";
        StringBuilder body = new StringBuilder();
        body.append("**[황실 긴급 칙령]**\n\n")
                .append(prevLabel).append("께서 **").append(causeDescription).append("**(으)로 붕어하셨음을 삼가 공표합니다.\n\n");
        if (killerUnverified) {
            body.append("처치자의 계정이 연동되어 있지 않아 무작위 후계자 선정을 시도했으나, ");
        }
        body.append("현재 새로운 군주를 즉위시킬 적격 후보자가 없어 **왕위가 공석**임을 알립니다.\n")
                .append("적격 후보자가 접속하는 즉시 계승 절차가 자동으로 재개됩니다.\n\n")
                .append("제국 궁정 · 왕위 계승 기록관");

        sendOrQueue("succession", ActionType.SEND_SUCCESSION, "왕위 공석 공표", body.toString(), SLATE_GRAY);
    }

    public void sendLocationReport(LocationSnapshot snapshot) {
        String mention = snapshot.discordId() != null ? "<@" + snapshot.discordId() + ">" : snapshot.minecraftName();
        String desc = "**[황실 소재 보고]**\n\n"
                + "폐하께서 현재 제국 영토 내에 머무르고 계십니다.\n\n"
                + "군주: " + mention + " (`" + snapshot.minecraftName() + "`)\n\n"
                + "위치:\n"
                + "X: `" + snapshot.x() + "`\n"
                + "Y: `" + snapshot.y() + "`\n"
                + "Z: `" + snapshot.z() + "`\n\n"
                + "차원: **" + snapshot.dimension() + "**\n"
                + "보고 시각: " + snapshot.formattedTime() + "\n\n"
                + "제국 궁정 · 황실 소재 기록관";

        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT, "황실 소재 보고", desc, color);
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
