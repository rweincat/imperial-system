package pet.imperial.system.nametag;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.RoleColors;
import net.kyori.adventure.text.format.TextColor;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.MessageFormatter;

import java.awt.Color;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Reads Discord role colors (JDA 6 RoleColors#getPrimary()) as the single color source.
 * Never modifies Discord role colors.
 */
public class RoleColorManager {

    private static final TextColor DEFAULT_COLOR = TextColor.color(0xFFFFFF);

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final Logger logger;
    private final Map<Rank, TextColor> colorCache = new ConcurrentHashMap<>();

    public RoleColorManager(ImperialSystem plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.logger = plugin.getLogger();
        for (Rank rank : Rank.values()) {
            colorCache.put(rank, DEFAULT_COLOR);
        }
    }

    public TextColor getColor(Rank rank) {
        if (!configManager.isSyncDiscordRoleColors()) {
            return DEFAULT_COLOR;
        }
        return colorCache.getOrDefault(rank, DEFAULT_COLOR);
    }

    public Color getAwtColor(Rank rank) {
        TextColor tc = getColor(rank);
        return new Color(tc.red(), tc.green(), tc.blue());
    }

    public String getHexColor(Rank rank) {
        TextColor tc = getColor(rank);
        return MessageFormatter.toHexString(tc.value());
    }

    public void refreshAllColors(Guild guild) {
        if (guild == null || !configManager.isSyncDiscordRoleColors()) {
            return;
        }
        Map<Rank, TextColor> updated = new EnumMap<>(Rank.class);
        for (Rank rank : Rank.values()) {
            String roleId = configManager.getRoleId(rank);
            if (!ConfigManager.isValidSnowflake(roleId)) {
                updated.put(rank, DEFAULT_COLOR);
                continue;
            }
            Role role = guild.getRoleById(roleId);
            if (role == null) {
                logger.warning("[RoleColor] Role not found; falling back to default white: " + rank.name() + " (" + roleId + ")");
                updated.put(rank, DEFAULT_COLOR);
                continue;
            }
            updated.put(rank, extractTextColor(role));
        }
        colorCache.putAll(updated);
    }

    public boolean updateFromRole(Role role) {
        if (role == null || !configManager.isSyncDiscordRoleColors()) {
            return false;
        }
        String roleId = role.getId();
        for (Rank rank : Rank.values()) {
            if (roleId.equals(configManager.getRoleId(rank))) {
                TextColor next = extractTextColor(role);
                TextColor prev = colorCache.put(rank, next);
                return !next.equals(prev);
            }
        }
        return false;
    }

    private TextColor extractTextColor(Role role) {
        try {
            RoleColors roleColors = role.getColors();
            if (roleColors.isDefault()) {
                return DEFAULT_COLOR;
            }
            Color primary = roleColors.getPrimary();
            if (primary == null) {
                return DEFAULT_COLOR;
            }
            return TextColor.color(primary.getRed(), primary.getGreen(), primary.getBlue());
        } catch (Exception ex) {
            logger.warning("[RoleColor] Failed to read role color (" + role.getId() + "): " + ex.getMessage());
            return DEFAULT_COLOR;
        }
    }
}
