package me.fulcanelly.dreamtp.dream.repository;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.model.VisitReason;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Per-player visit history, stored as an append-only log: every successful arrival at a point is one event, and
 * it points to the dream ({@code dream_sessions.id}) it happened in. Counts and recent order are derived from it.
 * Events from before they pointed to a dream belong to none.
 * */
@RequiredArgsConstructor
public final class PointVisitRepository {

    private final Connection connection;

    public synchronized Map<Long, Integer> visitCountsFor(UUID playerId) throws SQLException {
        var result = new HashMap<Long, Integer>();
        try (var statement = connection.prepareStatement("""
                SELECT point_id, COUNT(*) AS visits FROM point_visit_events WHERE player_uuid = ? GROUP BY point_id
                """)) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.put(rows.getLong("point_id"), rows.getInt("visits"));
                }
            }
        }
        return result;
    }

    /** {@code reason} is only written down (lower-case) so a visit can be explained when debugging. */
    public synchronized void recordVisit(UUID playerId, long pointId, VisitReason reason, long dreamSessionId)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO point_visit_events(player_uuid, point_id, visited_at, reason, dream_session_id)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, pointId);
            statement.setLong(3, System.currentTimeMillis());
            statement.setString(4, reason.name().toLowerCase(Locale.ROOT));
            statement.setLong(5, dreamSessionId);
            statement.executeUpdate();
        }
    }

    /** The points one dream has arrived at so far. */
    public synchronized Set<Long> visitedPointIds(long dreamSessionId) throws SQLException {
        var result = new HashSet<Long>();
        try (var statement = connection.prepareStatement(
                "SELECT DISTINCT point_id FROM point_visit_events WHERE dream_session_id = ?")) {
            statement.setLong(1, dreamSessionId);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(rows.getLong("point_id"));
                }
            }
        }
        return result;
    }

    /**
     * A dream's last {@code limit} visits, newest first. Visits in the same millisecond keep their
     * arrival order, so reversing the result gives the chronological order.
     */
    public synchronized List<PointVisit> recentVisits(long dreamSessionId, int limit) throws SQLException {
        var result = new ArrayList<PointVisit>();
        if (limit <= 0) {
            return result;
        }
        try (var statement = connection.prepareStatement("""
                SELECT point_id, visited_at FROM point_visit_events
                WHERE dream_session_id = ?
                ORDER BY visited_at DESC, id DESC
                LIMIT ?
                """)) {
            statement.setLong(1, dreamSessionId);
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
