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
            return new RefreshResult(false, "제국 인원 명부 기능이 비활성화되어 있습니다.", null);
        }
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady()) {
            return new RefreshResult(false, "Discord 봇이 아직 연결되지 않았습니다.", null);
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return new RefreshResult(false, "설정된 Discord 서버를 찾을 수 없습니다.", null);
        }

        if (!refreshLock.tryLock()) {
            return new RefreshResult(true, "명부 갱신이 이미 진행 중입니다.", imperialRepository.getState().registryChannelId());
        }

        try {
            ImperialState state = imperialRepository.getState();
            TextChannel channel = resolveChannel(guild, state.registryChannelId(), createChannelIfMissing);
            if (channel == null) {
                if (!createChannelIfMissing) {
                    return new RefreshResult(false, "아직 인원 명부 채널이 생성되지 않았습니다. `!리스트` 명령어로 생성하세요.", null);
                }
                return new RefreshResult(false, "인원 명부 채널 생성에 실패했습니다. 봇의 Manage Channels 권한을 확인하세요.", null);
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
                        return new RefreshResult(true, "제국 인원 명부가 갱신되었습니다.", channel.getId());
                    }
                } catch (ErrorResponseException ex) {
                    if (ex.getErrorResponse() == ErrorResponse.UNKNOWN_CHANNEL && createChannelIfMissing) {
                        channel = createFreshChannel(guild);
                        if (channel == null) {
                            return new RefreshResult(false, "인원 명부 채널 재생성에 실패했습니다. 봇의 Manage Channels 권한을 확인하세요.", null);
                        }
                        sameChannel = false;
                    } else if (ex.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                        logger.warning("[Registry] 명부 메시지 조회 실패 (" + reason + "): " + ex.getMessage());
                    }
                }
            }

            try {
                Message sent = sendRegistryEmbed(channel, embeds);
                imperialRepository.updateRegistryIds(channel.getId(), sent.getId());
                return new RefreshResult(true,
                        sameChannel ? "제국 인원 명부가 갱신되었습니다." : "삭제된 인원 명부 채널을 새로 만들고 명부를 등록했습니다.",
                        channel.getId());
            } catch (ErrorResponseException ex) {
                if (ex.getErrorResponse() == ErrorResponse.UNKNOWN_CHANNEL && createChannelIfMissing) {
                    TextChannel recreated = createFreshChannel(guild);
                    if (recreated == null) {
                        return new RefreshResult(false, "인원 명부 채널 재생성에 실패했습니다. 봇의 Manage Channels 권한을 확인하세요.", null);
                    }
                    Message sent = sendRegistryEmbed(recreated, embeds);
                    imperialRepository.updateRegistryIds(recreated.getId(), sent.getId());
                    return new RefreshResult(true, "삭제된 인원 명부 채널을 새로 만들고 명부를 등록했습니다.", recreated.getId());
                }
                throw ex;
            }
        } catch (Exception ex) {
            logger.warning("[Registry] 명부 갱신 오류 (" + reason + "): " + ex.getMessage());
            return new RefreshResult(false, "명부 갱신 중 오류가 발생했습니다: " + ex.getMessage(), null);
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
            logger.warning("[Registry] 봇에 MANAGE_CHANNEL 권한이 없어 인원 명부 채널을 생성할 수 없습니다.");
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
            logger.warning("[Registry] 봇에 MANAGE_CHANNEL 권한이 없어 인원 명부 채널을 생성할 수 없습니다.");
            return null;
        }
        String channelName = configManager.getRegistryChannelName();
        TextChannel created = guild.createTextChannel(channelName)
                .setTopic("제국에 등록된 모든 인증 플레이어와 현재 계급을 표시합니다.")
                .complete();
        logger.info("[Registry] 제국 인원 명부 채널 생성 완료: #" + created.getName() + " (" + created.getId() + ")");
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
                full.append("없음\n\n");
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
        String footer = "총 인원: " + total + "명  ·  최종 갱신: " + updatedTime;
        int embedColor = plugin.getRoleColorManager() != null
                ? plugin.getRoleColorManager().getColor(Rank.TSAR).value()
                : IMPERIAL_GOLD;

        List<MessageEmbed> embeds = new ArrayList<>();
        String content = full.toString().trim();
        if (content.length() <= MAX_EMBED_DESC) {
            embeds.add(new EmbedBuilder()
                    .setTitle("리스트")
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
                        .setTitle(part == 1 ? "리스트" : "리스트 (" + part + ")")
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
                    .setTitle(part == 1 ? "리스트" : "리스트 (" + part + ")")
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
            logger.warning("[Registry] 온라인 플레이어 목록 스냅샷 실패: " + ex.getMessage());
            return Collections.emptyMap();
        }
    }
}
