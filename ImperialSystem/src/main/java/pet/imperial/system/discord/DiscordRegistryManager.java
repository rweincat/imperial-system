package pet.imperial.system.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.bukkit.Bukkit;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.MessageFormatter;
import pet.imperial.system.util.TimeUtil;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Logger;
import java.util.stream.Collectors;

public class DiscordRegistryManager {

    private static final int MAX_EMBED_DESC = 3800;
    private static final int IMPERIAL_GOLD = 0xD4AF37;

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;
    private final Logger logger;
    private final ReentrantLock refreshLock = new ReentrantLock();

    public record RefreshResult(boolean success, String message, String channelId) {
    }

    public DiscordRegistryManager(ImperialSystem plugin,
                                  ConfigManager configManager,
                                  PlayerRepository playerRepository,
                                  ImperialRepository imperialRepository) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
        this.logger = plugin.getLogger();
    }

    public void requestRefresh(String reason) {
        if (!configManager.isRegistryEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> refreshRegistry(false, reason));
    }

    public RefreshResult refreshRegistry(boolean createChannelIfMissing, String reason) {
        if (!configManager.isRegistryEnabled()) {
            return new RefreshResult(false, I18n.text(
                    "The imperial registry feature is disabled.",
                    "제국 인원 명부 기능이 비활성화되어 있습니다."), null);
        }
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady()) {
            return new RefreshResult(false, I18n.text(
                    "The Discord bot is not connected yet.",
                    "Discord 봇이 아직 연결되지 않았습니다."), null);
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return new RefreshResult(false, I18n.text(
                    "The configured Discord server was not found.",
                    "설정된 Discord 서버를 찾을 수 없습니다."), null);
        }

        if (!refreshLock.tryLock()) {
            return new RefreshResult(true, I18n.text(
                    "A registry refresh is already in progress.",
                    "명부 갱신이 이미 진행 중입니다."), imperialRepository.getState().registryChannelId());
        }

        try {
            ImperialState state = imperialRepository.getState();
            TextChannel channel = resolveChannel(guild, state.registryChannelId(), createChannelIfMissing);
            if (channel == null) {
                if (!createChannelIfMissing) {
                    return new RefreshResult(false, I18n.text(
                            "The registry channel has not been created yet. Run `!list` to create it.",
                            "아직 인원 명부 채널이 생성되지 않았습니다. `!리스트` 명령어로 생성하세요."), null);
                }
                return new RefreshResult(false, I18n.text(
                        "Failed to create the registry channel. Check the bot's Manage Channels permission.",
                        "인원 명부 채널 생성에 실패했습니다. 봇의 Manage Channels 권한을 확인하세요."), null);
            }

            List<MessageEmbed> embeds = buildRegistryEmbeds(state);
            boolean sameChannel = channel.getId().equals(state.registryChannelId());
            String messageId = sameChannel ? state.registryMessageId() : null;

            if (ConfigManager.isValidSnowflake(messageId)) {
                try {
                    Message existing = channel.retrieveMessageById(messageId).complete();
                    if (existing != null) {
                        var editAction = existing.editMessageEmbeds(embeds);
                        if (configManager.isRegistrySuppressMentions()) {
                            editAction = editAction.setAllowedMentions(Collections.emptyList());
                        }
                        editAction.complete();
                        imperialRepository.updateRegistryIds(channel.getId(), existing.getId());
                        return new RefreshResult(true, I18n.text(
                                "Imperial registry updated.",
                                "제국 인원 명부가 갱신되었습니다."), channel.getId());
                    }
                } catch (ErrorResponseException ex) {
                    if (ex.getErrorResponse() == ErrorResponse.UNKNOWN_CHANNEL && createChannelIfMissing) {
                        channel = createFreshChannel(guild);
                        if (channel == null) {
                            return new RefreshResult(false, I18n.text(
                                    "Failed to recreate the registry channel. Check the bot's Manage Channels permission.",
                                    "인원 명부 채널 재생성에 실패했습니다. 봇의 Manage Channels 권한을 확인하세요."), null);
                        }
                        sameChannel = false;
                    } else if (ex.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                        logger.warning("[Registry] Failed to retrieve registry message (" + reason + "): " + ex.getMessage());
                    }
                }
            }

            try {
                Message sent = sendRegistryEmbed(channel, embeds);
                imperialRepository.updateRegistryIds(channel.getId(), sent.getId());
                return new RefreshResult(true,
                        sameChannel
                                ? I18n.text("Imperial registry updated.", "제국 인원 명부가 갱신되었습니다.")
                                : I18n.text("Recreated the deleted registry channel and posted the registry.",
                                        "삭제된 인원 명부 채널을 새로 만들고 명부를 등록했습니다."),
                        channel.getId());
            } catch (ErrorResponseException ex) {
                if (ex.getErrorResponse() == ErrorResponse.UNKNOWN_CHANNEL && createChannelIfMissing) {
                    TextChannel recreated = createFreshChannel(guild);
                    if (recreated == null) {
                        return new RefreshResult(false, I18n.text(
                                "Failed to recreate the registry channel. Check the bot's Manage Channels permission.",
                                "인원 명부 채널 재생성에 실패했습니다. 봇의 Manage Channels 권한을 확인하세요."), null);
                    }
                    Message sent = sendRegistryEmbed(recreated, embeds);
                    imperialRepository.updateRegistryIds(recreated.getId(), sent.getId());
                    return new RefreshResult(true, I18n.text(
                            "Recreated the deleted registry channel and posted the registry.",
                            "삭제된 인원 명부 채널을 새로 만들고 명부를 등록했습니다."), recreated.getId());
                }
                throw ex;
            }
        } catch (Exception ex) {
            logger.warning("[Registry] Error refreshing registry (" + reason + "): " + ex.getMessage());
            return new RefreshResult(false, I18n.text(
                    "Error while updating registry: ",
                    "명부 갱신 중 오류가 발생했습니다: ") + ex.getMessage(), null);
        } finally {
            refreshLock.unlock();
        }
    }

    private Message sendRegistryEmbed(TextChannel channel, List<MessageEmbed> embeds) {
        var sendAction = channel.sendMessageEmbeds(embeds);
        if (configManager.isRegistrySuppressMentions()) {
            sendAction = sendAction.setAllowedMentions(Collections.emptyList());
        }
        return sendAction.complete();
    }

    private TextChannel resolveChannel(Guild guild, String savedChannelId, boolean createIfMissing) {
        if (ConfigManager.isValidSnowflake(savedChannelId)) {
            TextChannel existing = guild.getTextChannelById(savedChannelId);
            if (existing != null) {
                return existing;
            }
        }

        if (!createIfMissing) {
            return null;
        }

        if (!guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL)) {
            logger.warning("[Registry] Bot is missing MANAGE_CHANNEL permission; cannot create registry channel.");
            return null;
        }

        String channelName = configManager.getRegistryChannelName();
        List<TextChannel> matching = guild.getTextChannelsByName(channelName, true);
        if (!matching.isEmpty()) {
            return matching.get(0);
        }

        return createFreshChannel(guild);
    }

    private TextChannel createFreshChannel(Guild guild) {
        if (!guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL)) {
            logger.warning("[Registry] Bot is missing MANAGE_CHANNEL permission; cannot create registry channel.");
            return null;
        }
        String channelName = configManager.getRegistryChannelName();
        TextChannel created = guild.createTextChannel(channelName)
                .setTopic(I18n.text(
                        "Displays all verified players and their current imperial ranks.",
                        "제국에 등록된 모든 인증 플레이어와 현재 계급을 표시합니다."))
                .complete();
        logger.info("[Registry] Created registry channel: #" + created.getName() + " (" + created.getId() + ")");
        return created;
    }

    private List<MessageEmbed> buildRegistryEmbeds(ImperialState state) {
        List<PlayerRecord> allVerified = playerRepository.findAllVerified();
        List<PlayerRecord> filtered;
        if (configManager.isRegistryIncludeOffline()) {
            filtered = allVerified;
        } else {
            Map<UUID, Boolean> onlineMap = snapshotOnlineUuidsSafely();
            filtered = allVerified.stream()
                    .filter(r -> onlineMap.containsKey(r.uuid()))
                    .toList();
        }

        StringBuilder full = new StringBuilder();

        int total = 0;
        for (Rank rank : Rank.values()) {
            List<PlayerRecord> group = filtered.stream()
                    .filter(r -> r.rank() == rank)
                    .sorted(Comparator.comparing(PlayerRecord::minecraftName, String.CASE_INSENSITIVE_ORDER))
                    .toList();

            full.append("**").append(rank.getDisplayName()).append("**\n");
            if (group.isEmpty()) {
                full.append(I18n.none()).append("\n\n");
            } else {
                for (PlayerRecord rec : group) {
                    String roleLabel = MessageFormatter.formatRankTitle(rank, state.tsarGeneration());
                    full.append("<@").append(rec.discordId()).append("> - ")
                            .append(rec.minecraftName())
                            .append(" (").append(roleLabel).append(")\n");
                    total++;
                }
                full.append("\n");
            }
        }

        String updatedTime = TimeUtil.formatTimeOnly(TimeUtil.nowEpochMillis(), configManager.getTimezone());
        String footer = I18n.text(
                "Total: " + total + "  ·  Updated: " + updatedTime,
                "총 인원: " + total + "명  ·  최종 갱신: " + updatedTime);
        int embedColor = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;
        String baseTitle = I18n.text("Registry", "리스트");

        List<MessageEmbed> embeds = new ArrayList<>();
        String content = full.toString().trim();
        if (content.length() <= MAX_EMBED_DESC) {
            embeds.add(new EmbedBuilder()
                    .setTitle(baseTitle)
                    .setDescription(content)
                    .setFooter(footer)
                    .setColor(new Color(embedColor & 0xFFFFFF))
                    .build());
            return embeds;
        }

        // Split cleanly by lines if description exceeds Discord's embed limit
        String[] lines = content.split("\n");
        StringBuilder chunk = new StringBuilder();
        int part = 1;
        for (String line : lines) {
            if (chunk.length() + line.length() + 1 > MAX_EMBED_DESC && !chunk.isEmpty()) {
                embeds.add(new EmbedBuilder()
                        .setTitle(part == 1 ? baseTitle : baseTitle + " (" + part + ")")
                        .setDescription(chunk.toString().trim())
                        .setColor(new Color(embedColor & 0xFFFFFF))
                        .build());
                chunk.setLength(0);
                part++;
                if (embeds.size() >= 9) {
                    break;
                }
            }
            chunk.append(line).append("\n");
        }
        if (!chunk.isEmpty()) {
            embeds.add(new EmbedBuilder()
                    .setTitle(part == 1 ? baseTitle : baseTitle + " (" + part + ")")
                    .setDescription(chunk.toString().trim())
                    .setFooter(footer)
                    .setColor(new Color(embedColor & 0xFFFFFF))
                    .build());
        }
        return embeds;
    }

    private Map<UUID, Boolean> snapshotOnlineUuidsSafely() {
        if (Bukkit.isPrimaryThread()) {
            return Bukkit.getOnlinePlayers().stream()
                    .collect(Collectors.toMap(p -> p.getUniqueId(), p -> true, (a, b) -> a));
        }
        try {
            return Bukkit.getScheduler().callSyncMethod(plugin, () ->
                    Bukkit.getOnlinePlayers().stream()
                            .collect(Collectors.toMap(p -> p.getUniqueId(), p -> true, (a, b) -> a))
            ).get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception ex) {
            logger.warning("[Registry] Failed to snapshot online players: " + ex.getMessage());
            return Collections.emptyMap();
        }
    }
}
