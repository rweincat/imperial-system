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
            logger.info("[Discord] Discord bot is disabled in configuration.");
            permanentlyDisabled = true;
            return false;
        }
        String token = configManager.getDiscordToken();
        if (ConfigManager.isPlaceholder(token)) {
            logger.warning("[Discord] Bot token is not configured. Minecraft features will continue to run.");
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
            logger.info("[Discord] Bot connected and ready.");
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logger.warning("[Discord] Interrupted while waiting for bot startup.");
            return false;
        } catch (Exception ex) {
            // Avoid accidentally dumping token strings if an exception echoes config
            logger.warning("[Discord] Bot connection failed (" + ex.getClass().getSimpleName() + "): "
                    + sanitizeError(ex.getMessage(), token)
                    + " — Minecraft server stays online and will retry periodically.");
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
            logger.warning("[Discord] Configured guild ID (" + configManager.getDiscordGuildId() + ") was not found.");
            return;
        }
        String announcementId = configManager.getAnnouncementChannelId();
        if (!ConfigManager.isValidSnowflake(announcementId) || guild.getTextChannelById(announcementId) == null) {
            logger.warning("[Discord] Invalid announcement channel ID: " + announcementId);
        }
        String successionId = configManager.getSuccessionChannelId();
        if (!ConfigManager.isValidSnowflake(successionId) || guild.getTextChannelById(successionId) == null) {
            logger.warning("[Discord] Invalid succession channel ID: " + successionId);
        }
        for (Rank rank : Rank.values()) {
            String roleId = configManager.getRoleId(rank);
            if (!ConfigManager.isValidSnowflake(roleId) || guild.getRoleById(roleId) == null) {
                logger.warning("[Discord] Invalid rank role ID: " + rank.name() + " (" + roleId + ")");
            }
        }
        // Load guild members so cached guild membership checks work reliably
        guild.loadMembers().onSuccess(members ->
                logger.info("[Discord] Loaded guild member cache: " + members.size() + " member(s).")
        ).onError(err ->
                logger.warning("[Discord] Failed to load guild member cache: " + err.getMessage())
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
            logger.warning("[Discord] Error during bot shutdown: " + ex.getMessage());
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
            return "Unknown error";
        }
        if (token != null && !token.isEmpty()) {
            return msg.replace(token, "[REDACTED]");
        }
        return msg;
    }
}
