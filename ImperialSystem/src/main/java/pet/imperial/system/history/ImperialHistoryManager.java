package pet.imperial.system.history;

import pet.imperial.system.database.SuccessionRepository;
import pet.imperial.system.database.model.SuccessionRecord;
import pet.imperial.system.database.model.SuccessionRecord.SuccessionMethod;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public class ImperialHistoryManager {

    private final SuccessionRepository successionRepository;

    public ImperialHistoryManager(SuccessionRepository successionRepository) {
        this.successionRepository = successionRepository;
    }

    public void record(Connection conn,
                       int generation,
                       UUID previousTsarUuid,
                       UUID newTsarUuid,
                       String deathCause,
                       SuccessionMethod method,
                       UUID killerUuid,
                       long createdAt,
                       String notes) throws SQLException {
        successionRepository.insert(conn, generation, previousTsarUuid, newTsarUuid, deathCause, method, killerUuid, createdAt, notes);
    }

    public List<SuccessionRecord> getRecentHistory(int limit) {
        return successionRepository.findRecent(limit);
    }
}
