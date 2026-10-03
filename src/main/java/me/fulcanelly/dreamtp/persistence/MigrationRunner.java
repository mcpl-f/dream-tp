package me.fulcanelly.dreamtp.persistence;

import lombok.RequiredArgsConstructor;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

/** Applies numbered SQLite migrations and records them in {@code schema_migrations}. */
@RequiredArgsConstructor
public final class MigrationRunner {

    private final Connection connection;

    public void migrate() throws SQLException {
        execute("""
                CREATE TABLE IF NOT EXISTS schema_migrations (
                  version INTEGER PRIMARY KEY,
                  applied_at INTEGER NOT NULL
                )
                """);

        Set<Integer> applied = loadAppliedVersions();
        if (!applied.contains(0)) {
            applyBaseline();
            markApplied(0);
        }
        if (!applied.contains(1)) {
            applyPointKeyAndDescription();
            markApplied(1);
        }
        if (!applied.contains(2)) {
            applyNewcomerWaves();
            markApplied(2);
        }
        if (!applied.contains(3)) {
            applyPointVisitEvents();
            markApplied(3);
        }
        if (!applied.contains(4)) {
            applyPointVisitReason();
            markApplied(4);
        }
    }

    private void applyBaseline() throws SQLException {
        execute("""
                CREATE TABLE IF NOT EXISTS showcase_points (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,

                  name TEXT NOT NULL UNIQUE,

                  world TEXT NOT NULL,
                  x REAL NOT NULL,
                  y REAL NOT NULL,
                  z REAL NOT NULL,
                  yaw REAL NOT NULL,
                  pitch REAL NOT NULL,

                  created_by_mc_name TEXT NOT NULL,
                  created_at INTEGER NOT NULL
                )
                """);
        execute("""
                CREATE TABLE IF NOT EXISTS point_visits (
                  player_uuid TEXT NOT NULL,
                  point_id INTEGER NOT NULL,

                  visit_count INTEGER NOT NULL DEFAULT 0,
                  last_visit_at INTEGER NOT NULL,

                  PRIMARY KEY (player_uuid, point_id),
                  FOREIGN KEY (point_id) REFERENCES showcase_points(id)
                )
                """);
        execute("""
                CREATE TABLE IF NOT EXISTS dream_sessions (
                  player_uuid TEXT PRIMARY KEY,

                  original_world TEXT NOT NULL,
                  original_x REAL NOT NULL,
                  original_y REAL NOT NULL,
                  original_z REAL NOT NULL,
                  original_yaw REAL NOT NULL,
                  original_pitch REAL NOT NULL,

                  active INTEGER NOT NULL DEFAULT 1,
                  started_at INTEGER NOT NULL
                )
                """);
    }

    // Points are identified by an admin-facing key (was a free-form name) and can carry a description.
    private void applyPointKeyAndDescription() throws SQLException {
        execute("ALTER TABLE showcase_points RENAME COLUMN name TO point_key");
        execute("ALTER TABLE showcase_points ADD COLUMN description TEXT");
    }

    // A null newcomer_wave_index is a dream that is not a newcomer wave (e.g. a manual one).
    private void applyNewcomerWaves() throws SQLException {
        execute("ALTER TABLE dream_sessions ADD COLUMN newcomer_wave_index INTEGER");
        execute("ALTER TABLE dream_sessions ADD COLUMN visits_done INTEGER NOT NULL DEFAULT 0");
        execute("""
                CREATE TABLE IF NOT EXISTS completed_newcomer_waves (
                  player_uuid TEXT NOT NULL,
                  wave_index INTEGER NOT NULL,
                  completed_at INTEGER NOT NULL,

                  PRIMARY KEY (player_uuid, wave_index)
                )
                """);
    }

    // One row per successful arrival. The old point_visits aggregate has no per-visit order or time, so it is
    // not turned into made-up events: it stays untouched (no longer written) and its counts are added on read,
    // while the ordered history starts with this migration.
    private void applyPointVisitEvents() throws SQLException {
        execute("""
                CREATE TABLE IF NOT EXISTS point_visit_events (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  player_uuid TEXT NOT NULL,
                  point_id INTEGER NOT NULL,
                  visited_at INTEGER NOT NULL,

                  FOREIGN KEY (point_id) REFERENCES showcase_points(id)
                )
                """);
        execute("""
                CREATE INDEX IF NOT EXISTS idx_point_visit_events_player
                ON point_visit_events(player_uuid, visited_at, id)
                """);
    }

    // Debugging aid: what triggered the visit (a VisitReason, lower-case). Events from before this column say "unknown".
    private void applyPointVisitReason() throws SQLException {
        execute("ALTER TABLE point_visit_events ADD COLUMN reason TEXT NOT NULL DEFAULT 'unknown'");
    }

    private Set<Integer> loadAppliedVersions() throws SQLException {
        var versions = new HashSet<Integer>();
        try (var statement = connection.prepareStatement("SELECT version FROM schema_migrations");
                var rows = statement.executeQuery()) {
            while (rows.next()) {
                versions.add(rows.getInt("version"));
            }
        }
        return versions;
    }

    private void markApplied(int version) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT OR IGNORE INTO schema_migrations(version, applied_at) VALUES (?, ?)
                """)) {
            statement.setInt(1, version);
            statement.setLong(2, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }

    private void execute(String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }
}
