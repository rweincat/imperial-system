package pet.imperial.system.database;

import pet.imperial.system.database.model.VerificationCode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

public class VerificationRepository {

    private final DatabaseManager db;

    public VerificationRepository(DatabaseManager db) {
        this.db = db;
    }

    public void saveCode(UUID uuid, String codeHash, String salt, long expiresAt) {
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO verification_codes (uuid, code_hash, salt, expires_at, used_at, attempt_count)
                    VALUES (?, ?, ?, ?, NULL, 0)
                    ON CONFLICT(uuid) DO UPDATE SET
                        code_hash = excluded.code_hash,
                        salt = excluded.salt,
                        expires_at = excluded.expires_at,
                        used_at = NULL,
                        attempt_count = 0
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, codeHash);
                ps.setString(3, salt);
                ps.setLong(4, expiresAt);
                ps.executeUpdate();
            }
        });
    }

    public Optional<VerificationCode> findByUuid(Connection conn, UUID uuid) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM verification_codes WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                long used = rs.getLong("used_at");
                Long usedAt = rs.wasNull() ? null : used;
                return Optional.of(new VerificationCode(
                        UUID.fromString(rs.getString("uuid")),
                        rs.getString("code_hash"),
                        rs.getString("salt"),
                        rs.getLong("expires_at"),
                        usedAt,
                        rs.getInt("attempt_count")
                ));
            }
        }
    }

    public void incrementAttempt(Connection conn, UUID uuid) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE verification_codes SET attempt_count = attempt_count + 1 WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        }
    }

    public void markUsedAndDelete(Connection conn, UUID uuid, long usedAt) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE verification_codes SET used_at = ? WHERE uuid = ?")) {
            ps.setLong(1, usedAt);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        }
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM verification_codes WHERE uuid = ?")) {
            del.setString(1, uuid.toString());
            del.executeUpdate();
        }
    }

    public int deleteExpiredOrUsed(long nowMillis) {
        return db.query(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM verification_codes WHERE expires_at <= ? OR used_at IS NOT NULL")) {
                ps.setLong(1, nowMillis);
                return ps.executeUpdate();
            }
        });
    }

    public void clearAll() {
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM verification_codes")) {
                ps.executeUpdate();
            }
        });
    }
}
