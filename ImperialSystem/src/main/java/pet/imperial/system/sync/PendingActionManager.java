package pet.imperial.system.sync;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.database.PendingActionRepository;
import pet.imperial.system.database.model.PendingAction;
import pet.imperial.system.database.model.PendingAction.ActionType;
import pet.imperial.system.ranks.Rank;
import pet.imperial.system.util.TimeUtil;

import java.util.List;
import java.util.logging.Logger;

public class PendingActionManager {

    private static final int MAX_RETRIES = 5;
    private static final long COMPLETED_RETENTION_MS = 7L * 24 * 60 * 60 * 1000L;

    private final ImperialSystem plugin;
    private final PendingActionRepository repository;
    private final Gson gson = new Gson();
    private final Logger logger;

    public PendingActionManager(ImperialSystem plugin, PendingActionRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
        this.logger = plugin.getLogger();
    }

    public void enqueueRoleSync(String discordId, Rank rank, int tsarGeneration) {
        JsonObject obj = new JsonObject();
        obj.addProperty("discordId", discordId);
        obj.addProperty("rank", rank.name());
        obj.addProperty("generation", tsarGeneration);
        repository.enqueue(ActionType.SYNC_DISCORD_ROLE, gson.toJson(obj), TimeUtil.nowEpochMillis());
    }

    public void enqueueTsarRoleRename(int generation) {
        JsonObject obj = new JsonObject();
        obj.addProperty("generation", generation);
        repository.enqueue(ActionType.RENAME_TSAR_ROLE, gson.toJson(obj), TimeUtil.nowEpochMillis());
    }

    public void enqueueRegistryRefresh(String reason) {
        JsonObject obj = new JsonObject();
        obj.addProperty("reason", reason == null ? "retry" : reason);
        repository.enqueue(ActionType.REFRESH_REGISTRY, gson.toJson(obj), TimeUtil.nowEpochMillis());
    }

    public void enqueueAnnouncement(ActionType type, String channelType, String title, String description, int colorRgb) {
        JsonObject obj = new JsonObject();
        obj.addProperty("channelType", channelType);
        obj.addProperty("title", title);
        obj.addProperty("description", description);
        obj.addProperty("colorRgb", colorRgb);
        repository.enqueue(type, gson.toJson(obj), TimeUtil.nowEpochMillis());
    }

    public void processPendingQueue() {
        if (plugin.getDiscordManager() == null || !plugin.getDiscordManager().isReady()) {
            return;
        }
        long now = TimeUtil.nowEpochMillis();
        List<PendingAction> actions = repository.findRetryable(MAX_RETRIES, 20);
        for (PendingAction action : actions) {
            try {
                boolean ok = executeAction(action);
                if (ok) {
                    repository.markCompleted(action.actionId(), now);
                } else {
                    repository.markFailedAttempt(action.actionId(), MAX_RETRIES, now);
                }
            } catch (Exception ex) {
                logger.warning("[PendingAction] Retry failed (#" + action.actionId() + ", " + action.actionType() + "): " + ex.getMessage());
                repository.markFailedAttempt(action.actionId(), MAX_RETRIES, now);
            }
        }
        repository.purgeOldCompleted(now - COMPLETED_RETENTION_MS);
    }

    private boolean executeAction(PendingAction action) {
        JsonObject obj = gson.fromJson(action.payload(), JsonObject.class);
        return switch (action.actionType()) {
            case SYNC_DISCORD_ROLE -> {
                if (plugin.getDiscordRoleManager() == null) {
                    yield false;
                }
                String discordId = obj.get("discordId").getAsString();
                Rank rank = Rank.parseOrDefault(obj.get("rank").getAsString(), Rank.SUBJECT);
                int gen = obj.has("generation") ? obj.get("generation").getAsInt() : 1;
                yield plugin.getDiscordRoleManager().syncMemberRankNow(discordId, rank, gen);
            }
            case RENAME_TSAR_ROLE -> {
                if (plugin.getDiscordRoleManager() == null) {
                    yield false;
                }
                int gen = obj.get("generation").getAsInt();
                yield plugin.getDiscordRoleManager().renameTsarRoleNow(gen);
            }
            case REFRESH_REGISTRY -> {
                if (plugin.getDiscordRegistryManager() == null) {
                    yield false;
                }
                plugin.getDiscordRegistryManager().requestRefresh("pending-retry");
                yield true;
            }
            case SEND_ANNOUNCEMENT, SEND_SUCCESSION -> {
                if (plugin.getDiscordAnnouncementManager() == null) {
                    yield false;
                }
                String channelType = obj.get("channelType").getAsString();
                String title = obj.get("title").getAsString();
                String description = obj.get("description").getAsString();
                int colorRgb = obj.get("colorRgb").getAsInt();
                yield plugin.getDiscordAnnouncementManager().sendRawEmbedNow(channelType, title, description, colorRgb);
            }
        };
    }
}
