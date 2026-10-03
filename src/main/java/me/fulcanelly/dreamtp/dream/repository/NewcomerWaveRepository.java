package me.fulcanelly.dreamtp.dream.repository;

import lombok.RequiredArgsConstructor;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Which newcomer waves (by position in the config) a player has finished; this is what keeps a wave from repeating. */
@RequiredArgsConstructor
public final class NewcomerWaveRepository {

    private final Connection connection;

    public synchronized Set<Integer> completedBy(UUID playerId) throws SQLException {
        var completed = new HashSet<Integer>();
        try (var statement = connection.prepareStatement(
                "SELECT wave_index FROM completed_newcomer_waves WHERE player_uuid = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    completed.add(rows.getInt("wave_index"));
                }
            }
        }
        return completed;
    }

    public synchronized void markCompleted(UUID playerId, int waveIndex) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT OR IGNORE INTO completed_newcomer_waves(player_uuid, wave_index, completed_at)
                VALUES (?, ?, ?)
                """)) {
            statement.setString(1, playerId.toString());
            statement.setInt(2, waveIndex);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }
}
