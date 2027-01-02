package pet.imperial.system.nametag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.MessageFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Manages RGB overhead nametags using Paper TextDisplay passenger entities.
 * Uses a single isolated scoreboard team only to suppress vanilla name tags without touching
 * teams created by other plugins.
 */
public class NametagManager {

    private static final String HIDE_TAG_TEAM_NAME = "imperial_hide_tag";
    private final NamespacedKey markerKey;

    private final ImperialSystem plugin;
    private final ConfigManager configManager;
    private final PlayerRepository playerRepository;
    private final ImperialRepository imperialRepository;
    private final RoleColorManager roleColorManager;
    private final Logger logger;

    private final Map<UUID, UUID> activeDisplays = new ConcurrentHashMap<>();
    private Team hideTagTeam;

    public NametagManager(ImperialSystem plugin,
                          ConfigManager configManager,
                          PlayerRepository playerRepository,
                          ImperialRepository imperialRepository,
                          RoleColorManager roleColorManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.playerRepository = playerRepository;
        this.imperialRepository = imperialRepository;
        this.roleColorManager = roleColorManager;
        this.logger = plugin.getLogger();
        this.markerKey = new NamespacedKey(plugin, "imperial_nametag");
    }

    public void initialize() {
        if (!configManager.isNametagEnabled() || !configManager.isUseRgbTextDisplay()) {
            return;
        }
        runOnMainThread(() -> {
            ensureHideTagTeam();
            removeOrphanedDisplays();
        });
    }

    private void ensureHideTagTeam() {
        var manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }
        Scoreboard scoreboard = manager.getMainScoreboard();
        Team existing = scoreboard.getTeam(HIDE_TAG_TEAM_NAME);
        if (existing == null) {
            existing = scoreboard.registerNewTeam(HIDE_TAG_TEAM_NAME);
        }
        existing.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        this.hideTagTeam = existing;
    }

    public void updateAllOnline() {
        if (!configManager.isNametagEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<UUID> uuids = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                uuids.add(player.getUniqueId());
            }
            for (UUID uuid : uuids) {
                updatePlayer(uuid);
            }
        });
    }

    public void updatePlayer(UUID uuid) {
        if (!configManager.isNametagEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Optional<PlayerRecord> recOpt = playerRepository.findByUuid(uuid);
            ImperialState state = imperialRepository.getState();

            Rank displayRank = recOpt.filter(PlayerRecord::verified).map(PlayerRecord::rank).orElse(null);
            int generation = state.tsarGeneration();

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player player = Bukkit.getPlayer(uuid);
                if (player == null || !player.isOnline()) {
                    return;
                }
                if (displayRank == null) {
                    // Unverified players keep their vanilla nametag and TAB name until verified
                    removePlayer(player);
                    return;
                }
                TextColor color = roleColorManager.getColor(displayRank);
                applyTabListName(player, displayRank, generation, color);
                if (player.isDead() || !player.isValid()) {
                    // Never spawn or attach a TextDisplay to a dead player (causes floating corpse tags)
                    removeDisplayOnly(player);
                    return;
                }
                if (configManager.isUseRgbTextDisplay()) {
                    applyDisplay(player, displayRank, generation);
                }
            });
        });
    }

    private void applyTabListName(Player player, Rank rank, int tsarGeneration, TextColor color) {
        String title = MessageFormatter.formatRankTitle(rank, tsarGeneration);
        Component tabName = Component.text("[" + title + "] ", color)
                .append(Component.text(player.getName(), color));
        player.playerListName(tabName);
    }

    private void applyDisplay(Player player, Rank rank, int tsarGeneration) {
        if (player.isDead() || !player.isValid()) {
            removeDisplayOnly(player);
            return;
        }
        TextColor color = roleColorManager.getColor(rank);
        Component text = buildComponent(player.getName(), rank, tsarGeneration, color);

        // Hide vanilla nametag via our isolated team only when no foreign team already claims the player
        try {
            var scoreboardManager = Bukkit.getScoreboardManager();
            if (scoreboardManager != null) {
                Scoreboard mainBoard = scoreboardManager.getMainScoreboard();
                Team currentTeam = mainBoard.getEntryTeam(player.getName());
                if (currentTeam == null || currentTeam.getName().equals(HIDE_TAG_TEAM_NAME)) {
                    ensureHideTagTeam();
                    if (hideTagTeam != null && !hideTagTeam.hasEntry(player.getName())) {
                        hideTagTeam.addEntry(player.getName());
                    }
                }
            }
        } catch (Exception ex) {
            logger.warning("[Nametag] Failed to handle hide-tag scoreboard team: " + ex.getMessage());
        }

        // Clean any duplicate plugin-owned TextDisplay passengers
        TextDisplay display = findOrReplaceDisplay(player);
        display.text(text);
        display.setBillboard(Display.Billboard.CENTER);
        display.setShadowed(true);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setBackgroundColor(Color.fromARGB(80, 0, 0, 0));
        display.setViewRange(configManager.getNametagViewRange());
        display.setPersistent(false);
        display.setTransformation(new Transformation(
                new Vector3f(0.0f, configManager.getNametagYOffset(), 0.0f),
                new Quaternionf(),
                new Vector3f(1.0f, 1.0f, 1.0f),
                new Quaternionf()
        ));

        if (!player.getPassengers().contains(display)) {
            player.addPassenger(display);
        }
        activeDisplays.put(player.getUniqueId(), display.getUniqueId());
    }

    private TextDisplay findOrReplaceDisplay(Player player) {
        TextDisplay reusable = null;
        UUID trackedId = activeDisplays.get(player.getUniqueId());
        if (trackedId != null) {
            Entity entity = Bukkit.getEntity(trackedId);
            if (entity instanceof TextDisplay td && td.isValid() && isOwnedDisplay(td)
                    && td.getWorld().equals(player.getWorld())) {
                reusable = td;
            } else if (entity != null && isOwnedDisplay(entity)) {
                entity.remove();
            }
        }

        for (Entity passenger : new ArrayList<>(player.getPassengers())) {
            if (passenger instanceof TextDisplay td && isOwnedDisplay(td)) {
                if (reusable == null) {
                    reusable = td;
                } else if (!td.getUniqueId().equals(reusable.getUniqueId())) {
                    td.remove();
                }
            }
        }

        if (reusable != null) {
            return reusable;
        }

        return player.getWorld().spawn(player.getLocation(), TextDisplay.class, td -> {
            td.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
            td.setPersistent(false);
            td.setInvulnerable(true);
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setViewRange(configManager.getNametagViewRange());
        });
    }

    private Component buildComponent(String playerName, Rank rank, int tsarGeneration, TextColor color) {
        String title = MessageFormatter.formatRankTitle(rank, tsarGeneration);
        if (configManager.isShowRank() && configManager.isShowPlayerName()) {
            return Component.text(title, color)
                    .append(Component.newline())
                    .append(Component.text(playerName, color));
        } else if (configManager.isShowRank()) {
            return Component.text(title, color);
        } else {
            return Component.text(playerName, color);
        }
    }

    public void removeDisplayOnly(Player player) {
        if (player == null) {
            return;
        }
        runOnMainThread(() -> {
            UUID trackedId = activeDisplays.remove(player.getUniqueId());
            if (trackedId != null) {
                Entity entity = Bukkit.getEntity(trackedId);
                if (entity != null && isOwnedDisplay(entity)) {
                    entity.remove();
                }
            }
            for (Entity passenger : new ArrayList<>(player.getPassengers())) {
                if (isOwnedDisplay(passenger)) {
                    passenger.remove();
                }
            }
            if (hideTagTeam != null && hideTagTeam.hasEntry(player.getName())) {
                hideTagTeam.removeEntry(player.getName());
            }
        });
    }

    public void removePlayer(Player player) {
        if (player == null) {
            return;
        }
        runOnMainThread(() -> {
            removeDisplayOnly(player);
            player.playerListName(null);
        });
    }

    public void removeOrphanedDisplays() {
        if (!Bukkit.isPrimaryThread()) {
            runOnMainThread(this::removeOrphanedDisplays);
            return;
        }
        for (var world : Bukkit.getWorlds()) {
            for (TextDisplay td : world.getEntitiesByClass(TextDisplay.class)) {
                if (isOwnedDisplay(td) && td.getVehicle() == null) {
                    td.remove();
                }
            }
        }
    }

    public void cleanupAll() {
        if (!Bukkit.isPrimaryThread()) {
            return;
        }
        for (UUID displayId : new ArrayList<>(activeDisplays.values())) {
            Entity entity = Bukkit.getEntity(displayId);
            if (entity != null && isOwnedDisplay(entity)) {
                entity.remove();
            }
        }
        activeDisplays.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            for (Entity passenger : new ArrayList<>(player.getPassengers())) {
                if (isOwnedDisplay(passenger)) {
                    passenger.remove();
                }
            }
            if (hideTagTeam != null && hideTagTeam.hasEntry(player.getName())) {
                hideTagTeam.removeEntry(player.getName());
            }
            player.playerListName(null);
        }
        for (var world : Bukkit.getWorlds()) {
            for (TextDisplay td : world.getEntitiesByClass(TextDisplay.class)) {
                if (isOwnedDisplay(td)) {
                    td.remove();
                }
            }
        }
    }

    private boolean isOwnedDisplay(Entity entity) {
        if (!(entity instanceof TextDisplay td)) {
            return false;
        }
        return td.getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE);
    }

    private void runOnMainThread(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
}
