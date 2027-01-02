package pet.imperial.system.database;

import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.ImperialState.ThroneStatus;
import pet.imperial.system.database.model.ImperialState.VacancyReason;
import pet.imperial.system.i18n.Language;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

public class ImperialRepository {

    private final DatabaseManager db;

    public ImperialRepository(DatabaseManager db) {
        this.db = db;
    }

    public ImperialState getState() {
        return db.query(this::getState);
    }

    public ImperialState getState(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM imperial_state WHERE id = 1")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return ImperialState.initial(1);
                }
                String tsarStr = rs.getString("current_tsar_uuid");
                UUID tsarUuid = (tsarStr == null || tsarStr.isBlank()) ? null : UUID.fromString(tsarStr);
                ThroneStatus status = parseThroneStatus(rs.getString("throne_status"));
                VacancyReason reason = parseVacancyReason(rs.getString("vacancy_reason"));
                Language language = Language.parseOrDefault(rs.getString("language"), Language.EN);
                return new ImperialState(
                        tsarUuid,
                        rs.getInt("tsar_generation"),
                        status,
                        reason,
                        rs.getString("registry_channel_id"),
                        rs.getString("registry_message_id"),
                        rs.getLong("last_location_report"),
                        language
                );
            }
        }
    }

    public void updateThroneOccupied(Connection conn, UUID newTsarUuid, int generation) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE imperial_state
                SET current_tsar_uuid = ?, tsar_generation = ?, throne_status = 'OCCUPIED', vacancy_reason = 'NONE'
                WHERE id = 1
                """)) {
            ps.setString(1, newTsarUuid.toString());
            ps.setInt(2, generation);
            ps.executeUpdate();
        }
    }

    public void updateThroneVacant(Connection conn, VacancyReason reason) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE imperial_state
                SET current_tsar_uuid = NULL, throne_status = 'VACANT', vacancy_reason = ?
                WHERE id = 1
                """)) {
            ps.setString(1, reason.name());
            ps.executeUpdate();
        }
    }

    public void resetImperialState(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE imperial_state
                SET current_tsar_uuid = NULL,
                    tsar_generation = 0,
                    throne_status = 'VACANT',
                    vacancy_reason = 'NONE',
                    last_location_report = 0
                WHERE id = 1
                """)) {
            ps.executeUpdate();
        }
    }

    public void updateRegistryIds(String channelId, String messageId) {
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    UPDATE imperial_state
                    SET registry_channel_id = ?, registry_message_id = ?
                    WHERE id = 1
                    """)) {
                ps.setString(1, channelId);
                ps.setString(2, messageId);
                ps.executeUpdate();
            }
        });
    }

    public void updateLastLocationReport(long epochMillis) {
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE imperial_state SET last_location_report = ? WHERE id = 1")) {
                ps.setLong(1, epochMillis);
                ps.executeUpdate();
            }
        });
    }

    public void updateLanguage(Language language) {
        Language safe = language == null ? Language.EN : language;
        db.execute(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE imperial_state SET language = ? WHERE id = 1")) {
                ps.setString(1, safe.getCode());
                ps.executeUpdate();
            }
        });
    }

    private ThroneStatus parseThroneStatus(String raw) {
        if (raw == null) {
            return ThroneStatus.VACANT;
        }
        try {
            return ThroneStatus.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return ThroneStatus.VACANT;
        }
    }

    private VacancyReason parseVacancyReason(String raw) {
        if (raw == null) {
            return VacancyReason.NONE;
        }
        try {
            return VacancyReason.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return VacancyReason.NONE;
        }
    }
}
