package me.fulcanelly.dreamtp.persistence;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/*
 * a database from before dreams had ids (schema version 5):
 *    dream_sessions   one row per player: A active with 2 visits, B finished with 3
 *    point_visit_events   A's two visits, with no dream to point to
 *
 * upgrade
 *    -> A's and B's dreams are both still there, each with an id; nothing about them changed
 *    -> A's events are untouched and belong to no dream
 *    -> a player can no longer have two active dreams
 *
 * an upgrade that fails half way leaves the database exactly as it was
 */
class MigrationRunnerTest {

    private Connection connection;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, applied_at INTEGER NOT NULL)");
        for (int version = 0; version <= 5; version++) {
            execute("INSERT INTO schema_migrations(version, applied_at) VALUES (" + version + ", 0)");
        }
        execute("""
                CREATE TABLE dream_sessions (
                  player_uuid TEXT PRIMARY KEY,
                  original_world TEXT NOT NULL,
                  original_x REAL NOT NULL,
                  original_y REAL NOT NULL,
                  original_z REAL NOT NULL,
                  original_yaw REAL NOT NULL,
                  original_pitch REAL NOT NULL,
                  active INTEGER NOT NULL DEFAULT 1,
                  started_at INTEGER NOT NULL,
                  newcomer_wave_index INTEGER,
                  visits_done INTEGER NOT NULL DEFAULT 0
                )
                """);
        execute("""
                CREATE TABLE point_visit_events (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  player_uuid TEXT NOT NULL,
                  point_id INTEGER NOT NULL,
                  visited_at INTEGER NOT NULL,
                  reason TEXT NOT NULL DEFAULT 'unknown'
                )
                """);
        execute("INSERT INTO dream_sessions VALUES ('A', 'world', 1, 2, 3, 4, 5, 1, 2000, NULL, 2)");
        execute("INSERT INTO dream_sessions VALUES ('B', 'nether', 6, 7, 8, 9, 10, 0, 1000, 1, 3)");
        execute("INSERT INTO point_visit_events(player_uuid, point_id, visited_at) VALUES ('A', 1, 2100)");
        execute("INSERT INTO point_visit_events(player_uuid, point_id, visited_at) VALUES ('A', 2, 2200)");
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    @Test
    void existingDreamsAreKeptAndGetAnId() throws SQLException {
        new MigrationRunner(connection).migrate();

        assertEquals(
                List.of("B|nether|6.0|0|1|3", "A|world|1.0|1|null|2"),      // oldest dream first
                query("SELECT player_uuid || '|' || original_world || '|' || original_x || '|' || active || '|' "
                        + "|| IFNULL(newcomer_wave_index, 'null') || '|' || visits_done FROM dream_sessions ORDER BY id"));
        assertEquals(List.of("1", "2"), query("SELECT id FROM dream_sessions ORDER BY id"));
    }

    @Test
    void oldEventsAreUntouchedAndBelongToNoDream() throws SQLException {
        new MigrationRunner(connection).migrate();

        assertEquals(List.of("A|1|2100|null", "A|2|2200|null"),
                query("SELECT player_uuid || '|' || point_id || '|' || visited_at || '|' || IFNULL(dream_session_id, 'null') "
                        + "FROM point_visit_events ORDER BY id"));
    }

    @Test
    void aPlayerCanNoLongerHaveTwoActiveDreams() throws SQLException {
        new MigrationRunner(connection).migrate();

        assertThrows(SQLException.class, () -> execute(
                "INSERT INTO dream_sessions(player_uuid, original_world, original_x, original_y, original_z, "
                        + "original_yaw, original_pitch, active, started_at) VALUES ('A', 'world', 0, 0, 0, 0, 0, 1, 3000)"));
        assertDoesNotThrow(this::insertInactiveDreamOfA);       // a finished dream is fine
    }

    @Test
    void anUpgradeThatFailsHalfWayChangesNothing() throws SQLException {
        execute("CREATE TABLE dream_sessions_old (blocker INTEGER)");     // makes the rename step fail

        assertThrows(SQLException.class, () -> new MigrationRunner(connection).migrate());

        assertEquals(List.of("A|1", "B|0"), query("SELECT player_uuid || '|' || active FROM dream_sessions ORDER BY player_uuid"));
        assertEquals(List.of("A|2"), query("SELECT player_uuid || '|' || visits_done FROM dream_sessions WHERE active = 1"));
        assertFalse(query("SELECT version FROM schema_migrations").contains("6"), "the failed step must not be marked applied");
        assertTrue(connection.getAutoCommit());
    }

    private void insertInactiveDreamOfA() throws SQLException {
        execute("INSERT INTO dream_sessions(player_uuid, original_world, original_x, original_y, original_z, "
                + "original_yaw, original_pitch, active, started_at) VALUES ('A', 'world', 0, 0, 0, 0, 0, 0, 3000)");
    }

    private void execute(String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private List<String> query(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (var statement = connection.createStatement(); var result = statement.executeQuery(sql)) {
            while (result.next()) {
                rows.add(result.getString(1));
            }
        }
        return rows;
    }
}
