package pet.imperial.system.database;

import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.ranks.Rank;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class PlayerRepository {

    private final DatabaseManager db;

    public PlayerRepository(DatabaseManager db) {
        this.db = db;
    }

    public PlayerRecord upsertJoin(UUID uuid, String minecraftName, long nowMillis) {
        return db.transaction(conn -> {
            Optional<PlayerRecord> existing = findByUuid(conn, uuid);
            if (existing.isPresent()) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE players SET minecraft_name = ?, last_join = ?, updated_at = ? WHERE uuid = ?")) {
                    ps.setString(1, minecraftName);
                    ps.setLong(2, nowMillis);
                    ps.setLong(3, nowMillis);
                    ps.setString(4, uuid.toString());
                    ps.executeUpdate();
                }
                return findByUuid(conn, uuid).orElseThrow();
            }
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO players (uuid, minecraft_name, discord_id, rank, verified, first_join, last_join, updated_at)
                    VALUES (?, ?, NULL, ?, 0, ?, ?, ?)
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, minecraftName);
                ps.setString(3, Rank.SUBJECT.name());
                ps.setLong(4, nowMillis);
                ps.setLong(5, nowMillis);
                ps.setLong(6, nowMillis);
                ps.executeUpdate();
            }
            return findByUuid(conn, uuid).orElseThrow();
        });
    }

    public Optional<PlayerRecord> findByUuid(UUID uuid) {
        return db.query(conn -> findByUuid(conn, uuid));
    }

    public Optional<PlayerRecord> findByUuid(Connection conn, UUID uuid) throws SQLException {
        if (uuid == null) {
            return Optional.empty();
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM players WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<PlayerRecord> findByMinecraftName(String name) {
        return db.query(conn -> findByMinecraftName(conn, name));
    }

    public Optional<PlayerRecord> findByMinecraftName(Connection conn, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM players WHERE minecraft_name = ? COLLATE NOCASE ORDER BY last_join DESC LIMIT 1")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<PlayerRecord> findByDiscordId(String discordId) {
        return db.query(conn -> findByDiscordId(conn, discordId));
    }

    public Optional<PlayerRecord> findByDiscordId(Connection conn, String discordId) throws SQLException {
        if (discordId == null || discordId.isBlank()) {
            return Optional.empty();
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM players WHERE discord_id = ?")) {
            ps.setString(1, discordId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<PlayerRecord> findAllVerified() {
        return db.query(conn -> {
            List<PlayerRecord> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT * FROM players WHERE verified = 1 AND discord_id IS NOT NULL")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapRow(rs));
                    }
                }
            }
            return list;
        });
    }

    public List<PlayerRecord> findVerifiedByRank(Rank rank) {
        return db.query(conn -> findVerifiedByRank(conn, rank));
    }

    public List<PlayerRecord> findVerifiedByRank(Connection conn, Rank rank) throws SQLException {
        List<PlayerRecord> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM players WHERE verified = 1 AND rank = ? ORDER BY minecraft_name COLLATE NOCASE ASC")) {
            ps.setString(1, rank.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public int countVerifiedByRank(Connection conn, Rank rank) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM players WHERE verified = 1 AND rank = ?")) {
            ps.setString(1, rank.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public void updateRank(Connection conn, UUID uuid, Rank newRank, long updatedAt) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE players SET rank = ?, updated_at = ? WHERE uuid = ?")) {
            ps.setString(1, newRank.name());
            ps.setLong(2, updatedAt);
            ps.setString(3, uuid.toString());
            ps.executeUpdate();
        }
    }

    public int resetAllVerifiedRanks(Connection conn, Rank defaultRank, long updatedAt) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE players SET rank = ?, updated_at = ? WHERE verified = 1")) {
            ps.setString(1, defaultRank.name());
            ps.setLong(2, updatedAt);
            return ps.executeUpdate();
        }
    }

    public void linkDiscordAccount(Connection conn, UUID uuid, String discordId, Rank initialRank, long nowMillis) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE players
                SET discord_id = ?, verified = 1, rank = ?, updated_at = ?
                WHERE uuid = ?
                """)) {
            ps.setString(1, discordId);
            ps.setString(2, initialRank.name());
            ps.setLong(3, nowMillis);
            ps.setString(4, uuid.toString());
            ps.executeUpdate();
        }
    }

    private PlayerRecord mapRow(ResultSet rs) throws SQLException {
        return new PlayerRecord(
                UUID.fromString(rs.getString("uuid")),
                rs.getString("minecraft_name"),
                rs.getString("discord_id"),
                Rank.parseOrDefault(rs.getString("rank"), Rank.SUBJECT),
                rs.getInt("verified") == 1,
                rs.getLong("first_join"),
                rs.getLong("last_join"),
                rs.getLong("updated_at")
        );
    }
}
