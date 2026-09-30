package me.fulcanelly.dreamtp.database.repository;

import lombok.RequiredArgsConstructor;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player visit counts, used by {@code ShowcasePointSelector}
 * to de-prioritize repeats.
 * */
@RequiredArgsConstructor
public final class PointVisitRepository {

    private final Connection connection;

    public synchronized Map<Long, Integer> visitCountsFor(UUID playerId) throws SQLException {
        var result = new HashMap<Long, Integer>();
        try (var statement = connection.prepareStatement(
                "SELECT point_id, visit_count FROM point_visits WHERE player_uuid = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.put(rows.getLong("point_id"), rows.getInt("visit_count"));
                }
            }
        }
        return result;
    }

    public synchronized void recordVisit(UUID playerId, long pointId) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO point_visits(player_uuid, point_id, visit_count, last_visit_at)
                VALUES (?, ?, 1, ?)
                ON CONFLICT(player_uuid, point_id) DO UPDATE SET
                  visit_count = visit_count + 1,
                  last_visit_at = excluded.last_visit_at
                """)) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, pointId);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }
}
