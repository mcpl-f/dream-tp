package me.fulcanelly.dreamtp.dream.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.model.PointVisit;
import me.fulcanelly.dreamtp.dream.model.VisitReason;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.support.VisitLog;

/*
 * dream 1 of player A: castle -> church -> castle -> bridge   (every arrival is its own event, pointing to its dream)
 *    -> points visited in dream 1:   castle, church, bridge
 *    -> last 2, newest first:        bridge, castle
 *    -> last 10:                     bridge, castle, church, castle   (never more than happened)
 *    -> A's counts over all dreams:  castle 2, church 1, bridge 1
 *
 * dream 2 of player A: bridge
 *    -> dream 2 only knows bridge; dream 1 is untouched, and the counts add both together
 *
 * visits that share one millisecond keep their arrival order (event id breaks the tie)
 *
 * every event also writes down what triggered it, e.g. "timer" or "shared_dream_join" (for debugging only);
 * an event from before that column existed says "unknown", and one from before dreams had ids belongs to no dream
 *
 * the old point_visits aggregate (a bare counter per player and point) no longer exists
 */
class PointVisitRepositoryTest {

    private final UUID playerId = UUID.randomUUID();
    private final OriginalPosition origin = new OriginalPosition("world", 0, 64, 0, 0f, 0f);

    private Connection connection;
    private DreamSessionRepository sessions;
    private PointVisitRepository repository;
    private long castle;
    private long church;
    private long bridge;
    private long dream;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        sessions = new DreamSessionRepository(connection);
        repository = new PointVisitRepository(connection);

        var points = new ShowcasePointRepository(connection);
        castle = points.insert("castle", null, "admin", "world", 0, 64, 0, 0f, 0f).getId();
        church = points.insert("church", null, "admin", "world", 100, 64, 0, 0f, 0f).getId();
        bridge = points.insert("bridge", null, "admin", "world", 200, 64, 0, 0f, 0f).getId();
        dream = sessions.start(new DreamSession(playerId, origin));
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    private List<Long> recentPointIds(long dreamId, int limit) throws SQLException {
        return repository.recentVisits(dreamId, limit).stream().map(PointVisit::pointId).toList();
    }

    @Test
    void newDreamHasNoVisits() throws SQLException {
        assertTrue(repository.visitCountsFor(playerId).isEmpty());
        assertTrue(repository.visitedPointIds(dream).isEmpty());
        assertTrue(repository.recentVisits(dream, 5).isEmpty());
    }

    @Test
    void everyArrivalIsCountedEvenAtAPointVisitedBefore() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, church, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, bridge, VisitReason.TIMER, dream);

        assertEquals(Map.of(castle, 2, church, 1, bridge, 1), repository.visitCountsFor(playerId));
        assertEquals(Set.of(castle, church, bridge), repository.visitedPointIds(dream));
    }

    @Test
    void recentVisitsAreNewestFirstAndCappedByTheLimit() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, church, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, bridge, VisitReason.TIMER, dream);

        assertEquals(List.of(bridge, castle), recentPointIds(dream, 2));
        assertEquals(List.of(bridge, castle, church, castle), recentPointIds(dream, 10));
    }

    @Test
    void recentVisitsWithNothingToAskForAreEmpty() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);

        assertTrue(repository.recentVisits(dream, 0).isEmpty());
        assertTrue(repository.recentVisits(dream, -1).isEmpty());
    }

    @Test
    void visitIsStampedWithTheMomentItWasRecorded() throws SQLException {
        long before = System.currentTimeMillis();
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);
        long after = System.currentTimeMillis();

        long visitedAt = repository.recentVisits(dream, 1).get(0).visitedAt();

        assertTrue(before <= visitedAt && visitedAt <= after);
    }

    @Test
    void visitsInTheSameMillisecondKeepTheirArrivalOrder() throws SQLException {
        long sameMoment = 1_000L;
        insertEvent(playerId, dream, castle, sameMoment);
        insertEvent(playerId, dream, church, sameMoment);
        insertEvent(playerId, dream, bridge, sameMoment);

        assertEquals(List.of(bridge, church, castle), recentPointIds(dream, 3));
        assertEquals(List.of(bridge), recentPointIds(dream, 1));
    }

    @Test
    void aPlayersDreamsKeepTheirOwnVisitsWhileTheCountsAddThemUp() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.JOIN_ELIGIBILITY, dream);
        repository.recordVisit(playerId, church, VisitReason.TIMER, dream);
        sessions.end(playerId);
        long secondDream = sessions.start(new DreamSession(playerId, origin));
        repository.recordVisit(playerId, bridge, VisitReason.RESUME, secondDream);

        assertEquals(Set.of(bridge), repository.visitedPointIds(secondDream));
        assertEquals(List.of(bridge), recentPointIds(secondDream, 10));
        assertEquals(Set.of(castle, church), repository.visitedPointIds(dream));
        assertEquals(List.of(church, castle), recentPointIds(dream, 10));
        assertEquals(Map.of(castle, 1, church, 1, bridge, 1), repository.visitCountsFor(playerId));
    }

    @Test
    void playersAreIndependent() throws SQLException {
        UUID other = UUID.randomUUID();
        long otherDream = sessions.start(new DreamSession(other, origin));
        repository.recordVisit(playerId, castle, VisitReason.TIMER, dream);
        repository.recordVisit(other, church, VisitReason.TIMER, otherDream);

        assertEquals(Map.of(castle, 1), repository.visitCountsFor(playerId));
        assertEquals(List.of(church), recentPointIds(otherDream, 5));
    }

    @Test
    void theOldAggregateTableIsGone() throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'point_visits'");
                var rows = statement.executeQuery()) {
            rows.next();

            assertEquals(0, rows.getInt(1));
        }
    }

    @Test
    void everyVisitWritesDownWhatTriggeredIt() throws SQLException {
        repository.recordVisit(playerId, castle, VisitReason.PLANNED_WAVE, dream);
        repository.recordVisit(playerId, church, VisitReason.TIMER, dream);
        repository.recordVisit(playerId, castle, VisitReason.SHARED_DREAM_JOIN, dream);

        assertEquals(List.of("planned_wave", "timer", "shared_dream_join"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void anEventLoggedBeforeTheReasonColumnExistedSaysUnknown() throws SQLException {
        insertEvent(playerId, dream, castle, 1_000L);       // no reason given: what the old code wrote

        assertEquals(List.of("unknown"), VisitLog.reasons(connection, playerId));
    }

    @Test
    void anEventFromBeforeDreamsHadIdsBelongsToNoDream() throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO point_visit_events(player_uuid, point_id, visited_at) VALUES (?, ?, ?)")) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, castle);
            statement.setLong(3, 1_000L);
            statement.executeUpdate();
        }

        assertTrue(repository.visitedPointIds(dream).isEmpty());
        assertEquals(Map.of(castle, 1), repository.visitCountsFor(playerId));
    }

    private void insertEvent(UUID player, long dreamId, long pointId, long visitedAt) throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO point_visit_events(player_uuid, point_id, visited_at, dream_session_id) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, player.toString());
            statement.setLong(2, pointId);
            statement.setLong(3, visitedAt);
            statement.setLong(4, dreamId);
            statement.executeUpdate();
        }
    }
}
