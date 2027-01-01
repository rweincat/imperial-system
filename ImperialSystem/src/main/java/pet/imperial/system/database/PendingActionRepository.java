package pet.imperial.system.database;

import pet.imperial.system.database.model.PendingAction;
import pet.imperial.system.database.model.PendingAction.ActionType;
import pet.imperial.system.database.model.PendingAction.Status;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class PendingActionRepository {

    private final DatabaseManager db;

    public PendingActionRepository(DatabaseManager db) {
        this.db = db;
    }

    public long enqueue(ActionType type, String payload, long nowMillis) {
        return db.query(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    """
                    INSERT INTO pending_actions (action_type, payload, status, retry_count, created_at, updated_at)
                    VALUES (?, ?, 'PENDING', 0, ?, ?)
                    """,
                    PreparedStatement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, type.name());
                ps.setString(2, payload);
                ps.setLong(3, nowMillis);
                ps.setLong(4, nowMillis);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    return keys.next() ? keys.getLong(1) : -1L;
                }
            }
        });
    }

    public List<PendingAction> findRetryable(int maxRetries, int limit) {
        return db.query(conn -> {
            List<PendingAction> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT * FROM pending_actions
                    WHERE status IN ('PENDING', 'FAILED') AND retry_count < ?
                    ORDER BY action_id ASC LIMIT ?
                    """)) {
                ps.setInt(1, maxRetries);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapRow(rs));
                    }
                }
            }
            return list;
        });
    }

    public void markCompleted(long actionId, long nowMillis) {
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE pending_actions SET status = 'COMPLETED', updated_at = ? WHERE action_id = ?")) {
                ps.setLong(1, nowMillis);
                ps.setLong(2, actionId);
                ps.executeUpdate();
            }
        });
    }

    public void markFailedAttempt(long actionId, int maxRetries, long nowMillis) {
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    UPDATE pending_actions
                    SET retry_count = retry_count + 1,
                        status = CASE WHEN retry_count + 1 >= ? THEN 'FAILED' ELSE 'PENDING' END,
                        updated_at = ?
                    WHERE action_id = ?
                    """)) {
                ps.setInt(1, maxRetries);
                ps.setLong(2, nowMillis);
                ps.setLong(3, actionId);
                ps.executeUpdate();
            }
        });
    }

    public int purgeOldCompleted(long olderThanEpochMillis) {
        return db.query(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM pending_actions WHERE status = 'COMPLETED' AND updated_at < ?")) {
                ps.setLong(1, olderThanEpochMillis);
                return ps.executeUpdate();
            }
        });
    }

    private PendingAction mapRow(ResultSet rs) throws SQLException {
        return new PendingAction(
                rs.getLong("action_id"),
                ActionType.valueOf(rs.getString("action_type")),
                rs.getString("payload"),
                Status.valueOf(rs.getString("status")),
                rs.getInt("retry_count"),
                rs.getLong("created_at"),
                rs.getLong("updated_at")
        );
    }
}
