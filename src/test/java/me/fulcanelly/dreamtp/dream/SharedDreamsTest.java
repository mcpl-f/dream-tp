package me.fulcanelly.dreamtp.dream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.AllPointSelection;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.JoinTarget;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.TpMode;
import me.fulcanelly.dreamtp.config.DreamTpConfig.SharedDreamsSettings.TransitionShare;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;
import me.fulcanelly.dreamtp.dream.model.VisitReason;
import me.fulcanelly.dreamtp.dream.repository.DreamSessionRepository;
import me.fulcanelly.dreamtp.dream.repository.PointVisitRepository;
import me.fulcanelly.dreamtp.persistence.MigrationRunner;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;

class SharedDreamsTest {

    private final OriginalPosition origin = new OriginalPosition("world", 0, 64, 0, 0f, 0f);

    private Connection connection;
    private DreamSessionRepository sessions;
    private PointVisitRepository visits;
    private long castle;
    private long church;
    private long bridge;
    private long tower;

    @BeforeEach
    void setUp() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        new MigrationRunner(connection).migrate();
        sessions = new DreamSessionRepository(connection);
        visits = new PointVisitRepository(connection);

        var points = new ShowcasePointRepository(connection);
        castle = points.insert("castle", null, "admin", "world", 0, 64, 0, 0f, 0f).getId();
        church = points.insert("church", null, "admin", "world", 100, 64, 0, 0f, 0f).getId();
        bridge = points.insert("bridge", null, "admin", "world", 200, 64, 0, 0f, 0f).getId();
        tower = points.insert("tower", null, "admin", "world", 300, 64, 0, 0f, 0f).getId();
    }

    @AfterEach
    void tearDown() throws SQLException {
        connection.close();
    }

    private SharedDreams sharedDreams(JoinTarget joinTarget, int window) {
        return sharedDreams(joinTarget, window, 7);
    }

    private SharedDreams sharedDreams(JoinTarget joinTarget, int window, long randomSeed) {
        return new SharedDreams(
                new SharedDreamsSettings(true, TpMode.TO_PLAYER, joinTarget,
                        TransitionShare.ALL, TransitionShare.INDEPENDENT, AllPointSelection.TRIGGERER, window),
                visits, new Random(randomSeed));
    }

    /** A sleeping player who has arrived at each of the given points, in that order, at the given moment. */
    private DreamContext sleeper(long lastArrivalMillis, long... arrivedAt) throws SQLException {
        DreamSession session = new DreamSession(UUID.randomUUID(), origin);
        if (arrivedAt.length > 0) {
            arrive(session, arrivedAt);
        }
        session.setLastArrivalMillis(lastArrivalMillis);
        return new DreamContext(mock(Player.class), session);
    }

    // The first arrival makes the dream durable (it gets its id), as in the coordinator.
    private void arrive(DreamSession session, long... points) throws SQLException {
        for (long pointId : points) {
            if (session.getId() == null) {
                session.setId(sessions.start(session));
            }
            visits.recordVisit(session.getPlayerId(), pointId, VisitReason.TIMER, session.getId());
            session.recordArrival();
            session.setLastPointId(pointId);
        }
    }

    /*
     * A @ castle   B @ church   C has not arrived anywhere yet   D starts a dream
     *    -> D can join A or B; never itself, never C (no stable point to take over)
     *    -> most-recent: whoever arrived last
     */

    @Test
    void entrantJoinsOnlyAnotherSleeperWithAStablePoint() throws SQLException {
        DreamContext a = sleeper(1_000, castle);
        DreamContext b = sleeper(2_000, church);
        DreamContext c = sleeper(0);
        DreamContext d = sleeper(0);

        for (long seed = 0; seed < 20; seed++) {
            DreamContext target = sharedDreams(JoinTarget.RANDOM, 3, seed).joinTarget(d, List.of(a, b, c, d)).orElseThrow();

            assertTrue(target == a || target == b, "joined someone who cannot be joined, seed " + seed);
        }
    }

    @Test
    void mostRecentJoinsTheSleeperWhoArrivedLast() throws SQLException {
        DreamContext older = sleeper(1_000, castle);
        DreamContext newer = sleeper(2_000, church);
        DreamContext entrant = sleeper(0);

        assertEquals(Optional.of(newer),
                sharedDreams(JoinTarget.MOST_RECENT, 3).joinTarget(entrant, List.of(older, newer, entrant)));
    }

    @Test
    void nobodyToJoinWhenNoOneElseHasArrivedAnywhere() throws SQLException {
        DreamContext entrant = sleeper(0);
        DreamContext notArrivedYet = sleeper(0);

        assertTrue(sharedDreams(JoinTarget.RANDOM, 3).joinTarget(entrant, List.of(entrant, notArrivedYet)).isEmpty());
        assertTrue(sharedDreams(JoinTarget.RANDOM, 3).joinTarget(entrant, List.of(entrant)).isEmpty());
    }

    /*
     * window 2          A: castle, church        B: bridge, tower       -> apart: A may join B
     *                   A: castle, church        B: church, tower       -> overlap on church: B is skipped
     * window 1          A: castle, church        B: castle, tower       -> only the last point counts: apart
     */

    @Test
    void moverJoinsASleeperWhoseRecentPointsAreApartFromTheirOwn() throws SQLException {
        DreamContext a = sleeper(1_000, castle, church);
        DreamContext b = sleeper(2_000, bridge, tower);

        assertEquals(Optional.of(b), sharedDreams(JoinTarget.RANDOM, 2).meetingTarget(a, List.of(a, b)));
    }

    @Test
    void sleeperSharingARecentPointIsSkippedForTheNextOne() throws SQLException {
        DreamContext a = sleeper(1_000, castle, church);
        DreamContext overlapping = sleeper(3_000, church, tower);
        DreamContext apart = sleeper(2_000, bridge, tower);

        assertEquals(Optional.of(apart),
                sharedDreams(JoinTarget.MOST_RECENT, 2).meetingTarget(a, List.of(a, overlapping, apart)));
    }

    @Test
    void noOneIsJoinedWhenEveryCandidateOverlaps() throws SQLException {
        DreamContext a = sleeper(1_000, castle, church);
        DreamContext b = sleeper(2_000, church, tower);

        assertTrue(sharedDreams(JoinTarget.RANDOM, 2).meetingTarget(a, List.of(a, b)).isEmpty());
    }

    @Test
    void onlyTheLastWindowPointsAreCompared() throws SQLException {
        DreamContext a = sleeper(1_000, castle, church);
        DreamContext b = sleeper(2_000, castle, tower);       // shares castle, but that is not among the last 1

        assertEquals(Optional.of(b), sharedDreams(JoinTarget.RANDOM, 1).meetingTarget(a, List.of(a, b)));
        assertTrue(sharedDreams(JoinTarget.RANDOM, 2).meetingTarget(a, List.of(a, b)).isEmpty());
    }

    /*
     * B's earlier dream:  castle, church, tower          (events in the log, but of another dream)
     * B's current dream:  bridge                          (1 arrival so far)
     *    window 3 -> B's recent = {bridge}, not {bridge, tower, church}
     */

    @Test
    void recentPointsNeverReachIntoAnEarlierDreamOfTheSamePlayer() throws SQLException {
        UUID playerId = UUID.randomUUID();
        DreamSession earlier = new DreamSession(playerId, origin);
        arrive(earlier, castle, church, tower);
        sessions.end(playerId);
        DreamSession current = new DreamSession(playerId, origin);
        arrive(current, bridge);
        DreamContext b = new DreamContext(mock(Player.class), current);
        DreamContext a = sleeper(1_000, tower);               // would overlap with b's OLD dream only

        assertEquals(Optional.of(b), sharedDreams(JoinTarget.RANDOM, 3).meetingTarget(a, List.of(a, b)));
    }

    /*
     * A triggers; B and C are asleep too.   Candidate target T: everyone who would move (all but T) must be apart from T.
     *    T = B  ->  movers A and C vs B's recent points
     */

    @Test
    void gatheringTargetIsNeverTheTriggererAndMustBeApartFromEveryMover() throws SQLException {
        DreamContext a = sleeper(9_000, castle);              // the triggerer arrived most recently of all
        DreamContext b = sleeper(2_000, church);
        DreamContext c = sleeper(3_000, bridge);

        Optional<DreamContext> target = sharedDreams(JoinTarget.MOST_RECENT, 2).gatherTarget(a, List.of(a, b, c));

        assertEquals(Optional.of(c), target);                 // most recent of the others; nobody overlaps
    }

    @Test
    void gatheringSkipsATargetThatSharesARecentPointWithAnyMover() throws SQLException {
        DreamContext a = sleeper(1_000, castle);
        DreamContext b = sleeper(2_000, church);
        DreamContext c = sleeper(3_000, church);              // overlaps with b, so neither b nor c can be the target
        DreamContext d = sleeper(4_000, tower);               // apart from everyone

        assertEquals(Optional.of(d),
                sharedDreams(JoinTarget.MOST_RECENT, 2).gatherTarget(a, List.of(a, b, c, d)));
        assertTrue(sharedDreams(JoinTarget.MOST_RECENT, 2).gatherTarget(a, List.of(a, b, c)).isEmpty());
    }

    @Test
    void theTargetIsNotComparedWithItselfAndAloneThereIsNobodyToGatherAt() throws SQLException {
        DreamContext a = sleeper(1_000, castle);
        DreamContext b = sleeper(2_000, church);

        assertEquals(Optional.of(b), sharedDreams(JoinTarget.RANDOM, 2).gatherTarget(a, List.of(a, b)));
        assertTrue(sharedDreams(JoinTarget.RANDOM, 2).gatherTarget(a, List.of(a)).isEmpty());
    }
}
