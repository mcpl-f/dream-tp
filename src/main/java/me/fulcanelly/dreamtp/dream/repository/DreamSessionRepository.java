package me.fulcanelly.dreamtp.dream.repository;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Durable record of who is mid-dream and where to send them back when it ends.
 * Live lookups go through {@code DreamCoordinator}'s in-memory state, not this class.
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

    /** Sessions still marked active, used once at startup to rebuild the in-memory state. */
    public synchronized List<DreamSession> findAllActive() throws SQLException {
        var result = new ArrayList<DreamSession>();
        try (var statement = connection.prepareStatement("SELECT * FROM dream_sessions WHERE active = 1");
                var rows = statement.executeQuery()) {
            while (rows.next()) {
                result.add(new DreamSession(
                        UUID.fromString(rows.getString("player_uuid")),
                        new OriginalPosition(
                                rows.getString("original_world"),
                                rows.getDouble("original_x"),
                                rows.getDouble("original_y"),
                                rows.getDouble("original_z"),
                                rows.getFloat("original_yaw"),
                                rows.getFloat("original_pitch"))));
            }
        }
        return result;
    }

    public synchronized void end(UUID playerId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "UPDATE dream_sessions SET active = 0 WHERE player_uuid = ?")) {
            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }
    }
}
