package pet.imperial.system;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.database.DatabaseManager;
import pet.imperial.system.database.ImperialRepository;
import pet.imperial.system.database.PendingActionRepository;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.SuccessionRepository;
import pet.imperial.system.database.VerificationRepository;
import pet.imperial.system.discord.DiscordAnnouncementManager;
import pet.imperial.system.discord.DiscordCommandHandler;
import pet.imperial.system.discord.DiscordManager;
import pet.imperial.system.discord.DiscordRegistryManager;
import pet.imperial.system.discord.DiscordRoleManager;
import pet.imperial.system.history.ImperialHistoryManager;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.i18n.Language;
import pet.imperial.system.location.LocationReporter;
import pet.imperial.system.nametag.NametagManager;
import pet.imperial.system.nametag.RoleColorManager;
import pet.imperial.system.ranks.RankCapacityManager;
import pet.imperial.system.ranks.RankEffectManager;
import pet.imperial.system.ranks.RankManager;
import pet.imperial.system.succession.DeathCauseResolver;
import pet.imperial.system.succession.SuccessionListener;
import pet.imperial.system.succession.SuccessionManager;
import pet.imperial.system.succession.SuccessorSelector;
import pet.imperial.system.sync.PendingActionManager;
import pet.imperial.system.sync.SynchronizationManager;
import pet.imperial.system.verification.VerificationCommand;
import pet.imperial.system.verification.VerificationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public class ImperialSystem extends JavaPlugin {

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private PlayerRepository playerRepository;
    private ImperialRepository imperialRepository;
    private SuccessionRepository successionRepository;
    private VerificationRepository verificationRepository;
    private PendingActionRepository pendingActionRepository;

    private ImperialHistoryManager imperialHistoryManager;
    private RankCapacityManager rankCapacityManager;
    private RankEffectManager rankEffectManager;
    private RankManager rankManager;

    private VerificationManager verificationManager;
    private DeathCauseResolver deathCauseResolver;
    private SuccessorSelector successorSelector;
    private SuccessionManager successionManager;

    private LocationReporter locationReporter;
    private RoleColorManager roleColorManager;
    private NametagManager nametagManager;

    private PendingActionManager pendingActionManager;
    private SynchronizationManager synchronizationManager;

    private DiscordRoleManager discordRoleManager;
    private DiscordAnnouncementManager discordAnnouncementManager;
    private DiscordRegistryManager discordRegistryManager;
    private DiscordCommandHandler discordCommandHandler;
    private DiscordManager discordManager;

    private final List<BukkitTask> scheduledTasks = new ArrayList<>();
    private BukkitTask locationReportTask;
    private volatile boolean disabling;

    @Override
    public void onEnable() {
        // 1. Load & validate config.yml
        configManager = new ConfigManager(this);
        configManager.load();

        // 2. Connect SQLite database
        databaseManager = new DatabaseManager(this);
        try {
            databaseManager.initialize(configManager.getDatabaseFile());
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "[ImperialSystem] Disabling plugin due to SQLite initialization failure.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 3. Initialize repositories & core managers (loads existing state cleanly)
        playerRepository = new PlayerRepository(databaseManager);
        imperialRepository = new ImperialRepository(databaseManager);
        I18n.set(imperialRepository.getState().language());
        getLogger().info("[ImperialSystem] Active language: " + I18n.get().getCode());
        successionRepository = new SuccessionRepository(databaseManager);
        verificationRepository = new VerificationRepository(databaseManager);
        pendingActionRepository = new PendingActionRepository(databaseManager);

        imperialHistoryManager = new ImperialHistoryManager(successionRepository);
        rankCapacityManager = new RankCapacityManager(configManager, playerRepository);
        rankEffectManager = new RankEffectManager(this, configManager);
        rankManager = new RankManager(
                this, configManager, databaseManager, playerRepository,
                imperialRepository, rankCapacityManager, rankEffectManager, imperialHistoryManager
        );

        verificationManager = new VerificationManager(
                this, configManager, databaseManager, playerRepository, verificationRepository
        );
        deathCauseResolver = new DeathCauseResolver();
        successorSelector = new SuccessorSelector(this, playerRepository);
        successionManager = new SuccessionManager(
                this, configManager, databaseManager, playerRepository,
                imperialRepository, imperialHistoryManager, successorSelector
        );

        locationReporter = new LocationReporter(this, configManager, imperialRepository, playerRepository);
        roleColorManager = new RoleColorManager(this, configManager);
        nametagManager = new NametagManager(this, configManager, playerRepository, imperialRepository, roleColorManager);
        nametagManager.initialize();

        pendingActionManager = new PendingActionManager(this, pendingActionRepository);
        synchronizationManager = new SynchronizationManager(this, playerRepository, imperialRepository);

        discordRoleManager = new DiscordRoleManager(this, configManager);
        discordAnnouncementManager = new DiscordAnnouncementManager(this, configManager);
        discordRegistryManager = new DiscordRegistryManager(this, configManager, playerRepository, imperialRepository);
        discordCommandHandler = new DiscordCommandHandler(this, configManager, playerRepository, imperialRepository);
        discordManager = new DiscordManager(this, configManager, discordCommandHandler);

        // 4. Register Bukkit event listeners & commands
        SuccessionListener listener = new SuccessionListener(
                this, playerRepository, deathCauseResolver, successorSelector, successionManager
        );
        getServer().getPluginManager().registerEvents(listener, this);
        getServer().getPluginManager().registerEvents(
                new pet.imperial.system.discord.ImperialChatCommandListener(this, playerRepository, imperialRepository),
                this
        );

        PluginCommand imperialCmd = getCommand("imperial");
        if (imperialCmd == null) {
            imperialCmd = getCommand("제국");
        }
        if (imperialCmd != null) {
            VerificationCommand vc = new VerificationCommand(this, verificationManager, playerRepository);
            imperialCmd.setExecutor(vc);
            imperialCmd.setTabCompleter(vc);
        }

        // 5. Initialize Discord bot asynchronously so Paper startup never stalls
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            if (discordManager.start()) {
                synchronizationManager.syncAllWithDiscord();
                if (configManager.isRegistryEnabled()) {
                    discordRegistryManager.refreshRegistry(false, "startup");
                }
            }
        });

        // 6. Schedule recurring tasks
        registerTasks();

        // 7. Restore currently online players' ranks, effects, and nametags
        synchronizationManager.restoreOnlinePlayers();

        getLogger().info("[ImperialSystem] Enabled successfully.");
    }

    private void registerTasks() {
        resetLocationSchedule();

        long registryTicks = configManager.getRegistryUpdateIntervalMinutes() * 60L * 20L;
        scheduledTasks.add(Bukkit.getScheduler().runTaskTimerAsynchronously(
                this, () -> {
                    if (configManager.isRegistryEnabled()) {
                        discordRegistryManager.refreshRegistry(false, "scheduled");
                    }
                }, registryTicks, registryTicks));

        // Retry Discord connection (if disconnected at boot), pending actions, and expired code cleanup
        long maintenanceTicks = 60L * 20L;
        scheduledTasks.add(Bukkit.getScheduler().runTaskTimerAsynchronously(
                this, () -> {
                    verificationManager.purgeExpiredCodes();
                    if (!disabling && discordManager != null && discordManager.canRetryConnect()) {
                        if (discordManager.start()) {
                            synchronizationManager.syncAllWithDiscord();
                            if (configManager.isRegistryEnabled()) {
                                discordRegistryManager.refreshRegistry(false, "reconnect");
                            }
                        }
                    }
                    pendingActionManager.processPendingQueue();
                }, maintenanceTicks, maintenanceTicks));

        // Refresh Discord role colors periodically (every 5 minutes) as a safety net alongside events
        long colorTicks = 5L * 60L * 20L;
        scheduledTasks.add(Bukkit.getScheduler().runTaskTimerAsynchronously(
                this, () -> {
                    if (discordManager != null && discordManager.isReady()) {
                        roleColorManager.refreshAllColors(discordManager.getGuild());
                        nametagManager.updateAllOnline();
                    }
                }, colorTicks, colorTicks));
    }

    public synchronized void resetLocationSchedule() {
        if (locationReportTask != null) {
            locationReportTask.cancel();
            locationReportTask = null;
        }
        if (disabling || !configManager.isLocationEnabled()) {
            return;
        }
        long locationTicks = configManager.getLocationIntervalMinutes() * 60L * 20L;
        locationReportTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
                this, () -> locationReporter.reportCurrentTsarScheduled(), locationTicks, locationTicks);
    }

    @Override
    public void onDisable() {
        disabling = true;

        // 1. Cancel recurring tasks
        synchronized (this) {
            if (locationReportTask != null) {
                locationReportTask.cancel();
                locationReportTask = null;
            }
        }
        for (BukkitTask task : scheduledTasks) {
            task.cancel();
        }
        scheduledTasks.clear();

        // 2. Remove temporary TextDisplay nametag entities
        if (nametagManager != null) {
            nametagManager.cleanupAll();
        }

        // 3. Discard temporary verification codes
        if (verificationManager != null) {
            verificationManager.discardAllPendingCodes();
        }

        // 4. Shutdown Discord bot
        if (discordManager != null) {
            discordManager.shutdownPermanently();
        }

        // 5. Flush & close SQLite database
        if (databaseManager != null) {
            databaseManager.close();
        }

        getLogger().info("[ImperialSystem] Disabled cleanly.");
    }

    public void setLanguage(Language language) {
        Language safe = language == null ? Language.EN : language;
        imperialRepository.updateLanguage(safe);
        I18n.set(safe);

        if (nametagManager != null) {
            nametagManager.updateAllOnline();
        }
        int gen = imperialRepository.getState().tsarGeneration();
        if (discordRoleManager != null) {
            if (gen > 0) {
                discordRoleManager.renameTsarRole(gen);
            } else {
                discordRoleManager.resetTsarRoleName();
            }
        }
        if (discordRegistryManager != null && configManager.isRegistryEnabled()) {
            discordRegistryManager.requestRefresh("language-change:" + safe.getCode());
        }
        getLogger().info("[ImperialSystem] Language changed to: " + safe.getCode());
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public PlayerRepository getPlayerRepository() {
        return playerRepository;
    }

    public ImperialRepository getImperialRepository() {
        return imperialRepository;
    }

    public SuccessionRepository getSuccessionRepository() {
        return successionRepository;
    }

    public ImperialHistoryManager getImperialHistoryManager() {
        return imperialHistoryManager;
    }

    public RankCapacityManager getRankCapacityManager() {
        return rankCapacityManager;
    }

    public RankEffectManager getRankEffectManager() {
        return rankEffectManager;
    }

    public RankManager getRankManager() {
        return rankManager;
    }

    public VerificationManager getVerificationManager() {
        return verificationManager;
    }

    public SuccessionManager getSuccessionManager() {
        return successionManager;
    }

    public LocationReporter getLocationReporter() {
        return locationReporter;
    }

    public RoleColorManager getRoleColorManager() {
        return roleColorManager;
    }

    public NametagManager getNametagManager() {
        return nametagManager;
    }

    public PendingActionManager getPendingActionManager() {
        return pendingActionManager;
    }

    public SynchronizationManager getSynchronizationManager() {
        return synchronizationManager;
    }

    public DiscordRoleManager getDiscordRoleManager() {
        return discordRoleManager;
    }

    public DiscordAnnouncementManager getDiscordAnnouncementManager() {
        return discordAnnouncementManager;
    }

    public DiscordRegistryManager getDiscordRegistryManager() {
        return discordRegistryManager;
    }

    public DiscordManager getDiscordManager() {
        return discordManager;
    }
}
