package pet.imperial.system.database;

import pet.imperial.system.ImperialSystem;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SQLite database manager. Uses a dedicated single connection guarded by a monitor lock
 * with WAL journaling and busy_timeout to ensure atomic transactions without lock contention.
 */
public class DatabaseManager {

    private final ImperialSystem plugin;
    private final Logger logger;
    private final Object dbLock = new Object();
    private Connection connection;
    private File databaseFile;

    public DatabaseManager(ImperialSystem plugin) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
    }

    public void initialize(String fileName) throws SQLException {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            logger.warning("[DB] 플러그인 데이터 폴더 생성에 실패했습니다: " + plugin.getDataFolder().getAbsolutePath());
        }
        this.databaseFile = new File(plugin.getDataFolder(), fileName);

        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException ex) {
            throw new SQLException("SQLite JDBC 드라이버를 찾을 수 없습니다.", ex);
        }

        synchronized (dbLock) {
            String url = "jdbc:sqlite:" + databaseFile.getAbsolutePath();
            connection = DriverManager.getConnection(url);
            connection.setAutoCommit(true);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL;");
                st.execute("PRAGMA foreign_keys = ON;");
                st.execute("PRAGMA busy_timeout = 5000;");
                st.execute("PRAGMA synchronous = NORMAL;");
            }
            createSchema(connection);
        }
        logger.info("[DB] SQLite 연결 및 스키마 초기화 완료: " + databaseFile.getName());
    }

    private void createSchema(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS players (
                        uuid TEXT PRIMARY KEY,
                        minecraft_name TEXT NOT NULL,
                        discord_id TEXT UNIQUE,
                        rank TEXT NOT NULL DEFAULT 'SUBJECT',
                        verified INTEGER NOT NULL DEFAULT 0,
                        first_join INTEGER NOT NULL,
                        last_join INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    );
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_players_name ON players (minecraft_name COLLATE NOCASE);");
            st.execute("CREATE INDEX IF NOT EXISTS idx_players_rank ON players (rank);");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS imperial_state (
                        id INTEGER PRIMARY KEY CHECK (id = 1),
                        current_tsar_uuid TEXT,
                        tsar_generation INTEGER NOT NULL DEFAULT 0,
                        throne_status TEXT NOT NULL DEFAULT 'VACANT',
                        vacancy_reason TEXT NOT NULL DEFAULT 'NONE',
                        registry_channel_id TEXT,
                        registry_message_id TEXT,
                        last_location_report INTEGER NOT NULL DEFAULT 0
                    );
                    """);

            st.execute("""
                    INSERT OR IGNORE INTO imperial_state (
                        id, current_tsar_uuid, tsar_generation, throne_status,
                        vacancy_reason, registry_channel_id, registry_message_id, last_location_report
                    ) VALUES (1, NULL, 0, 'VACANT', 'NONE', NULL, NULL, 0);
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS succession_history (
                        history_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        generation INTEGER NOT NULL,
                        previous_tsar_uuid TEXT,
                        new_tsar_uuid TEXT,
                        death_cause TEXT NOT NULL,
                        succession_method TEXT NOT NULL,
                        killer_uuid TEXT,
                        created_at INTEGER NOT NULL,
                        notes TEXT
                    );
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_succession_created ON succession_history (created_at DESC);");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS verification_codes (
                        uuid TEXT PRIMARY KEY,
                        code_hash TEXT NOT NULL,
                        salt TEXT NOT NULL,
                        expires_at INTEGER NOT NULL,
                        used_at INTEGER,
                        attempt_count INTEGER NOT NULL DEFAULT 0
                    );
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS pending_actions (
                        action_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        action_type TEXT NOT NULL,
                        payload TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'PENDING',
                        retry_count INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    );
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_pending_status ON pending_actions (status, updated_at);");
        }
    }

    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection conn) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlConsumer {
        void accept(Connection conn) throws SQLException;
    }

    public <T> T query(SqlFunction<T> work) {
        synchronized (dbLock) {
            ensureOpen();
            try {
                return work.apply(connection);
            } catch (SQLException ex) {
                logger.log(Level.SEVERE, "[DB] 조회 오류", ex);
                throw new IllegalStateException("데이터베이스 조회 중 오류가 발생했습니다.", ex);
            }
        }
    }

    public void execute(SqlConsumer work) {
        synchronized (dbLock) {
            ensureOpen();
            try {
                work.accept(connection);
            } catch (SQLException ex) {
                logger.log(Level.SEVERE, "[DB] 실행 오류", ex);
                throw new IllegalStateException("데이터베이스 실행 중 오류가 발생했습니다.", ex);
            }
        }
    }

    public <T> T transaction(SqlFunction<T> work) {
        synchronized (dbLock) {
            ensureOpen();
            boolean previousAutoCommit = true;
            try {
                previousAutoCommit = connection.getAutoCommit();
                connection.setAutoCommit(false);
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackEx) {
                    logger.log(Level.SEVERE, "[DB] 롤백 실패", rollbackEx);
                }
                logger.log(Level.SEVERE, "[DB] 트랜잭션 오류", ex);
                throw new IllegalStateException("데이터베이스 트랜잭션 처리 중 오류가 발생했습니다.", ex);
            } catch (RuntimeException ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackEx) {
                    logger.log(Level.SEVERE, "[DB] 롤백 실패", rollbackEx);
                }
                throw ex;
            } finally {
                try {
                    connection.setAutoCommit(previousAutoCommit);
                } catch (SQLException ex) {
                    logger.log(Level.WARNING, "[DB] autoCommit 복구 실패", ex);
                }
            }
        }
    }

    private void ensureOpen() {
        try {
            if (connection == null || connection.isClosed()) {
                if (databaseFile == null) {
                    throw new IllegalStateException("데이터베이스가 초기화되지 않았습니다.");
                }
                connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.getAbsolutePath());
                connection.setAutoCommit(true);
                try (Statement st = connection.createStatement()) {
                    st.execute("PRAGMA journal_mode = WAL;");
                    st.execute("PRAGMA foreign_keys = ON;");
                    st.execute("PRAGMA busy_timeout = 5000;");
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("SQLite 재연결에 실패했습니다.", ex);
        }
    }

    public void close() {
        synchronized (dbLock) {
            if (connection != null) {
                try {
                    if (!connection.isClosed()) {
                        try (Statement st = connection.createStatement()) {
                            st.execute("PRAGMA wal_checkpoint(TRUNCATE);");
                        } catch (SQLException ignored) {
                            // Best effort checkpoint before shutdown
                        }
                        connection.close();
                    }
                } catch (SQLException ex) {
                    logger.log(Level.WARNING, "[DB] 연결 종료 중 오류", ex);
                } finally {
                    connection = null;
                }
            }
        }
    }
}
