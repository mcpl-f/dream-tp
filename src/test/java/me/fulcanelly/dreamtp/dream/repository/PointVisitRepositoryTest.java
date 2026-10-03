package me.fulcanelly.dreamtp.dream.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.model.VisitReason;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.support.VisitLog;

/*
 * player A arrives: castle -> church -> castle -> bridge      (every arrival is its own event)
 *    -> counts:                 castle 2, church 1, bridge 1
 *    -> last 2, newest first:   bridge, castle
 *    -> last 10:                bridge, castle, church, castle   (never more than happened)
 *
 * visits that share one millisecond keep their arrival order (event id breaks the tie)
 *
 * every event also writes down what triggered it, e.g. "timer" or "shared_dream_join" (for debugging only);
 * an event from before that column existed says "unknown"
 *
 * before the event log existed: castle x7 as a bare counter (no order, no times)
 *    -> those 7 still count
 *    -> a new castle arrival makes 8, and is the only one in the recent history
 */
class PointVisitRepositoryTest {

    private final UUID playerId = UUID.randomUUID();

    private Connection connection;
    private PointVisitRepository repository;
    private long castle;
    private long church;
    private long bridge;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        repository = new PointVisitRepository(connection);

        var points = new ShowcasePointRepository(connection);
        castle = points.insert("castle", null, "admin", "world", 0, 64, 0, 0f, 0f).getId();
        church = points.insert("church", null, "admin", "world", 100, 64, 0, 0f, 0f).getId();
        bridge = points.insert("bridge", null, "admin", "world", 200, 64, 0, 0f, 0f).getId();
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    private List<Long> recentPointIds(UUID player, int limit) throws SQLException {
        return repository.recentVisits(player, limit).stream().map(PointVisit::pointId).toList();
    }

    @Test
    void newPlayerHasNoVisits() throws SQLException {
        assertTrue(repository.visitCountsFor(playerId).isEmpty());
        assertTrue(repository.recentVisits(playerId, 5).isEmpty());
    }

    @Test
    void everyArrivalIsCountedEvenAtAPointVisitedBefore() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        repository.recordVisit(playerId, church, VisitReason.TIMER);
        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        repository.recordVisit(playerId, bridge, VisitReason.TIMER);

        assertEquals(Map.of(castle, 2, church, 1, bridge, 1), repository.visitCountsFor(playerId));
    }

    @Test
    void recentVisitsAreNewestFirstAndCappedByTheLimit() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        repository.recordVisit(playerId, church, VisitReason.TIMER);
        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        repository.recordVisit(playerId, bridge, VisitReason.TIMER);

        assertEquals(List.of(bridge, castle), recentPointIds(playerId, 2));
        assertEquals(List.of(bridge, castle, church, castle), recentPointIds(playerId, 10));
    }

    @Test
    void recentVisitsWithNothingToAskForAreEmpty() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.TIMER);

        assertTrue(repository.recentVisits(playerId, 0).isEmpty());
        assertTrue(repository.recentVisits(playerId, -1).isEmpty());
    }

    @Test
    void visitIsStampedWithTheMomentItWasRecorded() throws SQLException {
        long before = System.currentTimeMillis();
        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        long after = System.currentTimeMillis();

        long visitedAt = repository.recentVisits(playerId, 1).get(0).visitedAt();

        assertTrue(before <= visitedAt && visitedAt <= after);
    }

    @Test
    void visitsInTheSameMillisecondKeepTheirArrivalOrder() throws SQLException {
        long sameMoment = 1_000L;
        insertEvent(playerId, castle, sameMoment);
        insertEvent(playerId, church, sameMoment);
        insertEvent(playerId, bridge, sameMoment);

        assertEquals(List.of(bridge, church, castle), recentPointIds(playerId, 3));
        assertEquals(List.of(bridge), recentPointIds(playerId, 1));
    }

    @Test
    void playersAreIndependent() throws SQLException {
        UUID other = UUID.randomUUID();
        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        repository.recordVisit(other, church, VisitReason.TIMER);

        assertEquals(Map.of(castle, 1), repository.visitCountsFor(playerId));
        assertEquals(List.of(church), recentPointIds(other, 5));
    }

    @Test
    void countsFromBeforeTheEventLogStillCountButAreNotPartOfTheHistory() throws SQLException {
        insertLegacyCount(playerId, castle, 7);

        assertEquals(Map.of(castle, 7), repository.visitCountsFor(playerId));
        assertTrue(repository.recentVisits(playerId, 10).isEmpty(), "the old counter has no real history to show");

        repository.recordVisit(playerId, castle, VisitReason.TIMER);
        repository.recordVisit(playerId, church, VisitReason.TIMER);

        assertEquals(Map.of(castle, 8, church, 1), repository.visitCountsFor(playerId));
        assertEquals(List.of(church, castle), recentPointIds(playerId, 10));
    }

    @Test
    void everyVisitWritesDownWhatTriggeredIt() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.PLANNED_WAVE);
        repository.recordVisit(playerId, church, VisitReason.TIMER);
        repository.recordVisit(playerId, castle, VisitReason.SHARED_DREAM_JOIN);

        assertEquals(List.of("planned_wave", "timer", "shared_dream_join"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void anEventLoggedBeforeTheReasonColumnExistedSaysUnknown() throws SQLException {
        insertEvent(playerId, castle, 1_000L);              // no reason given: what the old code wrote

        assertEquals(List.of("unknown"), VisitLog.reasons(connection, playerId));
    }

    private void insertEvent(UUID player, long pointId, long visitedAt) throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO point_visit_events(player_uuid, point_id, visited_at) VALUES (?, ?, ?)")) {
            statement.setString(1, player.toString());
            statement.setLong(2, pointId);
            statement.setLong(3, visitedAt);
            statement.executeUpdate();
        }
    }

    private void insertLegacyCount(UUID player, long pointId, int visitCount) throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO point_visits(player_uuid, point_id, visit_count, last_visit_at) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, player.toString());
            statement.setLong(2, pointId);
            statement.setInt(3, visitCount);
            statement.setLong(4, 1_000L);
            statement.executeUpdate();
        }
    }
}
