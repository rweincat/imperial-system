package pet.imperial.system.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.model.PendingAction.ActionType;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.database.model.SuccessionRecord.SuccessionMethod;
import pet.imperial.system.i18n.I18n;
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
        String oldTitle = previousRank != null ? previousRank.getDisplayName() : I18n.none();
        String nowText = TimeUtil.formatDateTime(TimeUtil.nowEpochMillis(), configManager.getTimezone());

        StringBuilder desc = new StringBuilder();
        desc.append(I18n.text("Target: ", "대상: ")).append(mention).append(" (`").append(target.minecraftName()).append("`)\n")
                .append(I18n.text("Change: ", "변동: ")).append(oldTitle).append(" → **").append(newTitle).append("**\n")
                .append(I18n.text("Type: ", "구분: ")).append(actionLabel).append("\n")
                .append(I18n.text("By: ", "처리자: ")).append(actorTag).append("\n")
                .append(I18n.text("Time: ", "시각: ")).append(nowText);
        if (throneBecameVacant) {
            desc.append(I18n.text(
                    "\n\nThe throne is now vacant.",
                    "\n\n왕위가 공석으로 전환되었습니다."));
        }

        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(newRank).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT,
                I18n.text("Rank Change", "계급 변동"), desc.toString(), color);
    }

    public void sendTsarAppointedAnnouncement(PlayerRecord tsar, int generation, String reason) {
        sendTsarAppointedAnnouncement(tsar, generation, reason, null);
    }

    public void sendTsarAppointedAnnouncement(PlayerRecord tsar, int generation, String reason, PlayerRecord displacedTsar) {
        String mention = tsar.discordId() != null ? "<@" + tsar.discordId() + ">" : tsar.minecraftName();
        String genLabel = I18n.tsarOrdinal(generation);
        StringBuilder desc = new StringBuilder();
        desc.append(mention).append(" (`").append(tsar.minecraftName()).append("`) → **").append(genLabel).append("**\n")
                .append(I18n.text("Reason: ", "사유: ")).append(reason);
        if (displacedTsar != null) {
            String prevMention = displacedTsar.discordId() != null ? "<@" + displacedTsar.discordId() + ">" : displacedTsar.minecraftName();
            desc.append(I18n.text("\nPrevious Tsar: ", "\n기존 차르: "))
                    .append(prevMention).append(" (`").append(displacedTsar.minecraftName())
                    .append("`) → **").append(displacedTsar.rank().getDisplayName()).append("**");
        }
        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT,
                I18n.text(genLabel + " Appointed", genLabel + " 임명"), desc.toString(), color);
    }

    public void sendSuccessionAnnouncement(int previousGen,
                                           int newGen,
                                           PlayerRecord newTsar,
                                           String causeDescription,
                                           SuccessionMethod method,
                                           String killerName) {
        String mention = newTsar.discordId() != null ? "<@" + newTsar.discordId() + ">" : newTsar.minecraftName();
        String prevLabel = previousGen > 0
                ? I18n.tsarOrdinal(previousGen)
                : I18n.text("Previous Tsar", "기존 차르");
        String newLabel = I18n.tsarOrdinal(newGen);

        StringBuilder body = new StringBuilder();
        switch (method) {
            case PLAYER_KILL -> body.append(prevLabel).append(I18n.text(" died: **", " 사망: **")).append(causeDescription).append("**\n")
                    .append(I18n.text("New Tsar: ", "새 차르: ")).append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **").append(newLabel).append("**");
            case RANDOM_AFTER_KILLER_UNVERIFIED -> body.append(prevLabel).append(I18n.text(" died: **", " 사망: **")).append(causeDescription).append("**\n")
                    .append(I18n.text(
                            "Killer (`" + (killerName != null ? killerName : I18n.unknown()) + "`) unverified → random selection\n",
                            "처치자(`" + (killerName != null ? killerName : I18n.unknown()) + "`) 미연동 → 무작위 선정\n"))
                    .append(I18n.text("New Tsar: ", "새 차르: ")).append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **").append(newLabel).append("**");
            case VACANCY_FILLED_ON_JOIN -> body.append(I18n.text(
                            "Vacancy filled (eligible player joined → random selection)\n",
                            "공석 복구 (적격자 접속 → 무작위 선정)\n"))
                    .append(I18n.text("New Tsar: ", "새 차르: ")).append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **").append(newLabel).append("**");
            default -> body.append(prevLabel).append(I18n.text(" died: **", " 사망: **")).append(causeDescription).append("**\n")
                    .append(I18n.text("Random selection → New Tsar: ", "무작위 선정 → 새 차르: "))
                    .append(mention).append(" (`").append(newTsar.minecraftName())
                    .append("`) — **").append(newLabel).append("**");
        }

        sendOrQueue("succession", ActionType.SEND_SUCCESSION,
                I18n.text("Imperial Succession", "왕위 계승"), body.toString(), SUCCESSION_CRIMSON);
    }

    public void sendVacancyAnnouncement(int previousGen, String causeDescription, boolean killerUnverified) {
        String prevLabel = previousGen > 0
                ? I18n.tsarOrdinal(previousGen)
                : I18n.text("Previous Tsar", "기존 차르");
        StringBuilder body = new StringBuilder();
        body.append(prevLabel).append(I18n.text(" died: **", " 사망: **")).append(causeDescription).append("**\n");
        if (killerUnverified) {
            body.append(I18n.text("Killer unverified · ", "처치자 미연동 · "));
        }
        body.append(I18n.text(
                "No eligible candidate → **Throne Vacant**\nA successor will be chosen automatically when an eligible player joins.",
                "적격 후보자 없음 → **왕위 공석**\n적격자 접속 시 자동으로 선출됩니다."));

        sendOrQueue("succession", ActionType.SEND_SUCCESSION,
                I18n.text("Throne Vacant", "왕위 공석"), body.toString(), SLATE_GRAY);
    }

    public void sendLocationReport(LocationSnapshot snapshot) {
        String mention = snapshot.discordId() != null ? "<@" + snapshot.discordId() + ">" : snapshot.minecraftName();
        String desc = I18n.text("Monarch: ", "군주: ") + mention + " (`" + snapshot.minecraftName() + "`)\n"
                + I18n.text("Coords: ", "좌표: ") + "X `" + snapshot.x() + "` / Y `" + snapshot.y() + "` / Z `" + snapshot.z() + "`\n"
                + I18n.text("Dimension: **", "차원: **") + snapshot.dimension() + "**\n"
                + I18n.text("Time: ", "시각: ") + snapshot.formattedTime();

        int color = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT,
                I18n.text("Tsar Location", "차르 위치"), desc, color);
    }

    public void sendResetAnnouncement(String actorTag, int affectedCount) {
        String nowText = TimeUtil.formatDateTime(TimeUtil.nowEpochMillis(), configManager.getTimezone());
        String desc = I18n.text(
                "The Tsar generation has been reset and all verified players (" + affectedCount + ") were set to **Subject**.\n"
                        + "By: " + actorTag + "\n"
                        + "Time: " + nowText + "\n"
                        + "The next Tsar appointment will start at **Gen 1 Tsar**.",
                "차르 대수가 초기화되었으며 인증된 모든 인원(" + affectedCount + "명)이 **신민**으로 변경되었습니다.\n"
                        + "처리자: " + actorTag + "\n"
                        + "시각: " + nowText + "\n"
                        + "다음 차르 임명 시 **제1대 차르**부터 시작합니다.");
        sendOrQueue("announcements", ActionType.SEND_ANNOUNCEMENT,
                I18n.text("Empire Reset", "초기화"), desc, SLATE_GRAY);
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
            logger.warning("[DiscordAnnouncement] Invalid channel ID for: " + channelType);
            return false;
        }
        TextChannel channel = guild.getTextChannelById(channelId);
        if (channel == null) {
            logger.warning("[DiscordAnnouncement] Channel not found: " + channelType + " (" + channelId + ")");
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
            logger.warning("[DiscordAnnouncement] Failed to send announcement (" + channelType + "): " + ex.getMessage());
            return false;
        }
    }
}
