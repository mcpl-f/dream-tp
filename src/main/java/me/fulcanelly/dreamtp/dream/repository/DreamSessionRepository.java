package me.fulcanelly.dreamtp.dream.repository;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * Durable record of who is mid-dream and where to send them back when it ends.
 * Live lookups go through {@code DreamCoordinator}'s in-memory state; this is read when a player (re)joins.
 * */
@RequiredArgsConstructor
public final class DreamSessionRepository {

    private final Connection connection;

    public synchronized void start(UUID playerId, OriginalPosition original) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT OR REPLACE INTO dream_sessions(
                  player_uuid, original_world, original_x, original_y, original_z,
                  original_yaw, original_pitch, active, started_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?)
                """)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, original.getWorld());
            statement.setDouble(3, original.getX());
            statement.setDouble(4, original.getY());
            statement.setDouble(5, original.getZ());
            statement.setFloat(6, original.getYaw());
            statement.setFloat(7, original.getPitch());
            statement.setLong(8, System.currentTimeMillis());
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
                DreamSession session = new DreamSession(
                        playerId,
                        new OriginalPosition(
                                rows.getString("original_world"),
                                rows.getDouble("original_x"),
                                rows.getDouble("original_y"),
                                rows.getDouble("original_z"),
                                rows.getFloat("original_yaw"),
                                rows.getFloat("original_pitch")));
                session.markCommitted();
                return Optional.of(session);
            }
        }
    }

    public synchronized void end(UUID playerId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "UPDATE dream_sessions SET active = 0 WHERE player_uuid = ?")) {
            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }
    }
}
