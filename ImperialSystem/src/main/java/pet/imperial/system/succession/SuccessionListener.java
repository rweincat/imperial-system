package pet.imperial.system.succession;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.util.TimeUtil;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class SuccessionListener implements Listener {

    private final ImperialSystem plugin;
    private final PlayerRepository playerRepository;
    private final DeathCauseResolver deathCauseResolver;
    private final SuccessorSelector successorSelector;
    private final SuccessionManager successionManager;

    public SuccessionListener(ImperialSystem plugin,
                              PlayerRepository playerRepository,
                              DeathCauseResolver deathCauseResolver,
                              SuccessorSelector successorSelector,
                              SuccessionManager successionManager) {
        this.plugin = plugin;
        this.playerRepository = playerRepository;
        this.deathCauseResolver = deathCauseResolver;
        this.successorSelector = successorSelector;
        this.successionManager = successionManager;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        long now = TimeUtil.nowEpochMillis();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PlayerRecord record = playerRepository.upsertJoin(uuid, name, now);
            ImperialState state = plugin.getImperialRepository().getState();

            if (record.verified()) {
                plugin.getRankEffectManager().applyRankEffects(uuid, record.rank());
                if (plugin.getDiscordRoleManager() != null && record.discordId() != null) {
                    plugin.getDiscordRoleManager().syncMemberRank(record.discordId(), record.rank(), state.tsarGeneration());
                }
            }

            if (plugin.getNametagManager() != null) {
                plugin.getNametagManager().updatePlayer(uuid);
            }

            if (state.currentTsarUuid() != null && state.currentTsarUuid().equals(uuid)
                    && plugin.getConfigManager().isLocationEnabled()
                    && plugin.getConfigManager().isAnnounceOnJoin()
                    && plugin.getLocationReporter() != null) {
                plugin.getLocationReporter().reportIfOnline(uuid);
            }

            if (record.verified()) {
                successionManager.tryFillVacancyIfEligible(uuid);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (plugin.getNametagManager() != null) {
            plugin.getNametagManager().removePlayer(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (plugin.getNametagManager() != null) {
            plugin.getNametagManager().removeDisplayOnly(player);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && !player.isDead()) {
                    plugin.getNametagManager().updatePlayer(player.getUniqueId());
                }
            }, 2L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        // Re-apply effects and nametag 2 ticks after respawn so death-clearing doesn't drop them
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Optional<PlayerRecord> recOpt = playerRepository.findByUuid(uuid);
                recOpt.ifPresent(rec -> {
                    if (rec.verified()) {
                        plugin.getRankEffectManager().applyRankEffects(uuid, rec.rank());
                    }
                    if (plugin.getNametagManager() != null) {
                        plugin.getNametagManager().updatePlayer(uuid);
                    }
                });
            });
        }, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID victimUuid = victim.getUniqueId();
        if (plugin.getNametagManager() != null) {
            plugin.getNametagManager().removeDisplayOnly(victim);
        }
        DeathCauseResolver.Resolution resolution = deathCauseResolver.resolve(event);
        List<UUID> onlineSnapshot = successorSelector.snapshotOnlinePlayerUuids();

        successionManager.handleTsarDeath(victimUuid, resolution, onlineSnapshot);
    }
}
