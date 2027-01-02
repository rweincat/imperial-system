package pet.imperial.system.config;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.potion.PotionEffectType;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.TimeUtil;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

public class ConfigManager {

    public record EffectSpec(PotionEffectType type, int amplifier) {
    }

    private final ImperialSystem plugin;
    private final Logger logger;

    private boolean discordEnabled;
    private String discordToken;
    private String discordGuildId;
    private String announcementChannelId;
    private String successionChannelId;
    private final Map<Rank, String> roleIds = new EnumMap<>(Rank.class);

    private boolean verificationEnabled;
    private int codeExpirationMinutes;
    private Rank defaultRank;
    private boolean requireGameCode;
    private int maxFailedAttempts;
    private int lockoutMinutes;

    private final Map<Rank, Integer> maxMembers = new EnumMap<>(Rank.class);
    private final Map<Rank, List<EffectSpec>> rankEffects = new EnumMap<>(Rank.class);

    private boolean successionEnabled;
    private Rank formerTsarRank;
    private int firstGeneration;
    private boolean incrementOnEveryNewTsar;

    private boolean locationEnabled;
    private boolean announceOnJoin;
    private int locationIntervalMinutes;
    private ZoneId timezone;

    private boolean nametagEnabled;
    private boolean syncDiscordRoleColors;
    private boolean showRank;
    private boolean showPlayerName;
    private boolean useRgbTextDisplay;
    private float nametagYOffset;
    private float nametagViewRange;

    private boolean registryEnabled;
    private String registryChannelName;
    private boolean registryAutoCreate;
    private int registryUpdateIntervalMinutes;
    private boolean registryUpdateImmediately;
    private boolean registryIncludeOffline;
    private boolean registrySuppressMentions;

    private String databaseFile;

    public ConfigManager(ImperialSystem plugin) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
    }

    public void load() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();

        discordEnabled = cfg.getBoolean("discord.enabled", true);
        discordToken = sanitize(cfg.getString("discord.token", ""));
        discordGuildId = sanitizeId(cfg.getString("discord.guild-id", ""));
        announcementChannelId = sanitizeId(cfg.getString("discord.channels.announcements", ""));
        successionChannelId = sanitizeId(cfg.getString("discord.channels.succession", ""));

        roleIds.clear();
        for (Rank rank : Rank.values()) {
            roleIds.put(rank, sanitizeId(cfg.getString("discord.roles." + rank.getConfigKey(), "")));
        }

        verificationEnabled = cfg.getBoolean("verification.enabled", true);
        codeExpirationMinutes = Math.max(1, cfg.getInt("verification.code-expiration-minutes", 5));
        defaultRank = Rank.parseOrDefault(cfg.getString("verification.default-rank", "SUBJECT"), Rank.SUBJECT);
        requireGameCode = cfg.getBoolean("verification.require-game-code", false);
        maxFailedAttempts = Math.max(1, cfg.getInt("verification.max-failed-attempts", 5));
        lockoutMinutes = Math.max(1, cfg.getInt("verification.lockout-minutes", 5));

        maxMembers.clear();
        rankEffects.clear();
        for (Rank rank : Rank.values()) {
            String base = "ranks." + rank.getConfigKey();
            int cap = cfg.getInt(base + ".max-members", rank.getDefaultMaxMembers());
            maxMembers.put(rank, cap);

            List<EffectSpec> effects = new ArrayList<>();
            List<Map<?, ?>> rawList = cfg.getMapList(base + ".effects");
            for (Map<?, ?> entry : rawList) {
                Object typeObj = entry.get("type");
                if (typeObj == null) {
                    continue;
                }
                String typeName = String.valueOf(typeObj).trim().toLowerCase(Locale.ROOT);
                PotionEffectType type = Registry.MOB_EFFECT.get(NamespacedKey.minecraft(typeName));
                if (type == null) {
                    logger.warning("[Config] Unknown potion effect type: " + typeName + " (rank: " + rank.name() + ")");
                    continue;
                }
                int amplifier = 0;
                Object ampObj = entry.get("amplifier");
                if (ampObj instanceof Number num) {
                    amplifier = Math.max(0, num.intValue());
                } else if (ampObj != null) {
                    try {
                        amplifier = Math.max(0, Integer.parseInt(String.valueOf(ampObj).trim()));
                    } catch (NumberFormatException ignored) {
                        logger.warning("[Config] Invalid amplifier value: " + ampObj + " (rank: " + rank.name() + ")");
                    }
                }
                effects.add(new EffectSpec(type, amplifier));
            }
            rankEffects.put(rank, List.copyOf(effects));
        }

        successionEnabled = cfg.getBoolean("succession.enabled", true);
        formerTsarRank = Rank.parseOrDefault(cfg.getString("succession.former-tsar-rank", "SUBJECT"), Rank.SUBJECT);
        firstGeneration = Math.max(1, cfg.getInt("succession.generation.first", 1));
        incrementOnEveryNewTsar = cfg.getBoolean("succession.generation.increment-on-every-new-tsar", true);

        locationEnabled = cfg.getBoolean("location.enabled", true);
        announceOnJoin = cfg.getBoolean("location.announce-on-join", true);
        locationIntervalMinutes = Math.max(1, cfg.getInt("location.interval-minutes", 60));
        timezone = TimeUtil.safeZoneId(cfg.getString("location.timezone", "UTC"));

        nametagEnabled = cfg.getBoolean("nametag.enabled", true);
        syncDiscordRoleColors = cfg.getBoolean("nametag.sync-discord-role-colors", true);
        showRank = cfg.getBoolean("nametag.show-rank", true);
        showPlayerName = cfg.getBoolean("nametag.show-player-name", true);
        useRgbTextDisplay = cfg.getBoolean("nametag.use-rgb-text-display", true);
        nametagYOffset = (float) cfg.getDouble("nametag.y-offset", 0.35);
        nametagViewRange = (float) Math.max(0.1, cfg.getDouble("nametag.view-range", 1.0));

        registryEnabled = cfg.getBoolean("registry.enabled", true);
        registryChannelName = sanitize(cfg.getString("registry.channel-name", "imperial-registry"));
        if (registryChannelName.isEmpty()) {
            registryChannelName = "imperial-registry";
        }
        registryAutoCreate = cfg.getBoolean("registry.auto-create", true);
        registryUpdateIntervalMinutes = Math.max(1, cfg.getInt("registry.update-interval-minutes", 5));
        registryUpdateImmediately = cfg.getBoolean("registry.update-immediately-on-change", true);
        registryIncludeOffline = cfg.getBoolean("registry.include-offline-players", true);
        registrySuppressMentions = cfg.getBoolean("registry.suppress-mentions", true);

        databaseFile = sanitize(cfg.getString("database.file", "data.db"));
        if (databaseFile.isEmpty() || databaseFile.contains("..") || databaseFile.contains("/") || databaseFile.contains("\\")) {
            logger.warning("[Config] Invalid database.file value. Falling back to data.db.");
            databaseFile = "data.db";
        }

        validateWarnings();
    }

    private void validateWarnings() {
        if (!discordEnabled) {
            logger.info("[Config] discord.enabled=false — Discord bot is disabled.");
            return;
        }
        if (isPlaceholder(discordToken)) {
            logger.warning("[Config] discord.token is not configured. Check config.yml.");
        }
        if (isPlaceholder(discordGuildId)) {
            logger.warning("[Config] discord.guild-id is not configured.");
        }
        if (isPlaceholder(announcementChannelId)) {
            logger.warning("[Config] discord.channels.announcements is not configured.");
        }
        if (isPlaceholder(successionChannelId)) {
            logger.warning("[Config] discord.channels.succession is not configured.");
        }
        for (Rank rank : Rank.values()) {
            if (isPlaceholder(roleIds.get(rank))) {
                logger.warning("[Config] discord.roles." + rank.getConfigKey() + " is not configured.");
            }
        }
    }

    public static boolean isPlaceholder(String value) {
        return value == null
                || value.isBlank()
                || value.startsWith("YOUR_")
                || value.endsWith("_ID");
    }

    public static boolean isValidSnowflake(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return value.length() >= 15 && value.length() <= 22;
    }

    private String sanitize(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private String sanitizeId(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw.trim()
                .replace("\u200B", "")
                .replace("\uFEFF", "");
        if (cleaned.startsWith("<@&") && cleaned.endsWith(">")) {
            cleaned = cleaned.substring(3, cleaned.length() - 1);
        } else if (cleaned.startsWith("<#") && cleaned.endsWith(">")) {
            cleaned = cleaned.substring(2, cleaned.length() - 1);
        }
        return cleaned.trim();
    }

    public boolean isDiscordEnabled() {
        return discordEnabled;
    }

    public String getDiscordToken() {
        return discordToken;
    }

    public String getDiscordGuildId() {
        return discordGuildId;
    }

    public String getAnnouncementChannelId() {
        return announcementChannelId;
    }

    public String getSuccessionChannelId() {
        return successionChannelId;
    }

    public String getRoleId(Rank rank) {
        return roleIds.getOrDefault(rank, "");
    }

    public Map<Rank, String> getAllRoleIds() {
        return Map.copyOf(roleIds);
    }

    public boolean isVerificationEnabled() {
        return verificationEnabled;
    }

    public int getCodeExpirationMinutes() {
        return codeExpirationMinutes;
    }

    public Rank getDefaultRank() {
        return defaultRank;
    }

    public boolean isRequireGameCode() {
        return requireGameCode;
    }

    public int getMaxFailedAttempts() {
        return maxFailedAttempts;
    }

    public int getLockoutMinutes() {
        return lockoutMinutes;
    }

    public int getMaxMembers(Rank rank) {
        return maxMembers.getOrDefault(rank, rank.getDefaultMaxMembers());
    }

    public List<EffectSpec> getRankEffects(Rank rank) {
        return rankEffects.getOrDefault(rank, List.of());
    }

    public boolean isSuccessionEnabled() {
        return successionEnabled;
    }

    public Rank getFormerTsarRank() {
        return formerTsarRank;
    }

    public int getFirstGeneration() {
        return firstGeneration;
    }

    public boolean isIncrementOnEveryNewTsar() {
        return incrementOnEveryNewTsar;
    }

    public boolean isLocationEnabled() {
        return locationEnabled;
    }

    public boolean isAnnounceOnJoin() {
        return announceOnJoin;
    }

    public int getLocationIntervalMinutes() {
        return locationIntervalMinutes;
    }

    public ZoneId getTimezone() {
        return timezone;
    }

    public boolean isNametagEnabled() {
        return nametagEnabled;
    }

    public boolean isSyncDiscordRoleColors() {
        return syncDiscordRoleColors;
    }

    public boolean isShowRank() {
        return showRank;
    }

    public boolean isShowPlayerName() {
        return showPlayerName;
    }

    public boolean isUseRgbTextDisplay() {
        return useRgbTextDisplay;
    }

    public float getNametagYOffset() {
        return nametagYOffset;
    }

    public float getNametagViewRange() {
        return nametagViewRange;
    }

    public boolean isRegistryEnabled() {
        return registryEnabled;
    }

    public String getRegistryChannelName() {
        return registryChannelName;
    }

    public boolean isRegistryAutoCreate() {
        return registryAutoCreate;
    }

    public int getRegistryUpdateIntervalMinutes() {
        return registryUpdateIntervalMinutes;
    }

    public boolean isRegistryUpdateImmediately() {
        return registryUpdateImmediately;
    }

    public boolean isRegistryIncludeOffline() {
        return registryIncludeOffline;
    }

    public boolean isRegistrySuppressMentions() {
        return registrySuppressMentions;
    }

    public String getDatabaseFile() {
        return databaseFile;
    }
}
