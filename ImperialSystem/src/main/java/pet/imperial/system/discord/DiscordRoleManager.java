package pet.imperial.system.discord;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.MessageFormatter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Synchronizes Minecraft ranks (DB) -> Discord roles.
 * Ensures each verified user holds at most one of the 4 managed rank roles.
 * Never modifies Discord role colors.
 */
public class DiscordRoleManager {

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final Logger logger;

    // Suppress Discord gateway echo events briefly after the plugin itself modifies member roles
    private static final long SELF_MODIFY_SUPPRESS_MS = 3_000L;
    private final Map<String, Long> selfModifyingUntil = new ConcurrentHashMap<>();

    public DiscordRoleManager(ImperialSystem plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.logger = plugin.getLogger();
    }

    public boolean isSelfModifying(String discordId) {
        Long until = selfModifyingUntil.get(discordId);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() > until) {
            selfModifyingUntil.remove(discordId, until);
            return false;
        }
        return true;
    }

    private void markSelfModifying(String discordId) {
        selfModifyingUntil.put(discordId, System.currentTimeMillis() + SELF_MODIFY_SUPPRESS_MS);
    }

    public boolean isManagedRole(String roleId) {
        return resolveRankByRoleId(roleId).isPresent();
    }

    public Optional<Rank> resolveRankByRoleId(String roleId) {
        if (roleId == null || roleId.isBlank()) {
            return Optional.empty();
        }
        for (Rank rank : Rank.values()) {
            if (roleId.equals(configManager.getRoleId(rank))) {
                return Optional.of(rank);
            }
        }
        return Optional.empty();
    }

    public void stripManagedRoles(String discordId) {
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady() || !ConfigManager.isValidSnowflake(discordId)) {
            return;
        }
        Guild guild = discord.getGuild();
        if (guild == null || !guild.getSelfMember().hasPermission(Permission.MANAGE_ROLES)) {
            return;
        }
        Member self = guild.getSelfMember();
        Map<Rank, Role> managedRoles = resolveManagedRoles(guild);
        try {
            Member member = guild.getMemberById(discordId);
            if (member == null) {
                member = guild.retrieveMemberById(discordId).complete();
            }
            if (member == null) {
                return;
            }
            List<Role> toRemove = new ArrayList<>();
            for (Role role : managedRoles.values()) {
                if (role != null && member.getRoles().contains(role) && self.canInteract(role)) {
                    toRemove.add(role);
                }
            }
            if (toRemove.isEmpty()) {
                return;
            }
            markSelfModifying(discordId);
            guild.modifyMemberRoles(member, List.of(), toRemove).complete();
        } catch (Exception ex) {
            logger.warning("[DiscordRole] Failed to remove managed roles from unverified user (" + discordId + "): " + ex.getMessage());
        }
    }

    public record RoleSyncResult(boolean success, String errorMessage) {
        public static RoleSyncResult ok() {
            return new RoleSyncResult(true, null);
        }

        public static RoleSyncResult fail(String reason) {
            return new RoleSyncResult(false, reason);
        }
    }

    public RoleSyncResult syncMemberRank(String discordId, Rank targetRank, int tsarGeneration) {
        RoleSyncResult result = syncMemberRankDetailed(discordId, targetRank, tsarGeneration);
        if (!result.success()) {
            if (plugin.getPendingActionManager() != null) {
                plugin.getPendingActionManager().enqueueRoleSync(discordId, targetRank, tsarGeneration);
            }
        }
        return result;
    }

    public boolean syncMemberRankNow(String discordId, Rank targetRank, int tsarGeneration) {
        return syncMemberRankDetailed(discordId, targetRank, tsarGeneration).success();
    }

    public RoleSyncResult syncMemberRankDetailed(String discordId, Rank targetRank, int tsarGeneration) {
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady()) {
            return RoleSyncResult.fail(I18n.text(
                    "The Discord bot is not connected yet.",
                    "Discord 봇이 아직 연결되지 않았습니다."));
        }
        if (discordId == null || !ConfigManager.isValidSnowflake(discordId)) {
            return RoleSyncResult.fail(I18n.text(
                    "The linked Discord user ID is invalid.",
                    "연동된 Discord ID가 올바르지 않습니다."));
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return RoleSyncResult.fail(I18n.text(
                    "Guild matching `discord.guild-id` in config.yml was not found.",
                    "config.yml의 discord.guild-id에 해당하는 서버를 찾을 수 없습니다."));
        }
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES)) {
            logger.warning("[DiscordRole] Bot is missing Manage Roles permission.");
            return RoleSyncResult.fail(I18n.text(
                    "The bot is missing the **Manage Roles** permission.",
                    "봇에 역할 관리(Manage Roles) 권한이 없습니다."));
        }

        String roleId = configManager.getRoleId(targetRank);
        if (!ConfigManager.isValidSnowflake(roleId)) {
            logger.warning("[DiscordRole] Invalid role ID in config.yml for discord.roles." + targetRank.getConfigKey() + ": " + roleId);
            return RoleSyncResult.fail(I18n.text(
                    "`discord.roles." + targetRank.getConfigKey() + "` in config.yml is not a valid numeric role ID (current: `" + roleId + "`).",
                    "config.yml의 `discord.roles." + targetRank.getConfigKey() + "` 값이 올바른 역할 ID(숫자)가 아닙니다. (현재 값: `" + roleId + "`)"));
        }

        Role desiredRole = guild.getRoleById(roleId);
        if (desiredRole == null) {
            logger.warning("[DiscordRole] Role not found in guild for " + targetRank.name() + " (ID: " + roleId + ")");
            return RoleSyncResult.fail(I18n.text(
                    "Could not find the **" + targetRank.getDisplayName() + "** role (ID: `" + roleId + "`) in this Discord server.",
                    "Discord 서버에서 **" + targetRank.getDisplayName() + "** 역할(ID: `" + roleId + "`)을 찾을 수 없습니다."));
        }
        if (!self.canInteract(desiredRole)) {
            logger.warning("[DiscordRole] Bot role hierarchy is below " + desiredRole.getName());
            return RoleSyncResult.fail(I18n.text(
                    "The bot's role is positioned below **" + desiredRole.getName() + "**. Move the bot role above all rank roles in Server Settings → Roles.",
                    "봇 역할 위치가 **" + desiredRole.getName() + "** 역할보다 낮습니다. 서버 설정 → 역할에서 봇 역할을 계급 역할들 위로 올려주세요."));
        }

        Map<Rank, Role> managedRoles = resolveManagedRoles(guild);
        try {
            Member member = guild.getMemberById(discordId);
            if (member == null) {
                member = guild.retrieveMemberById(discordId).complete();
            }
            if (member == null) {
                logger.warning("[DiscordRole] User not found in Discord guild: " + discordId);
                return RoleSyncResult.ok(); // Do not endlessly retry users who left the server
            }

            List<Role> toAdd = new ArrayList<>();
            List<Role> toRemove = new ArrayList<>();

            if (!member.getRoles().contains(desiredRole)) {
                toAdd.add(desiredRole);
            }
            for (Map.Entry<Rank, Role> entry : managedRoles.entrySet()) {
                if (entry.getKey() == targetRank) {
                    continue;
                }
                Role other = entry.getValue();
                if (other != null && member.getRoles().contains(other) && self.canInteract(other)) {
                    toRemove.add(other);
                }
            }

            if (toAdd.isEmpty() && toRemove.isEmpty()) {
                return RoleSyncResult.ok();
            }

            markSelfModifying(discordId);
            guild.modifyMemberRoles(member, toAdd, toRemove).complete();
            logger.info("[DiscordRole] Synced role: " + discordId + " -> " + desiredRole.getName());
            return RoleSyncResult.ok();
        } catch (Exception ex) {
            logger.warning("[DiscordRole] Failed to sync role (" + discordId + " -> " + targetRank + "): " + ex.getMessage());
            return RoleSyncResult.fail(I18n.text(
                    "Discord error during role sync: ",
                    "역할 동기화 중 Discord 오류: ") + ex.getMessage());
        }
    }

    public String buildRoleDiagnosticReport() {
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady()) {
            return I18n.text("❌ The Discord bot is not connected yet.", "❌ Discord 봇이 아직 연결되지 않았습니다.");
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return I18n.text(
                    "❌ Guild matching `discord.guild-id` was not found.",
                    "❌ `discord.guild-id`에 해당하는 서버를 찾을 수 없습니다.");
        }
        Member self = guild.getSelfMember();
        boolean hasManageRoles = self.hasPermission(Permission.MANAGE_ROLES);
        Role highestBotRole = self.getRoles().isEmpty() ? null : self.getRoles().get(0);

        StringBuilder sb = new StringBuilder();
        sb.append(I18n.text("• Manage Roles permission: ", "• Manage Roles 권한: "))
                .append(hasManageRoles ? I18n.text("✅ Granted", "✅ 있음") : I18n.text("❌ Missing", "❌ 없음"))
                .append("\n");
        sb.append(I18n.text("• Highest bot role: ", "• 봇 최고 역할: "))
                .append(highestBotRole != null
                        ? "**" + highestBotRole.getName() + "** (" + I18n.text("pos ", "위치 ") + highestBotRole.getPosition() + ")"
                        : I18n.none())
                .append("\n\n");

        for (Rank rank : Rank.values()) {
            String id = configManager.getRoleId(rank);
            if (!ConfigManager.isValidSnowflake(id)) {
                sb.append("• **").append(rank.getDisplayName()).append("** (`discord.roles.")
                        .append(rank.getConfigKey()).append("`): ")
                        .append(I18n.text("❌ Invalid ID format", "❌ ID 형식 오류"))
                        .append(" (`").append(id).append("`)\n");
                continue;
            }
            Role role = guild.getRoleById(id);
            if (role == null) {
                sb.append("• **").append(rank.getDisplayName()).append("** (`").append(id)
                        .append("`): ")
                        .append(I18n.text("❌ Role ID not found in guild", "❌ 서버에 없는 역할 ID"))
                        .append("\n");
                continue;
            }
            boolean canInteract = self.canInteract(role);
            sb.append("• **").append(rank.getDisplayName()).append("** → @").append(role.getName())
                    .append(" (").append(I18n.text("pos ", "위치 ")).append(role.getPosition()).append("): ")
                    .append(canInteract
                            ? I18n.text("✅ Assignable", "✅ 지급 가능")
                            : I18n.text("❌ Bot role is below this role", "❌ 봇 역할이 이 역할보다 낮음"))
                    .append("\n");
        }
        return sb.toString().trim();
    }

    public void renameTsarRole(int generation) {
        if (generation < 1) {
            return;
        }
        if (!renameTsarRoleNow(generation)) {
            if (plugin.getPendingActionManager() != null) {
                plugin.getPendingActionManager().enqueueTsarRoleRename(generation);
            }
        }
    }

    public boolean renameTsarRoleNow(int generation) {
        if (generation < 1) {
            return setTsarRoleName(Rank.TSAR.getDisplayName());
        }
        return setTsarRoleName(MessageFormatter.formatTsarRoleName(generation));
    }

    public void resetTsarRoleName() {
        setTsarRoleName(Rank.TSAR.getDisplayName());
    }

    private boolean setTsarRoleName(String desiredName) {
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady()) {
            return false;
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return false;
        }
        String tsarRoleId = configManager.getRoleId(Rank.TSAR);
        if (!ConfigManager.isValidSnowflake(tsarRoleId)) {
            return false;
        }
        Role tsarRole = guild.getRoleById(tsarRoleId);
        if (tsarRole == null) {
            logger.warning("[DiscordRole] Tsar role not found: " + tsarRoleId);
            return false;
        }
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES) || !self.canInteract(tsarRole)) {
            logger.warning("[DiscordRole] Insufficient permission or hierarchy to rename Tsar role.");
            return false;
        }

        if (desiredName.equals(tsarRole.getName())) {
            return true;
        }

        try {
            tsarRole.getManager().setName(desiredName).complete();
            logger.info("[DiscordRole] Updated Tsar role name: " + desiredName);
            return true;
        } catch (Exception ex) {
            logger.warning("[DiscordRole] Failed to rename Tsar role: " + ex.getMessage());
            return false;
        }
    }

    public Map<Rank, Role> resolveManagedRoles(Guild guild) {
        Map<Rank, Role> map = new EnumMap<>(Rank.class);
        for (Rank rank : Rank.values()) {
            String roleId = configManager.getRoleId(rank);
            if (ConfigManager.isValidSnowflake(roleId)) {
                Role role = guild.getRoleById(roleId);
                if (role != null) {
                    map.put(rank, role);
                }
            }
        }
        return map;
    }

    public String resolveRoleDisplayName(Rank rank, int tsarGeneration) {
        DiscordManager discord = plugin.getDiscordManager();
        if (rank == Rank.TSAR && tsarGeneration > 0) {
            return MessageFormatter.formatTsarRoleName(tsarGeneration);
        }
        if (discord != null && discord.isReady() && discord.getGuild() != null) {
            String roleId = configManager.getRoleId(rank);
            if (ConfigManager.isValidSnowflake(roleId)) {
                Role role = discord.getGuild().getRoleById(roleId);
                if (role != null) {
                    return role.getName();
                }
            }
        }
        return rank.getDisplayName();
    }
}
