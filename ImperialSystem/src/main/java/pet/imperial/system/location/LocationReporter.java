package pet.imperial.system.location;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.ImperialState.ThroneStatus;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.util.MessageFormatter;
import pet.imperial.system.util.TimeUtil;

import java.util.Optional;
import java.util.UUID;

public class LocationReporter {

    public record LocationSnapshot(
            String minecraftName,
            String discordId,
            int x,
            int y,
            int z,
            String dimension,
            String formattedTime
    ) {
    }

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final ImperialRepository imperialRepository;
    private final PlayerRepository playerRepository;

    public LocationReporter(ImperialSystem plugin,
                            ConfigManager configManager,
                            ImperialRepository imperialRepository,
                            PlayerRepository playerRepository) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.imperialRepository = imperialRepository;
        this.playerRepository = playerRepository;
    }

    public void reportCurrentTsarScheduled() {
        if (!configManager.isLocationEnabled()) {
            return;
        }
        ImperialState state = imperialRepository.getState();
        if (state.throneStatus() != ThroneStatus.OCCUPIED || state.currentTsarUuid() == null) {
            return;
        }
        reportIfOnline(state.currentTsarUuid());
    }

    public void reportIfOnline(UUID tsarUuid) {
        if (!configManager.isLocationEnabled() || tsarUuid == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(tsarUuid);
            if (player == null || !player.isOnline()) {
                return;
            }
            Location loc = player.getLocation();
            int x = loc.getBlockX();
            int y = loc.getBlockY();
            int z = loc.getBlockZ();
            String dimension = MessageFormatter.formatDimensionName(loc.getWorld());
            String mcName = player.getName();
            long now = TimeUtil.nowEpochMillis();
            String formattedTime = TimeUtil.formatDateTime(now, configManager.getTimezone());

            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                ImperialState state = imperialRepository.getState();
                if (state.currentTsarUuid() == null || !state.currentTsarUuid().equals(tsarUuid)) {
                    return;
                }
                Optional<PlayerRecord> recOpt = playerRepository.findByUuid(tsarUuid);
                String discordId = recOpt.map(PlayerRecord::discordId).orElse(null);

                LocationSnapshot snapshot = new LocationSnapshot(mcName, discordId, x, y, z, dimension, formattedTime);
                if (plugin.getDiscordAnnouncementManager() != null) {
                    plugin.getDiscordAnnouncementManager().sendLocationReport(snapshot);
                }
                imperialRepository.updateLastLocationReport(now);

                // In-game system broadcast + 5-second glowing effect on the Tsar
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player current = Bukkit.getPlayer(tsarUuid);
                    if (current != null && current.isOnline()) {
                        current.addPotionEffect(new PotionEffect(
                                PotionEffectType.GLOWING, 100, 0, false, false, true));
                    }
                    Bukkit.broadcast(MessageFormatter.warn(I18n.text(
                            "Tsar Location: " + mcName + " — X " + x + " / Y " + y + " / Z " + z
                                    + " (" + dimension + ") · Glowing for 5s",
                            "차르 위치: " + mcName + " — X " + x + " / Y " + y + " / Z " + z
                                    + " (" + dimension + ") · 5초간 발광")));
                });
            });
        });
    }
}
