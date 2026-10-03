package me.fulcanelly.dreamtp.dream.repository;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Optional;
import java.util.UUID;

/**
 * Durable record of who is mid-dream and where to send them back when it ends. Every dream is its own row (visit
 * events point to it) and stays forever; only the player's active one is ever updated, and an inactive row is a
 * finished dream. Live lookups go through {@code DreamCoordinator}'s in-memory state; this is read when a player (re)joins.
 * */
@RequiredArgsConstructor
public final class DreamSessionRepository {

    private final Connection connection;

    /**
     * Saves a new dream as its own row and returns its id. Dreams are never deleted or overwritten: an ended one
     * is just inactive, and a player has at most one active dream (a left-over one is closed first).
     */
    public synchronized long start(DreamSession session) throws SQLException {
        end(session.getPlayerId());

        OriginalPosition original = session.getOriginal();
        try (var statement = connection.prepareStatement("""
                INSERT INTO dream_sessions(
                  player_uuid, original_world, original_x, original_y, original_z,
                  original_yaw, original_pitch, active, started_at, newcomer_wave_index, visits_done
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, session.getPlayerId().toString());
            statement.setString(2, original.getWorld());
            statement.setDouble(3, original.getX());
            statement.setDouble(4, original.getY());
            statement.setDouble(5, original.getZ());
            statement.setFloat(6, original.getYaw());
            statement.setFloat(7, original.getPitch());
            statement.setLong(8, System.currentTimeMillis());
            if (session.getNewcomerWaveIndex() == null) {
                statement.setNull(9, Types.INTEGER);
            } else {
                statement.setInt(9, session.getNewcomerWaveIndex());
            }
            statement.setInt(10, session.getVisitsDone());
            statement.executeUpdate();

            try (var keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        throw new SQLException("dream_sessions id was not generated");
    }

    /** One more arrival at a point; keeps the count of an unfinished dream across a quit or restart. */
    public synchronized void recordArrival(UUID playerId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "UPDATE dream_sessions SET visits_done = visits_done + 1 WHERE player_uuid = ? AND active = 1")) {
            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }
    }

    /** The player's durable active dream, if any (already marked committed). */
    public synchronized Optional<DreamSession> findActive(UUID playerId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT * FROM dream_sessions WHERE player_uuid = ? AND active = 1")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                int waveIndex = rows.getInt("newcomer_wave_index");
                Integer newcomerWaveIndex = rows.wasNull() ? null : waveIndex;
                DreamSession session = new DreamSession(
                        playerId,
                        new OriginalPosition(
                                rows.getString("original_world"),
                                rows.getDouble("original_x"),
                                rows.getDouble("original_y"),
                                rows.getDouble("original_z"),
                                rows.getFloat("original_yaw"),
                                rows.getFloat("original_pitch")),
                        newcomerWaveIndex,
                        rows.getInt("visits_done"));
                session.setId(rows.getLong("id"));
                session.markCommitted();
                return Optional.of(session);
            }
        }
    }

    public synchronized void end(UUID playerId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "UPDATE dream_sessions SET active = 0 WHERE player_uuid = ? AND active = 1")) {
            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }
    }
}
