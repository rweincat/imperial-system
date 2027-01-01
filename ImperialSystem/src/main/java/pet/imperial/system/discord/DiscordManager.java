package pet.imperial.system.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.ranks.Rank;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public class DiscordManager {

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final DiscordCommandHandler commandHandler;
    private final Logger logger;

    private volatile JDA jda;
    private volatile boolean shuttingDown;
    private final AtomicBoolean starting = new AtomicBoolean(false);
    private volatile boolean permanentlyDisabled;

    public DiscordManager(ImperialSystem plugin,
                          ConfigManager configManager,
                          DiscordCommandHandler commandHandler) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.commandHandler = commandHandler;
        this.logger = plugin.getLogger();
    }

    public boolean start() {
        if (!configManager.isDiscordEnabled()) {
            logger.info("[Discord] 설정에 의해 Discord 봇을 시작하지 않습니다.");
            permanentlyDisabled = true;
            return false;
        }
        String token = configManager.getDiscordToken();
        if (ConfigManager.isPlaceholder(token)) {
            logger.warning("[Discord] Bot 토큰이 설정되지 않았습니다. Minecraft 기능은 계속 작동합니다.");
            permanentlyDisabled = true;
            return false;
        }
        if (isReady() || !starting.compareAndSet(false, true)) {
            return isReady();
        }

        shuttingDown = false;
        try {
            // Never log the bot token!
            this.jda = JDABuilder.createDefault(token)
                    .enableIntents(
                            GatewayIntent.GUILD_MESSAGES,
                            GatewayIntent.GUILD_MEMBERS,
                            GatewayIntent.MESSAGE_CONTENT
                    )
                    .setMemberCachePolicy(MemberCachePolicy.ALL)
                    .enableCache(CacheFlag.ROLE_TAGS)
                    .setAutoReconnect(true)
                    .addEventListeners(commandHandler)
                    .build();

            this.jda.awaitReady();
            verifyConfiguration();
            logger.info("[Discord] 봇 로그인 완료.");
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logger.warning("[Discord] 봇 초기화 대기 중 인터럽트 발생.");
            return false;
        } catch (Exception ex) {
            // Avoid accidentally dumping token strings if an exception echoes config
            logger.warning("[Discord] 봇 연결 실패 (" + ex.getClass().getSimpleName() + "): "
                    + sanitizeError(ex.getMessage(), token)
                    + " — Minecraft 서버는 정상 유지되며 주기적으로 재연결을 시도합니다.");
            shutdown();
            return false;
        } finally {
            starting.set(false);
        }
    }

    public boolean isStarting() {
        return starting.get();
    }

    public boolean canRetryConnect() {
        return !permanentlyDisabled && !shuttingDown && configManager.isDiscordEnabled() && !isReady() && !isStarting();
    }

    private void verifyConfiguration() {
        Guild guild = getGuild();
        if (guild == null) {
            logger.warning("[Discord] 설정된 Guild ID(" + configManager.getDiscordGuildId() + ")를 찾을 수 없습니다.");
            return;
        }
        String announcementId = configManager.getAnnouncementChannelId();
        if (!ConfigManager.isValidSnowflake(announcementId) || guild.getTextChannelById(announcementId) == null) {
            logger.warning("[Discord] 공지 채널 ID가 유효하지 않습니다: " + announcementId);
        }
        String successionId = configManager.getSuccessionChannelId();
        if (!ConfigManager.isValidSnowflake(successionId) || guild.getTextChannelById(successionId) == null) {
            logger.warning("[Discord] 왕위 계승 채널 ID가 유효하지 않습니다: " + successionId);
        }
        for (Rank rank : Rank.values()) {
            String roleId = configManager.getRoleId(rank);
            if (!ConfigManager.isValidSnowflake(roleId) || guild.getRoleById(roleId) == null) {
                logger.warning("[Discord] 계급 역할 ID가 유효하지 않습니다: " + rank.name() + " (" + roleId + ")");
            }
        }
        // Load guild members so cached guild membership checks work reliably
        guild.loadMembers().onSuccess(members ->
                logger.info("[Discord] 서버 멤버 캐시 로드 완료: " + members.size() + "명")
        ).onError(err ->
                logger.warning("[Discord] 서버 멤버 캐시 로드 실패: " + err.getMessage())
        );
    }

    public boolean isReady() {
        return !shuttingDown && jda != null && jda.getStatus() == JDA.Status.CONNECTED;
    }

    public Guild getGuild() {
        JDA current = this.jda;
        if (current == null || !ConfigManager.isValidSnowflake(configManager.getDiscordGuildId())) {
            return null;
        }
        return current.getGuildById(configManager.getDiscordGuildId());
    }

    public boolean isGuildMember(String discordId) {
        Guild guild = getGuild();
        if (guild == null || !ConfigManager.isValidSnowflake(discordId)) {
            return false;
        }
        Member cached = guild.getMemberById(discordId);
        if (cached != null) {
            return true;
        }
        try {
            return guild.retrieveMemberById(discordId).complete() != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    public void shutdown() {
        JDA current = this.jda;
        if (current == null) {
            return;
        }
        try {
            current.shutdown();
            if (!current.awaitShutdown(5, TimeUnit.SECONDS)) {
                current.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            current.shutdownNow();
        } catch (Exception ex) {
            logger.warning("[Discord] 봇 종료 중 예외: " + ex.getMessage());
        } finally {
            this.jda = null;
        }
    }

    public void shutdownPermanently() {
        shuttingDown = true;
        shutdown();
    }

    private String sanitizeError(String msg, String token) {
        if (msg == null) {
            return "원인 불명";
        }
        if (token != null && !token.isEmpty()) {
            return msg.replace(token, "[REDACTED]");
        }
        return msg;
    }
}
