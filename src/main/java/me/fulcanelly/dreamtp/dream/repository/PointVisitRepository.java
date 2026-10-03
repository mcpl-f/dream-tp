package me.fulcanelly.dreamtp.dream.repository;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.model.VisitReason;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player visit history, stored as an append-only log: every successful arrival at a point is one event.
 * Counts and recent order are derived from it. Visits recorded before the log existed only survive as the
 * legacy {@code point_visits} counts: they still count, but have no order and are not in {@link #recentVisits}.
 * */
@RequiredArgsConstructor
public final class PointVisitRepository {

    private final Connection connection;

    public synchronized Map<Long, Integer> visitCountsFor(UUID playerId) throws SQLException {
        var result = new HashMap<Long, Integer>();
        try (var statement = connection.prepareStatement("""
                SELECT point_id, SUM(visits) AS visits FROM (
                  SELECT point_id, COUNT(*) AS visits FROM point_visit_events WHERE player_uuid = ? GROUP BY point_id
                  UNION ALL
                  SELECT point_id, visit_count AS visits FROM point_visits WHERE player_uuid = ?
                ) GROUP BY point_id
                """)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.put(rows.getLong("point_id"), rows.getInt("visits"));
                }
            }
        }
        return result;
    }

    /** {@code reason} is only written down (lower-case) so a visit can be explained when debugging. */
    public synchronized void recordVisit(UUID playerId, long pointId, VisitReason reason) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO point_visit_events(player_uuid, point_id, visited_at, reason) VALUES (?, ?, ?, ?)
                """)) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, pointId);
            statement.setLong(3, System.currentTimeMillis());
            statement.setString(4, reason.name().toLowerCase(Locale.ROOT));
            statement.executeUpdate();
        }
    }

    /**
     * The player's last {@code limit} visits, newest first. Visits in the same millisecond keep their
     * arrival order, so reversing the result gives the chronological order.
     */
    public synchronized List<PointVisit> recentVisits(UUID playerId, int limit) throws SQLException {
        var result = new ArrayList<PointVisit>();
        if (limit <= 0) {
            return result;
        }
        try (var statement = connection.prepareStatement("""
                SELECT point_id, visited_at FROM point_visit_events
                WHERE player_uuid = ?
                ORDER BY visited_at DESC, id DESC
                LIMIT ?
                """)) {
            statement.setString(1, playerId.toString());
            statement.setInt(2, limit);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(new PointVisit(rows.getLong("point_id"), rows.getLong("visited_at")));
                }
            }
        }
        return result;
    }
}
