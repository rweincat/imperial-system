package pet.imperial.system.database;

import pet.imperial.system.database.model.SuccessionRecord;
import pet.imperial.system.database.model.SuccessionRecord.SuccessionMethod;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SuccessionRepository {

    private final DatabaseManager db;

    public SuccessionRepository(DatabaseManager db) {
        this.db = db;
    }

    public void insert(Connection conn,
                       int generation,
                       UUID previousTsarUuid,
                       UUID newTsarUuid,
                       String deathCause,
                       SuccessionMethod method,
                       UUID killerUuid,
                       long createdAt,
                       String notes) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO succession_history (
                    generation, previous_tsar_uuid, new_tsar_uuid, death_cause,
                    succession_method, killer_uuid, created_at, notes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            ps.setInt(1, generation);
            if (previousTsarUuid != null) {
                ps.setString(2, previousTsarUuid.toString());
            } else {
                ps.setNull(2, Types.VARCHAR);
            }
            if (newTsarUuid != null) {
                ps.setString(3, newTsarUuid.toString());
            } else {
                ps.setNull(3, Types.VARCHAR);
            }
            ps.setString(4, deathCause == null ? "해당 없음" : deathCause);
            ps.setString(5, method.name());
            if (killerUuid != null) {
                ps.setString(6, killerUuid.toString());
            } else {
                ps.setNull(6, Types.VARCHAR);
            }
            ps.setLong(7, createdAt);
            ps.setString(8, notes);
            ps.executeUpdate();
        }
    }

    public List<SuccessionRecord> findRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return db.query(conn -> {
            List<SuccessionRecord> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT * FROM succession_history ORDER BY created_at DESC LIMIT ?")) {
                ps.setInt(1, safeLimit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapRow(rs));
                    }
                }
            }
            return list;
        });
    }

    private SuccessionRecord mapRow(ResultSet rs) throws SQLException {
        String prev = rs.getString("previous_tsar_uuid");
        String next = rs.getString("new_tsar_uuid");
        String killer = rs.getString("killer_uuid");
        SuccessionMethod method;
        try {
            method = SuccessionMethod.valueOf(rs.getString("succession_method"));
        } catch (Exception ignored) {
            method = SuccessionMethod.ADMIN_APPOINT;
        }
        return new SuccessionRecord(
                rs.getLong("history_id"),
                rs.getInt("generation"),
                prev == null ? null : UUID.fromString(prev),
                next == null ? null : UUID.fromString(next),
                rs.getString("death_cause"),
                method,
                killer == null ? null : UUID.fromString(killer),
                rs.getLong("created_at"),
                rs.getString("notes")
        );
    }
}
