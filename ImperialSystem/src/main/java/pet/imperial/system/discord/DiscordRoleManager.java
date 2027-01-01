package pet.imperial.system.discord;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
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
            logger.warning("[DiscordRole] 미연동 사용자 계급 역할 제거 실패 (" + discordId + "): " + ex.getMessage());
        }
    }

    public void syncMemberRank(String discordId, Rank targetRank, int tsarGeneration) {
        if (!syncMemberRankNow(discordId, targetRank, tsarGeneration)) {
            if (plugin.getPendingActionManager() != null) {
                plugin.getPendingActionManager().enqueueRoleSync(discordId, targetRank, tsarGeneration);
            }
        }
    }

    public boolean syncMemberRankNow(String discordId, Rank targetRank, int tsarGeneration) {
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady() || discordId == null || !ConfigManager.isValidSnowflake(discordId)) {
            return false;
        }
        Guild guild = discord.getGuild();
        if (guild == null) {
            return false;
        }
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES)) {
            logger.warning("[DiscordRole] 봇에 MANAGE_ROLES 권한이 없습니다.");
            return false;
        }

        Map<Rank, Role> managedRoles = resolveManagedRoles(guild);
        Role desiredRole = managedRoles.get(targetRank);
        if (desiredRole == null) {
            logger.warning("[DiscordRole] 대상 계급 역할을 찾을 수 없습니다: " + targetRank.name());
            return false;
        }
        if (!self.canInteract(desiredRole)) {
            logger.warning("[DiscordRole] 봇 역할 위치가 " + desiredRole.getName() + " 역할보다 낮습니다.");
            return false;
        }

        try {
            Member member = guild.getMemberById(discordId);
            if (member == null) {
                member = guild.retrieveMemberById(discordId).complete();
            }
            if (member == null) {
                logger.warning("[DiscordRole] Discord 서버에서 사용자를 찾을 수 없습니다: " + discordId);
                return true; // Do not endlessly retry users who left the server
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
                return true;
            }

            markSelfModifying(discordId);
            guild.modifyMemberRoles(member, toAdd, toRemove).complete();
            return true;
        } catch (Exception ex) {
            logger.warning("[DiscordRole] 역할 동기화 실패 (" + discordId + " -> " + targetRank + "): " + ex.getMessage());
            return false;
        }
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
        DiscordManager discord = plugin.getDiscordManager();
        if (discord == null || !discord.isReady() || generation < 1) {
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
            logger.warning("[DiscordRole] 차르 역할을 찾을 수 없습니다: " + tsarRoleId);
            return false;
        }
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES) || !self.canInteract(tsarRole)) {
            logger.warning("[DiscordRole] 차르 역할 이름을 변경할 권한/위치가 부족합니다.");
            return false;
        }

        String desiredName = MessageFormatter.formatTsarRoleName(generation);
        if (desiredName.equals(tsarRole.getName())) {
            return true;
        }

        try {
            tsarRole.getManager().setName(desiredName).complete();
            logger.info("[DiscordRole] 차르 역할 이름 갱신 완료: " + desiredName);
            return true;
        } catch (Exception ex) {
            logger.warning("[DiscordRole] 차르 역할 이름 변경 실패: " + ex.getMessage());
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
